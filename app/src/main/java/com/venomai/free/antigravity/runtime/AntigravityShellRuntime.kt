package com.venomai.free.antigravity.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ShellExecutionResult(
    val output: String,
    val isError: Boolean = false,
    val exitCode: Int = 0,
    val clearTerminal: Boolean = false,
    val filesChanged: Boolean = false,
    val newWorkingDir: File? = null
)

/**
 * In-App Termux-Style Shell, Archive Unpacker, and Package/Repo Fetcher.
 * Works 100% natively inside Venom Ai without requiring an external Termux app.
 */
class AntigravityShellRuntime(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun execute(
        rawCommand: String,
        projectRoot: File,
        currentDir: File,
        allowNetworkDownloads: Boolean = true,
        allowArchiveUnpack: Boolean = true
    ): ShellExecutionResult = withContext(Dispatchers.IO) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return@withContext ShellExecutionResult("")
        val safeRoot = projectRoot.canonicalFile
        val safeCwd = if (currentDir.exists() && currentDir.canonicalPath.startsWith(safeRoot.path)) {
            currentDir.canonicalFile
        } else {
            safeRoot
        }

        // Support simple echo redirection: echo "text" > file or >> file
        if (cmd.startsWith("echo ") && (cmd.contains(" >> ") || cmd.contains(" > "))) {
            return@withContext handleEchoRedirect(cmd, safeRoot, safeCwd)
        }

        val args = tokenizeArgs(cmd)
        if (args.isEmpty()) return@withContext ShellExecutionResult("")
        val verb = args[0]

        when (verb) {
            "clear" -> ShellExecutionResult("", clearTerminal = true)
            "help" -> ShellExecutionResult(HELP_TEXT)
            "pwd" -> ShellExecutionResult(safeCwd.absolutePath)
            "cd" -> handleCd(args.drop(1), safeRoot, safeCwd)
            "ls" -> handleLs(args.drop(1), safeCwd)
            "mkdir" -> handleMkdir(args.drop(1), safeRoot, safeCwd)
            "touch" -> handleTouch(args.drop(1), safeRoot, safeCwd)
            "cat" -> handleCat(args.drop(1), safeCwd)
            "head" -> handleHeadTail(args.drop(1), safeCwd, isHead = true)
            "tail" -> handleHeadTail(args.drop(1), safeCwd, isHead = false)
            "rm" -> handleRm(args.drop(1), safeRoot, safeCwd)
            "cp" -> handleCpMv(args.drop(1), safeRoot, safeCwd, move = false)
            "mv" -> handleCpMv(args.drop(1), safeRoot, safeCwd, move = true)
            "grep" -> handleGrep(args.drop(1), safeCwd)
            "find" -> handleFind(args.drop(1), safeCwd)
            "wc" -> handleWc(args.drop(1), safeCwd)
            "env" -> ShellExecutionResult("WORKSPACE=${safeRoot.absolutePath}\nPWD=${safeCwd.absolutePath}\nSHELL=/system/bin/sh\nRUNTIME=Venom-Antigravity-InApp")
            "curl", "wget" -> {
                if (!allowNetworkDownloads) {
                    ShellExecutionResult("Permission denied: Network downloads disabled in Permissions & Config.", isError = true, exitCode = 1)
                } else {
                    handleDownload(verb, args.drop(1), safeRoot, safeCwd)
                }
            }
            "zip" -> {
                if (!allowArchiveUnpack) {
                    ShellExecutionResult("Permission denied: Archive operations disabled in Permissions & Config.", isError = true, exitCode = 1)
                } else {
                    handleZip(args.drop(1), safeRoot, safeCwd)
                }
            }
            "unzip" -> {
                if (!allowArchiveUnpack) {
                    ShellExecutionResult("Permission denied: Archive unpacking disabled in Permissions & Config.", isError = true, exitCode = 1)
                } else {
                    handleUnzip(args.drop(1), safeRoot, safeCwd)
                }
            }
            "tar", "untar" -> {
                if (!allowArchiveUnpack) {
                    ShellExecutionResult("Permission denied: Archive unpacking disabled in Permissions & Config.", isError = true, exitCode = 1)
                } else {
                    handleTarExtract(verb, args.drop(1), safeRoot, safeCwd)
                }
            }
            "npm", "pkg" -> {
                if (!allowNetworkDownloads || !allowArchiveUnpack) {
                    ShellExecutionResult("Permission denied: Package install requires Network + Unpack permissions.", isError = true, exitCode = 1)
                } else {
                    handlePackageInstall(args.drop(1), safeRoot, safeCwd)
                }
            }
            "git" -> {
                if (!allowNetworkDownloads || !allowArchiveUnpack) {
                    ShellExecutionResult("Permission denied: git clone requires Network + Unpack permissions.", isError = true, exitCode = 1)
                } else {
                    handleGitCommand(args.drop(1), safeRoot, safeCwd)
                }
            }
            else -> runNativeAndroidShell(cmd, safeCwd)
        }
    }

    private fun resolveSafePath(raw: String, safeRoot: File, cwd: File): File {
        val candidate = if (raw.startsWith("/")) File(raw) else File(cwd, raw)
        val canonical = candidate.canonicalFile
        return if (canonical.path.startsWith(safeRoot.path)) canonical else File(safeRoot, raw.trimStart('/'))
    }

    private fun handleCd(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        val targetArg = args.firstOrNull() ?: return ShellExecutionResult(safeRoot.absolutePath, newWorkingDir = safeRoot)
        val target = if (targetArg == "~") safeRoot else resolveSafePath(targetArg, safeRoot, cwd)
        if (!target.exists() || !target.isDirectory) {
            return ShellExecutionResult("cd: $targetArg: No such directory", isError = true, exitCode = 1)
        }
        return ShellExecutionResult(target.absolutePath, newWorkingDir = target)
    }

    private fun handleLs(args: List<String>, cwd: File): ShellExecutionResult {
        val showHidden = args.any { it.contains("a") }
        val longFmt = args.any { it.contains("l") }
        val pathArg = args.firstOrNull { !it.startsWith("-") }
        val target = if (pathArg != null) File(cwd, pathArg).canonicalFile else cwd
        if (!target.exists()) return ShellExecutionResult("ls: $pathArg: No such file or directory", isError = true, exitCode = 1)
        val items = (target.listFiles()?.toList() ?: emptyList())
            .filter { showHidden || !it.name.startsWith(".") }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
        if (items.isEmpty()) return ShellExecutionResult("(empty directory)")
        val out = items.joinToString("\n") { f ->
            if (longFmt) {
                val kind = if (f.isDirectory) "d" else "-"
                val size = if (f.isDirectory) "<DIR>" else "${f.length()} B"
                "$kind  ${size.padStart(9)}  ${f.name}${if (f.isDirectory) "/" else ""}"
            } else {
                "${f.name}${if (f.isDirectory) "/" else ""}"
            }
        }
        return ShellExecutionResult(out)
    }

    private fun handleMkdir(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        val targets = args.filter { !it.startsWith("-") }
        if (targets.isEmpty()) return ShellExecutionResult("mkdir: missing operand", isError = true, exitCode = 1)
        targets.forEach { t -> resolveSafePath(t, safeRoot, cwd).mkdirs() }
        return ShellExecutionResult("Created: ${targets.joinToString(", ")}", filesChanged = true)
    }

    private fun handleTouch(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        if (args.isEmpty()) return ShellExecutionResult("touch: missing file operand", isError = true, exitCode = 1)
        args.forEach { t ->
            val f = resolveSafePath(t, safeRoot, cwd)
            f.parentFile?.mkdirs()
            if (!f.exists()) f.createNewFile() else f.setLastModified(System.currentTimeMillis())
        }
        return ShellExecutionResult("Touched ${args.size} file(s).", filesChanged = true)
    }

    private fun handleCat(args: List<String>, cwd: File): ShellExecutionResult {
        if (args.isEmpty()) return ShellExecutionResult("cat: missing file operand", isError = true, exitCode = 1)
        val sb = StringBuilder()
        for (arg in args) {
            val f = File(cwd, arg).canonicalFile
            if (!f.exists() || f.isDirectory) {
                return ShellExecutionResult("cat: $arg: No such file", isError = true, exitCode = 1)
            }
            sb.append(f.readText(Charsets.UTF_8))
        }
        return ShellExecutionResult(sb.toString())
    }

    private fun handleHeadTail(args: List<String>, cwd: File, isHead: Boolean): ShellExecutionResult {
        val path = args.lastOrNull { !it.startsWith("-") }
            ?: return ShellExecutionResult("missing file operand", isError = true, exitCode = 1)
        val n = args.firstOrNull { it.startsWith("-") && it.drop(1).all(Char::isDigit) }?.drop(1)?.toIntOrNull() ?: 20
        val f = File(cwd, path).canonicalFile
        if (!f.exists() || f.isDirectory) return ShellExecutionResult("$path: No such file", isError = true, exitCode = 1)
        val lines = f.readLines(Charsets.UTF_8)
        val sliced = if (isHead) lines.take(n) else lines.takeLast(n)
        return ShellExecutionResult(sliced.joinToString("\n"))
    }

    private fun handleRm(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        val recursive = args.any { it.startsWith("-") && (it.contains("r") || it.contains("R")) }
        val targets = args.filter { !it.startsWith("-") }
        if (targets.isEmpty()) return ShellExecutionResult("rm: missing operand", isError = true, exitCode = 1)
        for (t in targets) {
            val f = resolveSafePath(t, safeRoot, cwd)
            if (f == safeRoot) return ShellExecutionResult("rm: refused to delete workspace root", isError = true, exitCode = 1)
            if (!f.exists()) continue
            if (f.isDirectory && !recursive) {
                return ShellExecutionResult("rm: cannot remove '$t': Is a directory (use -rf)", isError = true, exitCode = 1)
            }
            f.deleteRecursively()
        }
        return ShellExecutionResult("Removed ${targets.joinToString(", ")}", filesChanged = true)
    }

    private fun handleCpMv(args: List<String>, safeRoot: File, cwd: File, move: Boolean): ShellExecutionResult {
        val clean = args.filter { !it.startsWith("-") }
        if (clean.size < 2) return ShellExecutionResult("Usage: ${if (move) "mv" else "cp"} <src> <dst>", isError = true, exitCode = 1)
        val src = resolveSafePath(clean[0], safeRoot, cwd)
        val dstRaw = resolveSafePath(clean[1], safeRoot, cwd)
        val dst = if (dstRaw.exists() && dstRaw.isDirectory) File(dstRaw, src.name) else dstRaw
        if (!src.exists()) return ShellExecutionResult("Source not found: ${clean[0]}", isError = true, exitCode = 1)
        dst.parentFile?.mkdirs()
        if (move) {
            if (!src.renameTo(dst)) {
                src.copyRecursively(dst, overwrite = true)
                src.deleteRecursively()
            }
        } else {
            src.copyRecursively(dst, overwrite = true)
        }
        return ShellExecutionResult("${if (move) "Moved" else "Copied"} ${src.name} -> ${dst.name}", filesChanged = true)
    }

    private fun handleEchoRedirect(cmd: String, safeRoot: File, cwd: File): ShellExecutionResult {
        val append = cmd.contains(" >> ")
        val sep = if (append) " >> " else " > "
        val left = cmd.substringBefore(sep).removePrefix("echo ").trim().trim('"', '\'')
        val right = cmd.substringAfter(sep).trim()
        if (right.isBlank()) return ShellExecutionResult("Missing output file", isError = true, exitCode = 1)
        val outFile = resolveSafePath(right, safeRoot, cwd)
        outFile.parentFile?.mkdirs()
        if (append && outFile.exists()) {
            outFile.appendText("$left\n", Charsets.UTF_8)
        } else {
            outFile.writeText("$left\n", Charsets.UTF_8)
        }
        return ShellExecutionResult("Wrote to ${outFile.name}", filesChanged = true)
    }

    private fun handleGrep(args: List<String>, cwd: File): ShellExecutionResult {
        val clean = args.filter { !it.startsWith("-") }
        if (clean.isEmpty()) return ShellExecutionResult("Usage: grep <pattern> [path]", isError = true, exitCode = 1)
        val pattern = clean[0]
        val target = if (clean.size >= 2) File(cwd, clean[1]).canonicalFile else cwd
        if (!target.exists()) return ShellExecutionResult("grep: path not found", isError = true, exitCode = 1)
        val matches = mutableListOf<String>()
        val files = if (target.isFile) listOf(target) else target.walkTopDown().filter { it.isFile && it.length() < 1_000_000L }.toList()
        for (f in files) {
            f.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                if (line.contains(pattern, ignoreCase = true)) {
                    val rel = f.relativeToOrNull(cwd)?.path ?: f.name
                    matches.add("$rel:${idx + 1}: ${line.trim()}")
                    if (matches.size >= 80) return@forEachIndexed
                }
            }
            if (matches.size >= 80) break
        }
        return ShellExecutionResult(if (matches.isEmpty()) "No matches for '$pattern'." else matches.joinToString("\n"))
    }

    private fun handleFind(args: List<String>, cwd: File): ShellExecutionResult {
        val root = args.firstOrNull { !it.startsWith("-") }?.let { File(cwd, it).canonicalFile } ?: cwd
        if (!root.exists()) return ShellExecutionResult("find: path not found", isError = true, exitCode = 1)
        val nameIdx = args.indexOf("-name")
        val nameFilter = if (nameIdx >= 0 && nameIdx + 1 < args.size) args[nameIdx + 1].replace("*", "") else ""
        val results = root.walkTopDown()
            .filter { it != root && (nameFilter.isBlank() || it.name.contains(nameFilter, ignoreCase = true)) }
            .take(150)
            .map { it.relativeToOrNull(cwd)?.path ?: it.name }
            .toList()
        return ShellExecutionResult(if (results.isEmpty()) "(no files found)" else results.joinToString("\n"))
    }

    private fun handleWc(args: List<String>, cwd: File): ShellExecutionResult {
        val path = args.lastOrNull { !it.startsWith("-") } ?: return ShellExecutionResult("wc: missing file", isError = true, exitCode = 1)
        val f = File(cwd, path).canonicalFile
        if (!f.exists() || f.isDirectory) return ShellExecutionResult("wc: $path: No such file", isError = true, exitCode = 1)
        val txt = f.readText(Charsets.UTF_8)
        val lines = txt.lines().size
        val words = txt.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
        return ShellExecutionResult("lines=$lines words=$words bytes=${f.length()} $path")
    }

    private fun handleDownload(verb: String, args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        val url = args.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
            ?: return ShellExecutionResult("Usage: $verb <https://url> [-o filename]", isError = true, exitCode = 1)
        val outIdx = args.indexOf("-o").takeIf { it >= 0 } ?: args.indexOf("-O")
        val outName = if (outIdx >= 0 && outIdx + 1 < args.size) args[outIdx + 1] else null

        val req = Request.Builder().url(url).get().build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching ShellExecutionResult("$verb failed: HTTP ${resp.code} ${resp.message}", isError = true, exitCode = 1)
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (outName != null) {
                    val outFile = resolveSafePath(outName, safeRoot, cwd)
                    outFile.parentFile?.mkdirs()
                    outFile.writeBytes(bytes)
                    ShellExecutionResult("Downloaded ${bytes.size} bytes -> ${outFile.name}", filesChanged = true)
                } else {
                    val preview = bytes.toString(Charsets.UTF_8)
                    ShellExecutionResult(if (preview.length > 6000) preview.take(6000) + "\n...(truncated)" else preview)
                }
            }
        }.getOrElse { err ->
            ShellExecutionResult("$verb error: ${err.message}", isError = true, exitCode = 1)
        }
    }

    private fun handleZip(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        if (args.size < 2) return ShellExecutionResult("Usage: zip <out.zip> <source>", isError = true, exitCode = 1)
        val outFile = resolveSafePath(args[0], safeRoot, cwd)
        val src = resolveSafePath(args[1], safeRoot, cwd)
        if (!src.exists()) return ShellExecutionResult("zip: source not found: ${args[1]}", isError = true, exitCode = 1)
        outFile.parentFile?.mkdirs()
        var count = 0
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            val files = if (src.isFile) listOf(src) else src.walkTopDown().filter { it.isFile }.toList()
            for (f in files) {
                val entryName = if (src.isFile) f.name else f.relativeTo(src).path.replace("\\", "/")
                zos.putNextEntry(ZipEntry(entryName))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
                count++
            }
        }
        return ShellExecutionResult("Packed $count file(s) -> ${outFile.name} (${outFile.length()} B)", filesChanged = true)
    }

    private fun handleUnzip(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        val archiveArg = args.firstOrNull { !it.startsWith("-") }
            ?: return ShellExecutionResult("Usage: unzip <archive.zip> [destDir]", isError = true, exitCode = 1)
        val archiveFile = resolveSafePath(archiveArg, safeRoot, cwd)
        if (!archiveFile.exists()) return ShellExecutionResult("unzip: file not found: $archiveArg", isError = true, exitCode = 1)
        val destArg = args.drop(1).firstOrNull { !it.startsWith("-") }
        val destDir = if (destArg != null) resolveSafePath(destArg, safeRoot, cwd) else cwd
        destDir.mkdirs()

        var count = 0
        ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name).canonicalFile
                if (outFile.path.startsWith(destDir.canonicalPath)) {
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { zis.copyTo(it) }
                        count++
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return ShellExecutionResult("Unpacked $count file(s) from ${archiveFile.name} -> ${destDir.name}/", filesChanged = true)
    }

    private fun handleTarExtract(verb: String, args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        val cIdx = args.indexOf("-C")
        val destDir = if (cIdx >= 0 && cIdx + 1 < args.size) resolveSafePath(args[cIdx + 1], safeRoot, cwd) else cwd
        val archiveArg = args.firstOrNull {
            !it.startsWith("-") && (it.endsWith(".tar.gz", true) || it.endsWith(".tgz", true) || it.endsWith(".tar", true))
        } ?: args.lastOrNull { !it.startsWith("-") }
            ?: return ShellExecutionResult("Usage: $verb -xzf <archive.tar.gz|tgz> [-C destDir]", isError = true, exitCode = 1)

        val archiveFile = resolveSafePath(archiveArg, safeRoot, cwd)
        if (!archiveFile.exists()) return ShellExecutionResult("Archive not found: $archiveArg", isError = true, exitCode = 1)

        val count = extractTarOrTgz(archiveFile, destDir, stripComponents = 0)
        return ShellExecutionResult("Extracted $count file(s) from ${archiveFile.name} -> ${destDir.name}/", filesChanged = true)
    }

    private fun handlePackageInstall(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        if (args.isEmpty()) {
            return ShellExecutionResult("Usage: npm install <package> | pkg install <package>", isError = true, exitCode = 1)
        }
        val sub = args[0].lowercase()
        if (sub != "install" && sub != "i" && sub != "add") {
            return ShellExecutionResult("Supported: npm install <package> | pkg install <package>", isError = true, exitCode = 1)
        }
        val pkgs = args.drop(1).filter { !it.startsWith("-") }
        if (pkgs.isEmpty()) return ShellExecutionResult("Specify at least one package name (e.g. npm install lodash).", isError = true, exitCode = 1)

        val logs = mutableListOf<String>()
        for (pkg in pkgs) {
            val cleanPkg = pkg.substringBefore("@").ifBlank { pkg }
            val metaUrl = "https://registry.npmjs.org/$cleanPkg/latest"
            val metaReq = Request.Builder().url(metaUrl).get().build()
            val tarballUrlAndVer = runCatching {
                okHttpClient.newCall(metaReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        logs.add("✗ $cleanPkg: registry HTTP ${resp.code}")
                        return@runCatching null
                    }
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val ver = obj["version"]?.jsonPrimitive?.contentOrNull ?: "latest"
                    val tarball = obj["dist"]?.jsonObject?.get("tarball")?.jsonPrimitive?.contentOrNull.orEmpty()
                    ver to tarball
                }
            }.getOrNull() ?: continue

            val (ver, tarballUrl) = tarballUrlAndVer
            if (tarballUrl.isBlank()) {
                logs.add("✗ $cleanPkg: tarball URL missing")
                continue
            }

            val dlReq = Request.Builder().url(tarballUrl).get().build()
            runCatching {
                okHttpClient.newCall(dlReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        logs.add("✗ $cleanPkg@$ver: download HTTP ${resp.code}")
                        return@use
                    }
                    val tgzBytes = resp.body?.bytes() ?: ByteArray(0)
                    val pkgDest = File(safeRoot, "node_modules/$cleanPkg")
                    pkgDest.mkdirs()
                    val count = extractTarGzStream(ByteArrayInputStream(tgzBytes), pkgDest, stripComponents = 1)
                    logs.add("✓ Installed $cleanPkg@$ver ($count files -> node_modules/$cleanPkg/)")
                }
            }.onFailure { err ->
                logs.add("✗ $cleanPkg: ${err.message}")
            }
        }
        return ShellExecutionResult(logs.joinToString("\n"), isError = logs.all { it.startsWith("✗") }, filesChanged = true)
    }

    private fun handleGitCommand(args: List<String>, safeRoot: File, cwd: File): ShellExecutionResult {
        if (args.isEmpty() || args[0] != "clone") {
            return ShellExecutionResult("Supported in-app: git clone <https://github.com/user/repo>", isError = true, exitCode = 1)
        }
        val repoUrl = args.drop(1).firstOrNull { it.startsWith("http") }?.trimEnd('/')?.removeSuffix(".git")
            ?: return ShellExecutionResult("Usage: git clone <https://github.com/owner/repo>", isError = true, exitCode = 1)
        val repoName = repoUrl.substringAfterLast("/").ifBlank { "repo" }
        val destDir = File(cwd, repoName)

        for (branch in listOf("main", "master")) {
            val zipUrl = "$repoUrl/archive/refs/heads/$branch.zip"
            val req = Request.Builder().url(zipUrl).get().build()
            val ok = runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val bytes = resp.body?.bytes() ?: return@use false
                    destDir.mkdirs()
                    var count = 0
                    ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val trimmedName = entry.name.substringAfter("/", "")
                            if (trimmedName.isNotBlank()) {
                                val out = File(destDir, trimmedName).canonicalFile
                                if (out.path.startsWith(destDir.canonicalPath)) {
                                    if (entry.isDirectory) out.mkdirs()
                                    else {
                                        out.parentFile?.mkdirs()
                                        FileOutputStream(out).use { zis.copyTo(it) }
                                        count++
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                    count > 0
                }
            }.getOrDefault(false)
            if (ok) {
                return ShellExecutionResult("✓ Cloned $repoName ($branch) -> ${destDir.name}/", filesChanged = true)
            }
        }
        return ShellExecutionResult("git clone failed for $repoUrl (main/master archive unreachable)", isError = true, exitCode = 1)
    }

    private fun runNativeAndroidShell(cmd: String, cwd: File): ShellExecutionResult {
        return runCatching {
            val pb = ProcessBuilder("/system/bin/sh", "-c", cmd).apply {
                directory(cwd)
                redirectErrorStream(true)
            }
            val proc = pb.start()
            val finished = proc.waitFor(15, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@runCatching ShellExecutionResult("Command timed out after 15s.", isError = true, exitCode = 124)
            }
            val out = proc.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
            val code = proc.exitValue()
            ShellExecutionResult(
                output = if (out.isBlank()) "(exit $code)" else out.take(12000),
                isError = code != 0,
                exitCode = code
            )
        }.getOrElse { err ->
            ShellExecutionResult("Shell error: ${err.message}", isError = true, exitCode = 1)
        }
    }

    private fun extractTarOrTgz(file: File, destDir: File, stripComponents: Int): Int {
        val isGz = file.name.endsWith(".gz", true) || file.name.endsWith(".tgz", true)
        FileInputStream(file).use { fis ->
            return if (isGz) {
                extractTarGzStream(fis, destDir, stripComponents)
            } else {
                extractTarStream(fis, destDir, stripComponents)
            }
        }
    }

    private fun extractTarGzStream(input: InputStream, destDir: File, stripComponents: Int): Int {
        GZIPInputStream(BufferedInputStream(input)).use { gzis ->
            return extractTarStream(gzis, destDir, stripComponents)
        }
    }

    private fun extractTarStream(input: InputStream, destDir: File, stripComponents: Int): Int {
        destDir.mkdirs()
        val header = ByteArray(512)
        var count = 0
        while (true) {
            val read = readFully(input, header)
            if (read < 512) break
            if (header.all { it == 0.toByte() }) break

            val rawName = header.copyOfRange(0, 100).toString(Charsets.UTF_8).trim('\u0000', ' ')
            val prefix = header.copyOfRange(345, 500).toString(Charsets.UTF_8).trim('\u0000', ' ')
            val fullName = if (prefix.isNotBlank()) "$prefix/$rawName" else rawName
            val sizeStr = header.copyOfRange(124, 136).toString(Charsets.UTF_8).trim('\u0000', ' ')
            val size = sizeStr.toLongOrNull(8) ?: 0L
            val typeFlag = header[156].toInt().toChar()

            val strippedName = if (stripComponents > 0) {
                fullName.split("/").drop(stripComponents).joinToString("/")
            } else fullName

            val data = ByteArray(size.toInt())
            if (size > 0) readFully(input, data)
            val pad = ((512 - (size % 512)) % 512).toInt()
            if (pad > 0) readFully(input, ByteArray(pad))

            if (strippedName.isNotBlank() && (typeFlag == '0' || typeFlag == '\u0000')) {
                val out = File(destDir, strippedName).canonicalFile
                if (out.path.startsWith(destDir.canonicalPath)) {
                    out.parentFile?.mkdirs()
                    out.writeBytes(data)
                    count++
                }
            }
        }
        return count
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val r = input.read(buffer, total, buffer.size - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun tokenizeArgs(command: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        for (ch in command) {
            when {
                quote != null -> if (ch == quote) quote = null else cur.append(ch)
                ch == '"' || ch == '\'' -> quote = ch
                ch.isWhitespace() -> if (cur.isNotEmpty()) {
                    result.add(cur.toString())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) result.add(cur.toString())
        return result
    }

    companion object {
        private val HELP_TEXT = """
            Venom Antigravity In-App Shell Commands:
              File Ops   : pwd, cd, ls [-la], mkdir, touch, cat, head, tail, rm [-rf], cp, mv, echo ... > file
              Search     : grep <text> [path], find [path] [-name pat], wc <file>
              Network    : curl <url> [-o file], wget <url> [-o file]
              Packages   : npm install <pkg>, pkg install <pkg>, git clone <github-url>
              Archives   : zip <out.zip> <src>, unzip <file.zip> [dest], tar -xzf <file.tgz> [-C dest]
              System     : env, clear, help, or any standard Android /system/bin/sh command
        """.trimIndent()
    }
}
