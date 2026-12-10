package com.venomai.free.antigravity.storage

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.venomai.free.antigravity.AntigravityChatSession
import com.venomai.free.antigravity.AntigravityFileEntry
import com.venomai.free.antigravity.AntigravityPermissionsConfig
import com.venomai.free.antigravity.AntigravityProject
import com.venomai.free.antigravity.AntigravityTemplate
import com.venomai.free.antigravity.AntigravityUsageState
import com.venomai.free.antigravity.ModelUsageStat
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class AntigravityWorkspaceRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val rootDir: File by lazy {
        File(context.filesDir, "antigravity_workspaces").apply { mkdirs() }
    }
    private val metaDir: File by lazy {
        File(context.filesDir, "antigravity_meta").apply { mkdirs() }
    }
    private val projectsFile: File get() = File(metaDir, "projects.json")
    private val sessionsFile: File get() = File(metaDir, "sessions.json")
    private val usageFile: File get() = File(metaDir, "usage.json")
    private val permissionsFile: File get() = File(metaDir, "permissions.json")

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    // --- Projects ---

    fun loadProjects(): List<AntigravityProject> {
        if (!projectsFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<AntigravityProject>>(projectsFile.readText(Charsets.UTF_8))
                .filter { File(it.rootPath).exists() }
                .sortedByDescending { it.updatedAtMs }
        }.getOrDefault(emptyList())
    }

    fun saveProjects(projects: List<AntigravityProject>) {
        runCatching {
            projectsFile.writeText(json.encodeToString(projects), Charsets.UTF_8)
        }
    }

    fun createProject(name: String, template: AntigravityTemplate): AntigravityProject {
        val cleanName = name.trim().ifBlank { "antigravity-app" }
        val id = UUID.randomUUID().toString().take(8)
        val slug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "project" }
        val projectDir = File(rootDir, "${slug}_$id").apply { mkdirs() }
        seedTemplateFiles(projectDir, cleanName, template)

        val now = System.currentTimeMillis()
        val project = AntigravityProject(
            id = id,
            name = cleanName,
            templateId = template.id,
            rootPath = projectDir.absolutePath,
            createdAtMs = now,
            updatedAtMs = now
        )
        val updated = listOf(project) + loadProjects()
        saveProjects(updated)
        return project
    }

    fun deleteProject(projectId: String): List<AntigravityProject> {
        val all = loadProjects()
        val target = all.firstOrNull { it.id == projectId }
        if (target != null) {
            runCatching { File(target.rootPath).deleteRecursively() }
        }
        val remaining = all.filterNot { it.id == projectId }
        saveProjects(remaining)
        return remaining
    }

    fun touchProject(projectId: String) {
        val now = System.currentTimeMillis()
        val updated = loadProjects().map {
            if (it.id == projectId) it.copy(updatedAtMs = now) else it
        }
        saveProjects(updated)
    }

    fun importZipProject(uri: Uri, displayName: String? = null): Result<AntigravityProject> {
        return runCatching {
            val cleanName = (displayName?.removeSuffix(".zip") ?: "imported-project").ifBlank { "imported-project" }
            val id = UUID.randomUUID().toString().take(8)
            val projectDir = File(rootDir, "import_$id").apply { mkdirs() }

            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(BufferedInputStream(stream)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val out = File(projectDir, entry.name).canonicalFile
                        if (out.path.startsWith(projectDir.canonicalPath)) {
                            if (entry.isDirectory) {
                                out.mkdirs()
                            } else {
                                out.parentFile?.mkdirs()
                                FileOutputStream(out).use { zis.copyTo(it) }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Cannot open selected ZIP file.")

            val hasReact = projectDir.walkTopDown().any { it.name.endsWith(".jsx") || it.name.endsWith(".tsx") }
            val templateId = if (hasReact) AntigravityTemplate.REACT_18.id else AntigravityTemplate.HTML_JS.id
            val now = System.currentTimeMillis()
            val project = AntigravityProject(
                id = id,
                name = cleanName,
                templateId = templateId,
                rootPath = projectDir.absolutePath,
                createdAtMs = now,
                updatedAtMs = now
            )
            saveProjects(listOf(project) + loadProjects())
            project
        }
    }

    fun exportProjectZip(project: AntigravityProject): Result<File> {
        return runCatching {
            val srcRoot = File(project.rootPath)
            val slug = project.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "project" }
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val outDir = if (dlDir != null && (dlDir.exists() || dlDir.mkdirs()) && dlDir.canWrite()) {
                dlDir
            } else {
                File(context.cacheDir, "exports").apply { mkdirs() }
            }
            val outFile = File(outDir, "Antigravity-$slug.zip")
            ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                srcRoot.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(srcRoot).path.replace("\\", "/")
                    zos.putNextEntry(ZipEntry(rel))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            outFile
        }
    }

    // --- File Operations ---

    fun listProjectFiles(project: AntigravityProject): List<AntigravityFileEntry> {
        val root = File(project.rootPath)
        if (!root.exists()) return emptyList()
        return root.walkTopDown()
            .filter { it != root }
            .map { f ->
                AntigravityFileEntry(
                    relativePath = f.relativeTo(root).path.replace("\\", "/"),
                    name = f.name,
                    isDirectory = f.isDirectory,
                    sizeBytes = if (f.isFile) f.length() else 0L
                )
            }
            .sortedWith(compareBy<AntigravityFileEntry> { !it.isDirectory }.thenBy { it.relativePath.lowercase() })
            .toList()
    }

    fun readFile(project: AntigravityProject, relativePath: String): String? {
        val root = File(project.rootPath).canonicalFile
        val target = File(root, relativePath).canonicalFile
        if (!target.path.startsWith(root.path) || !target.exists() || target.isDirectory) return null
        return runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
    }

    fun writeFile(project: AntigravityProject, relativePath: String, content: String): Boolean {
        val root = File(project.rootPath).canonicalFile
        val target = File(root, relativePath).canonicalFile
        if (!target.path.startsWith(root.path)) return false
        return runCatching {
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
            touchProject(project.id)
            true
        }.getOrDefault(false)
    }

    fun deleteFile(project: AntigravityProject, relativePath: String): Boolean {
        val root = File(project.rootPath).canonicalFile
        val target = File(root, relativePath).canonicalFile
        if (!target.path.startsWith(root.path) || target == root || !target.exists()) return false
        return runCatching {
            target.deleteRecursively()
            touchProject(project.id)
            true
        }.getOrDefault(false)
    }

    fun searchCode(project: AntigravityProject, query: String): List<String> {
        val root = File(project.rootPath)
        if (!root.exists() || query.isBlank()) return emptyList()
        val matches = mutableListOf<String>()
        root.walkTopDown()
            .filter { it.isFile && it.length() < 512_000L }
            .forEach { file ->
                val rel = file.relativeTo(root).path.replace("\\", "/")
                runCatching {
                    file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                        if (line.contains(query, ignoreCase = true)) {
                            matches.add("$rel:${idx + 1}: ${line.trim()}")
                            if (matches.size >= 60) return matches
                        }
                    }
                }
            }
        return matches
    }

    // --- Sessions ---

    fun loadSessions(): List<AntigravityChatSession> {
        if (!sessionsFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<AntigravityChatSession>>(sessionsFile.readText(Charsets.UTF_8))
                .sortedByDescending { it.updatedAtMs }
        }.getOrDefault(emptyList())
    }

    fun saveSessions(sessions: List<AntigravityChatSession>) {
        runCatching {
            sessionsFile.writeText(json.encodeToString(sessions.take(50)), Charsets.UTF_8)
        }
    }

    // --- Real Usage & Quota Tracking ---

    fun loadUsage(): AntigravityUsageState {
        val today = todayKey()
        if (!usageFile.exists()) return AntigravityUsageState(dailyDateKey = today)
        val loaded = runCatching {
            json.decodeFromString<AntigravityUsageState>(usageFile.readText(Charsets.UTF_8))
        }.getOrDefault(AntigravityUsageState(dailyDateKey = today))

        return if (loaded.dailyDateKey != today) {
            loaded.copy(
                dailyDateKey = today,
                totalRequestsToday = 0,
                promptTokensToday = 0L,
                outputTokensToday = 0L,
                totalTokensToday = 0L
            ).also { saveUsage(it) }
        } else {
            loaded
        }
    }

    fun recordApiUsage(
        modelId: String,
        promptTokens: Int,
        outputTokens: Int,
        totalTokens: Int,
        latencyMs: Long,
        httpStatus: Int,
        rateLimitRemaining: String = "",
        errorMessage: String = ""
    ): AntigravityUsageState {
        val cur = loadUsage()
        val effectiveTotal = if (totalTokens > 0) totalTokens else (promptTokens + outputTokens)
        val prevStat = cur.perModelUsage[modelId] ?: ModelUsageStat(modelId = modelId)
        val updatedStat = prevStat.copy(
            requests = prevStat.requests + 1,
            promptTokens = prevStat.promptTokens + promptTokens,
            outputTokens = prevStat.outputTokens + outputTokens,
            totalTokens = prevStat.totalTokens + effectiveTotal
        )
        val updated = cur.copy(
            dailyDateKey = todayKey(),
            totalRequestsToday = cur.totalRequestsToday + 1,
            totalRequestsAllTime = cur.totalRequestsAllTime + 1,
            promptTokensToday = cur.promptTokensToday + promptTokens,
            outputTokensToday = cur.outputTokensToday + outputTokens,
            totalTokensToday = cur.totalTokensToday + effectiveTotal,
            totalTokensAllTime = cur.totalTokensAllTime + effectiveTotal,
            lastRequestLatencyMs = latencyMs,
            lastHttpStatus = httpStatus,
            lastRateLimitRemaining = rateLimitRemaining.ifBlank { cur.lastRateLimitRemaining },
            lastError = errorMessage,
            perModelUsage = cur.perModelUsage + (modelId to updatedStat)
        )
        saveUsage(updated)
        return updated
    }

    fun saveUsage(usage: AntigravityUsageState) {
        runCatching {
            usageFile.writeText(json.encodeToString(usage), Charsets.UTF_8)
        }
    }

    // --- Permissions Config ---

    fun loadPermissions(): AntigravityPermissionsConfig {
        if (!permissionsFile.exists()) return AntigravityPermissionsConfig()
        return runCatching {
            json.decodeFromString<AntigravityPermissionsConfig>(permissionsFile.readText(Charsets.UTF_8))
        }.getOrDefault(AntigravityPermissionsConfig())
    }

    fun savePermissions(config: AntigravityPermissionsConfig) {
        runCatching {
            permissionsFile.writeText(json.encodeToString(config), Charsets.UTF_8)
        }
    }

    private fun seedTemplateFiles(dir: File, appName: String, template: AntigravityTemplate) {
        when (template) {
            AntigravityTemplate.REACT_18 -> {
                File(dir, "index.html").writeText(
                    """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="UTF-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <title>$appName</title>
                    </head>
                    <body class="bg-slate-950 text-slate-100 min-h-screen">
                      <div id="root"></div>
                    </body>
                    </html>
                    """.trimIndent(),
                    Charsets.UTF_8
                )
                File(dir, "src").mkdirs()
                File(dir, "src/App.jsx").writeText(
                    """
                    import React, { useState } from 'react';

                    export default function App() {
                      const [count, setCount] = useState(0);
                      return (
                        <div className="min-h-screen bg-slate-950 text-slate-100 p-6 flex flex-col items-center justify-center">
                          <div className="max-w-md w-full rounded-2xl border border-slate-800 bg-slate-900/90 p-6 shadow-xl">
                            <span className="text-xs font-mono uppercase tracking-widest text-cyan-400">Antigravity React 18</span>
                            <h1 className="text-2xl font-bold mt-2">$appName</h1>
                            <p className="text-slate-400 text-sm mt-2">
                              Ready to build with Antigravity Agent. Ask in chat to customize or expand this workspace.
                            </p>
                            <button
                              onClick={() => setCount(c => c + 1)}
                              className="mt-5 w-full rounded-xl bg-cyan-500 hover:bg-cyan-400 text-slate-950 font-semibold py-2.5 transition"
                            >
                              Interactive Counter: {count}
                            </button>
                          </div>
                        </div>
                      );
                    }
                    """.trimIndent(),
                    Charsets.UTF_8
                )
            }

            AntigravityTemplate.HTML_JS -> {
                File(dir, "index.html").writeText(
                    """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="UTF-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <title>$appName</title>
                      <link rel="stylesheet" href="styles.css" />
                    </head>
                    <body>
                      <main class="card">
                        <p class="tag">ANTIGRAVITY WORKSPACE</p>
                        <h1>$appName</h1>
                        <p id="status">Ready for live coding & local preview.</p>
                        <button id="actionBtn">Run Check</button>
                      </main>
                      <script src="app.js"></script>
                    </body>
                    </html>
                    """.trimIndent(),
                    Charsets.UTF_8
                )
                File(dir, "styles.css").writeText(
                    """
                    body { margin: 0; font-family: system-ui, sans-serif; background: #0d1117; color: #e6edf3; display: grid; place-items: center; min-height: 100vh; }
                    .card { background: #161b22; border: 1px solid #30363d; border-radius: 16px; padding: 24px; max-width: 360px; width: 90%; }
                    .tag { font-family: monospace; color: #58a6ff; font-size: 12px; letter-spacing: 0.08em; }
                    button { margin-top: 12px; width: 100%; padding: 10px; border: 0; border-radius: 10px; background: #238636; color: #fff; font-weight: 600; cursor: pointer; }
                    """.trimIndent(),
                    Charsets.UTF_8
                )
                File(dir, "app.js").writeText(
                    """
                    document.getElementById('actionBtn').addEventListener('click', () => {
                      document.getElementById('status').textContent = 'Live JS running at ' + new Date().toLocaleTimeString();
                    });
                    """.trimIndent(),
                    Charsets.UTF_8
                )
            }

            AntigravityTemplate.SHELL_SCRIPT -> {
                File(dir, "run.sh").writeText(
                    """
                    #!/system/bin/sh
                    echo "=== $appName ==="
                    pwd
                    ls -la
                    """.trimIndent(),
                    Charsets.UTF_8
                )
                File(dir, "README.md").writeText(
                    "# $appName\n\nIn-app Termux-style Shell & Archive workspace.\nTry: `help`, `npm install lodash`, `curl https://api.github.com -o api.json`.\n",
                    Charsets.UTF_8
                )
            }

            AntigravityTemplate.KOTLIN_ANDROID -> {
                File(dir, "src/main/kotlin").mkdirs()
                File(dir, "src/main/kotlin/Main.kt").writeText(
                    """
                    package com.example.app

                    data class AppState(
                        val title: String = "$appName",
                        val ready: Boolean = true
                    )

                    fun main() {
                        val state = AppState()
                        println("Running ${'$'}{state.title} (ready=${'$'}{state.ready})")
                    }
                    """.trimIndent(),
                    Charsets.UTF_8
                )
                File(dir, "README.md").writeText("# $appName\nKotlin & Compose source module.\n", Charsets.UTF_8)
            }
        }
    }
}
