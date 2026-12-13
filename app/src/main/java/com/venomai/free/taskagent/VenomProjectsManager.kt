package com.venomai.free.taskagent

import android.content.Context
import android.os.Environment
import org.json.JSONObject
import java.io.File

enum class VenomProjectType(val label: String) {
    REACT_WEB("React / Vite"),
    STATIC_WEB("Website"),
    ANDROID_APK("Android APK"),
    PDF_DOC("PDF"),
    MARKDOWN("Markdown"),
    TEXT_FILE("Text"),
    CSV_DATA("CSV"),
    ZIP_ARCHIVE("ZIP"),
    FOLDER("Project Folder"),
    OTHER("File")
}

data class VenomProjectItem(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val type: VenomProjectType,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val itemCount: Int = 0,
    val hasIndexHtml: Boolean = false,
    val hasPackageJson: Boolean = false
)

data class TaskResumeCheckpoint(
    val taskId: String,
    val prompt: String,
    val projectFolderPath: String,
    val lastStepSummary: String,
    val inProgress: Boolean,
    val updatedAtMs: Long
)

/**
 * Manages the user's "My Projects" directory (default: /storage/emulated/0/VenomProjects/,
 * customizable in Settings) + crash/reboot-resilient Task Checkpoint persistence
 * + React auto-localhost & dual Local/Cloud Android APK build command helpers.
 */
class VenomProjectsManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getProjectsRootPath(): String {
        return prefs.getString(KEY_PROJECTS_ROOT, DEFAULT_PROJECTS_PATH)
            ?.trim()
            ?.ifBlank { DEFAULT_PROJECTS_PATH }
            ?: DEFAULT_PROJECTS_PATH
    }

    fun setProjectsRootPath(path: String) {
        prefs.edit().putString(KEY_PROJECTS_ROOT, path.trim().ifBlank { DEFAULT_PROJECTS_PATH }).apply()
    }

    fun resolveWritableRootDir(): File {
        val preferred = File(getProjectsRootPath())
        if (runCatching { preferred.mkdirs() || preferred.exists() }.getOrDefault(false) && preferred.canWrite()) {
            return preferred
        }
        val fallback = appContext.getExternalFilesDir("VenomProjects") ?: File(appContext.filesDir, "VenomProjects")
        fallback.mkdirs()
        return fallback
    }

    fun listProjects(): Result<List<VenomProjectItem>> = runCatching {
        val root = resolveWritableRootDir()
        val children = root.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        children.filterNot { it.name.startsWith(".") }.map { f ->
            val isDir = f.isDirectory
            val hasPkg = isDir && File(f, "package.json").exists()
            val hasHtml = isDir && (File(f, "index.html").exists() || File(f, "dist/index.html").exists())
            val type = detectType(f, hasPkg, hasHtml)
            val size = if (isDir) computeDirSizeLimited(f) else f.length()
            val count = if (isDir) f.listFiles()?.size ?: 0 else 1
            VenomProjectItem(
                name = f.name,
                absolutePath = f.absolutePath,
                isDirectory = isDir,
                type = type,
                sizeBytes = size,
                lastModifiedMs = f.lastModified(),
                itemCount = count,
                hasIndexHtml = hasHtml,
                hasPackageJson = hasPkg
            )
        }
    }

    fun renameProject(absolutePath: String, newNameRaw: String): Result<File> = runCatching {
        val cleanName = newNameRaw.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        require(cleanName.isNotEmpty()) { "Naya naam khali nahi ho sakta." }
        val src = File(absolutePath)
        require(src.exists()) { "Project ya file maujood nahi hai." }
        val dst = File(src.parentFile, cleanName)
        require(!dst.exists()) { "'$cleanName' naam se pehle se file ya folder maujood hai." }
        check(src.renameTo(dst)) { "Rename fail ho gaya — storage permission check karein." }
        dst
    }

    fun deleteProject(absolutePath: String): Result<Boolean> = runCatching {
        val target = File(absolutePath)
        require(target.exists()) { "File ya folder pehle hi delete ho chuka hai." }
        val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
        check(ok) { "Delete fail ho gaya — storage permission check karein." }
        true
    }

    fun buildReactLocalhostPrompt(project: VenomProjectItem): String {
        return "Open and serve the project at '${project.absolutePath}' on localhost right now. " +
            "If it is a React/Vite project (package.json present), run npm install (if node_modules missing) and npm run build, " +
            "then serve it on persistent localhost and return the exact live http://127.0.0.1:8788/index.html URL."
    }

    fun buildAndroidApkMasterPrompt(projectName: String, mode: String, requirements: String): String {
        val safeName = projectName.trim().ifBlank { "VenomAndroidApp" }
        val rootPath = resolveWritableRootDir().absolutePath
        val buildStrategy = if (mode.equals("cloud", ignoreCase = true)) {
            "Generate a complete Gradle Android Kotlin project inside '$rootPath/$safeName' with a ready-to-run .github/workflows/android-build.yml GitHub Actions APK workflow so it builds cleanly on GitHub Actions Cloud."
        } else {
            "Generate a complete Gradle Android Kotlin project inside '$rootPath/$safeName' AND attempt local Linux JDK/Gradle assembleDebug APK build inside the Built-In Linux Engine (also include .github/workflows/android-build.yml as cloud backup)."
        }
        return "$buildStrategy\n\nUser Requirements:\n$requirements"
    }

    // ─── Crash & Reboot Resilient Task Checkpoint ─────────────────────────────────

    fun saveCheckpoint(checkpoint: TaskResumeCheckpoint) {
        val obj = JSONObject().apply {
            put("taskId", checkpoint.taskId)
            put("prompt", checkpoint.prompt)
            put("projectFolderPath", checkpoint.projectFolderPath)
            put("lastStepSummary", checkpoint.lastStepSummary)
            put("inProgress", checkpoint.inProgress)
            put("updatedAtMs", checkpoint.updatedAtMs)
        }
        prefs.edit().putString(KEY_ACTIVE_CHECKPOINT, obj.toString()).apply()
    }

    fun loadPendingCheckpoint(): TaskResumeCheckpoint? {
        val raw = prefs.getString(KEY_ACTIVE_CHECKPOINT, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            if (!o.optBoolean("inProgress", false)) return null
            TaskResumeCheckpoint(
                taskId = o.optString("taskId"),
                prompt = o.optString("prompt"),
                projectFolderPath = o.optString("projectFolderPath"),
                lastStepSummary = o.optString("lastStepSummary"),
                inProgress = true,
                updatedAtMs = o.optLong("updatedAtMs", 0L)
            )
        }.getOrNull()
    }

    fun clearCheckpoint() {
        prefs.edit().remove(KEY_ACTIVE_CHECKPOINT).apply()
    }

    private fun detectType(f: File, hasPkg: Boolean, hasHtml: Boolean): VenomProjectType {
        if (f.isDirectory) {
            return when {
                hasPkg -> VenomProjectType.REACT_WEB
                hasHtml -> VenomProjectType.STATIC_WEB
                else -> VenomProjectType.FOLDER
            }
        }
        return when (f.extension.lowercase()) {
            "apk" -> VenomProjectType.ANDROID_APK
            "pdf" -> VenomProjectType.PDF_DOC
            "md", "markdown" -> VenomProjectType.MARKDOWN
            "txt", "log" -> VenomProjectType.TEXT_FILE
            "csv" -> VenomProjectType.CSV_DATA
            "zip", "tar", "gz" -> VenomProjectType.ZIP_ARCHIVE
            "html", "htm" -> VenomProjectType.STATIC_WEB
            else -> VenomProjectType.OTHER
        }
    }

    private fun computeDirSizeLimited(dir: File, maxFiles: Int = 200): Long {
        var total = 0L
        var visited = 0
        fun walk(curr: File) {
            if (visited >= maxFiles) return
            val children = curr.listFiles() ?: return
            for (c in children) {
                if (visited >= maxFiles) return
                if (c.name == "node_modules" || c.name == ".git") continue
                visited++
                if (c.isDirectory) walk(c) else total += c.length()
            }
        }
        walk(dir)
        return total
    }

    companion object {
        private const val PREFS_NAME = "venom_projects_studio_prefs"
        private const val KEY_PROJECTS_ROOT = "projects_root_path"
        private const val KEY_ACTIVE_CHECKPOINT = "active_task_checkpoint_v1"
        val DEFAULT_PROJECTS_PATH: String =
            File(Environment.getExternalStorageDirectory(), "VenomProjects").absolutePath
    }
}
