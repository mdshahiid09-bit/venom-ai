package com.venomai.free.githubops

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Strict GET-only GitHub REST API client with ETag caching and rate-limit tracking.
 * Throws SecurityException if any non-GET HTTP method is ever attempted.
 */
class GitHubOpsApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val etagCache = ConcurrentHashMap<String, String>()
    private val bodyCache = ConcurrentHashMap<String, String>()

    fun requireGetOnly(method: String) {
        if (!method.equals("GET", ignoreCase = true)) {
            throw SecurityException("Admin GitHub Ops is strict GET-only. Blocked HTTP method: $method")
        }
    }

    private fun buildGetRequest(url: String, pat: String, useEtag: Boolean = false, accept: String = "application/vnd.github+json"): Request {
        requireGetOnly("GET")
        val builder = Request.Builder()
            .url(url)
            .method("GET", null)
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "VenomAI-AdminGitHubOps/1.0")
        if (pat.isNotBlank()) {
            builder.header("Authorization", "Bearer ${pat.trim()}")
        }
        if (useEtag) {
            etagCache[url]?.let { builder.header("If-None-Match", it) }
        }
        return builder.build()
    }

    private fun parseRateLimit(response: okhttp3.Response): GitHubRateLimit {
        val remaining = response.header("X-RateLimit-Remaining")?.toIntOrNull() ?: -1
        val limit = response.header("X-RateLimit-Limit")?.toIntOrNull() ?: -1
        val reset = response.header("X-RateLimit-Reset")?.toLongOrNull() ?: 0L
        return GitHubRateLimit(remaining = remaining, limit = limit, resetEpochSec = reset)
    }

    private fun executeJsonGet(url: String, pat: String, useEtag: Boolean = true): Triple<Int, String, GitHubRateLimit> {
        val req = buildGetRequest(url, pat, useEtag = useEtag)
        client.newCall(req).execute().use { resp ->
            val rl = parseRateLimit(resp)
            if (resp.code == 304) {
                val cached = bodyCache[url].orEmpty()
                return Triple(304, cached, rl)
            }
            val body = resp.body?.string().orEmpty()
            if (resp.isSuccessful) {
                resp.header("ETag")?.let { etag ->
                    etagCache[url] = etag
                    bodyCache[url] = body
                }
            }
            return Triple(resp.code, body, rl)
        }
    }

    fun testConnection(pat: String): GitHubConnectionResult {
        return runCatching {
            if (pat.isNotBlank()) {
                val (code, body, rl) = executeJsonGet("https://api.github.com/user", pat, useEtag = false)
                if (code in 200..299) {
                    val obj = json.parseToJsonElement(body).jsonObject
                    val login = obj["login"]?.jsonPrimitive?.content.orEmpty()
                    val rlText = if (rl.isKnown) " • Rate: ${rl.remaining}/${rl.limit}" else ""
                    GitHubConnectionResult(
                        ok = true,
                        login = login,
                        message = "Connected as @$login$rlText",
                        rateLimit = rl
                    )
                } else {
                    GitHubConnectionResult(
                        ok = false,
                        message = "GitHub returned HTTP $code — PAT scope check karo.",
                        rateLimit = rl
                    )
                }
            } else {
                val (code, _, rl) = executeJsonGet("https://api.github.com/rate_limit", "", useEtag = false)
                if (code in 200..299) {
                    val rlText = if (rl.isKnown) "${rl.remaining}/${rl.limit}" else "OK"
                    GitHubConnectionResult(
                        ok = true,
                        login = "public",
                        message = "Public Read-Only OK (No PAT) • Rate: $rlText",
                        rateLimit = rl
                    )
                } else {
                    GitHubConnectionResult(ok = false, message = "HTTP $code", rateLimit = rl)
                }
            }
        }.getOrElse { e ->
            GitHubConnectionResult(ok = false, message = GitHubOpsLogAnalyzer.redactSecrets(e.message ?: "Network error"))
        }
    }

    fun fetchRecentRuns(
        owner: String,
        repo: String,
        watchBranch: String,
        pat: String,
        perPage: Int = 15
    ): Result<Pair<List<GitHubRunItem>, GitHubRateLimit>> = runCatching {
        val branchQuery = if (watchBranch.isNotBlank()) {
            "&branch=${URLEncoder.encode(watchBranch.trim(), StandardCharsets.UTF_8.name())}"
        } else ""
        val url = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/actions/runs?per_page=$perPage$branchQuery"
        val (code, body, rl) = executeJsonGet(url, pat, useEtag = true)
        if (code != 304 && code !in 200..299) {
            error("HTTP $code fetching runs")
        }
        if (body.isBlank()) return@runCatching emptyList<GitHubRunItem>() to rl
        val root = json.parseToJsonElement(body).jsonObject
        val arr = root["workflow_runs"]?.jsonArray ?: return@runCatching emptyList<GitHubRunItem>() to rl
        val runs = arr.mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                val actor = o["actor"]?.jsonObject?.get("login")?.jsonPrimitive?.content.orEmpty()
                val runId = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val runNumber = o["run_number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                GitHubRunItem(
                    id = runId,
                    runNumber = runNumber,
                    name = o["name"]?.jsonPrimitive?.content.orEmpty(),
                    displayTitle = o["display_title"]?.jsonPrimitive?.content ?: o["name"]?.jsonPrimitive?.content.orEmpty(),
                    headBranch = o["head_branch"]?.jsonPrimitive?.content.orEmpty(),
                    headSha = o["head_sha"]?.jsonPrimitive?.content.orEmpty(),
                    event = o["event"]?.jsonPrimitive?.content.orEmpty(),
                    status = o["status"]?.jsonPrimitive?.content.orEmpty(),
                    conclusion = o["conclusion"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    htmlUrl = o["html_url"]?.jsonPrimitive?.content.orEmpty(),
                    createdAt = o["created_at"]?.jsonPrimitive?.content.orEmpty(),
                    updatedAt = o["updated_at"]?.jsonPrimitive?.content.orEmpty(),
                    runStartedAt = o["run_started_at"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    actorLogin = actor
                )
            }.getOrNull()
        }
        runs to rl
    }

    fun fetchRunJobs(
        owner: String,
        repo: String,
        runId: Long,
        pat: String
    ): Result<Pair<List<GitHubJobItem>, GitHubRateLimit>> = runCatching {
        val url = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/actions/runs/$runId/jobs?per_page=50"
        val (code, body, rl) = executeJsonGet(url, pat, useEtag = true)
        if (code != 304 && code !in 200..299) {
            error("HTTP $code fetching jobs")
        }
        if (body.isBlank()) return@runCatching emptyList<GitHubJobItem>() to rl
        val root = json.parseToJsonElement(body).jsonObject
        val arr = root["jobs"]?.jsonArray ?: return@runCatching emptyList<GitHubJobItem>() to rl
        val jobs = arr.mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                val stepsArr = o["steps"]?.jsonArray
                val steps = stepsArr?.mapNotNull { sEl ->
                    runCatching {
                        val s = sEl.jsonObject
                        val sStart = s["started_at"]?.jsonPrimitive?.content?.takeIf { it != "null" }
                        val sEnd = s["completed_at"]?.jsonPrimitive?.content?.takeIf { it != "null" }
                        val sStatus = s["status"]?.jsonPrimitive?.content.orEmpty()
                        val stepNumber = s["number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                        GitHubStepItem(
                            number = stepNumber,
                            name = s["name"]?.jsonPrimitive?.content.orEmpty(),
                            status = sStatus,
                            conclusion = s["conclusion"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                            startedAt = sStart,
                            completedAt = sEnd,
                            durationSeconds = GitHubOpsLogAnalyzer.computeDurationSeconds(
                                sStart,
                                if (sStatus == "completed") sEnd else null
                            )
                        )
                    }.getOrNull()
                }.orEmpty()

                val jobId = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                GitHubJobItem(
                    id = jobId,
                    name = o["name"]?.jsonPrimitive?.content.orEmpty(),
                    status = o["status"]?.jsonPrimitive?.content.orEmpty(),
                    conclusion = o["conclusion"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    runnerName = o["runner_name"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    startedAt = o["started_at"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    completedAt = o["completed_at"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    htmlUrl = o["html_url"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    steps = steps
                )
            }.getOrNull()
        }
        jobs to rl
    }

    fun fetchJobLogs(
        owner: String,
        repo: String,
        runId: Long,
        job: GitHubJobItem,
        pat: String,
        maxBytes: Int = 1_500_000
    ): Result<GitHubLogAnalysis> = runCatching {
        val url = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/actions/jobs/${job.id}/logs"
        val req = buildGetRequest(url, pat, useEtag = false, accept = "application/vnd.github+json")
        client.newCall(req).execute().use { resp ->
            if (resp.code == 403 || resp.code == 401) {
                error("HTTP ${resp.code}: Raw logs dekhne ke liye Admin/Actions-Read PAT add karo.")
            }
            if (!resp.isSuccessful) {
                // Fallback to run logs zip
                return@use fetchRunLogsZipFallback(owner, repo, runId, job, pat, maxBytes)
            }
            val stream = resp.body?.byteStream() ?: error("Empty log response")
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            var truncated = false
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                val allowed = minOf(read, maxBytes - total)
                if (allowed > 0) {
                    out.write(buf, 0, allowed)
                    total += allowed
                }
                if (total >= maxBytes) {
                    truncated = true
                    break
                }
            }
            val text = out.toString(StandardCharsets.UTF_8.name())
            GitHubOpsLogAnalyzer.analyzeLog(runId, job.id, job.name, text, truncated)
        }
    }

    private fun fetchRunLogsZipFallback(
        owner: String,
        repo: String,
        runId: Long,
        job: GitHubJobItem,
        pat: String,
        maxBytes: Int
    ): GitHubLogAnalysis {
        val zipUrl = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/actions/runs/$runId/logs"
        val req = buildGetRequest(zipUrl, pat, useEtag = false, accept = "application/vnd.github+json")
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code}: Logs unavailable (PAT permissions check karo).")
            }
            val bytes = resp.body?.bytes() ?: error("Empty ZIP response")
            val sb = StringBuilder()
            var truncated = false
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.endsWith(".txt")) {
                        sb.append("=== ").append(entry.name).append(" ===\n")
                        val buf = ByteArray(4096)
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            if (sb.length + n > maxBytes) {
                                truncated = true
                                break
                            }
                            sb.append(String(buf, 0, n, StandardCharsets.UTF_8))
                        }
                        sb.append("\n")
                    }
                    if (truncated) break
                }
            }
            return GitHubOpsLogAnalyzer.analyzeLog(runId, job.id, job.name, sb.toString(), truncated)
        }
    }
}
