package com.venomai.free.antigravity.runtime

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLConnection
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class LocalServerState(
    val isRunning: Boolean = false,
    val port: Int = 0,
    val url: String = "",
    val projectId: String = "",
    val projectName: String = "",
    val startedAtMs: Long = 0L,
    val errorMessage: String? = null
)

/**
 * Real, genuine localhost HTTP server bound to 127.0.0.1:<free_port> serving
 * files directly from the app-managed local project workspace directory.
 * Never simulates or substitutes cloud URLs for localhost.
 */
class LocalWebsiteServer {

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val workerPool = Executors.newCachedThreadPool()
    private val running = AtomicBoolean(false)

    @Volatile
    private var activeRootDir: File? = null

    @Volatile
    private var currentState: LocalServerState = LocalServerState()

    fun state(): LocalServerState = currentState

    @Synchronized
    fun start(
        workspaceDir: File,
        projectId: String,
        projectName: String
    ): LocalServerState {
        stop()
        val indexFile = File(workspaceDir, "index.html")
        if (!workspaceDir.exists() || !indexFile.exists()) {
            currentState = LocalServerState(
                isRunning = false,
                projectId = projectId,
                projectName = projectName,
                errorMessage = "Missing index.html in local workspace."
            )
            return currentState
        }

        return try {
            val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
            val boundPort = socket.localPort
            serverSocket = socket
            activeRootDir = workspaceDir
            running.set(true)

            val url = "http://127.0.0.1:$boundPort"
            currentState = LocalServerState(
                isRunning = true,
                port = boundPort,
                url = url,
                projectId = projectId,
                projectName = projectName,
                startedAtMs = System.currentTimeMillis()
            )

            acceptThread = Thread {
                while (running.get() && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        workerPool.execute { handleClient(client, workspaceDir) }
                    } catch (_: Exception) {
                        if (!running.get()) break
                    }
                }
            }.apply {
                isDaemon = true
                name = "VenomLocalWebServer-$boundPort"
                start()
            }
            currentState
        } catch (e: Exception) {
            stop()
            currentState = LocalServerState(
                isRunning = false,
                projectId = projectId,
                projectName = projectName,
                errorMessage = e.message ?: "Failed to bind localhost HTTP server."
            )
            currentState
        }
    }

    @Synchronized
    fun restart(): LocalServerState {
        val dir = activeRootDir
        val prev = currentState
        if (dir == null || prev.projectId.isBlank()) {
            return LocalServerState(isRunning = false, errorMessage = "No previous workspace to restart.")
        }
        return start(dir, prev.projectId, prev.projectName)
    }

    @Synchronized
    fun stop(): LocalServerState {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        acceptThread = null
        currentState = LocalServerState(
            isRunning = false,
            projectId = currentState.projectId,
            projectName = currentState.projectName
        )
        return currentState
    }

    private fun handleClient(socket: Socket, rootDir: File) {
        socket.use { sock ->
            sock.soTimeout = 5000
            val input = sock.getInputStream()
            val headerBytes = ArrayList<Byte>()
            var prev4 = 0
            while (headerBytes.size < 8192) {
                val b = input.read()
                if (b == -1) break
                headerBytes.add(b.toByte())
                prev4 = (prev4 shl 8) or (b and 0xFF)
                if (prev4 == 0x0D0A0D0A) break
            }
            val reqLine = String(headerBytes.toByteArray(), Charsets.UTF_8)
                .lineSequence()
                .firstOrNull()
                .orEmpty()
            val rawPath = reqLine.split(" ").getOrElse(1) { "/" }
                .substringBefore('?')
                .substringBefore('#')
            val relPath = rawPath.trimStart('/').ifBlank { "index.html" }

            val canonicalRoot = rootDir.canonicalFile
            var targetFile = File(canonicalRoot, relPath).canonicalFile
            var isInsideRoot = targetFile.path.startsWith(canonicalRoot.path)

            // SPA / React Router fallback: clean route without extension serves index.html
            if ((!targetFile.exists() || !targetFile.isFile) && !relPath.substringAfterLast('/').contains('.')) {
                val spaIndex = File(canonicalRoot, "index.html").canonicalFile
                if (spaIndex.exists() && spaIndex.isFile) {
                    targetFile = spaIndex
                    isInsideRoot = true
                }
            }

            if (!isInsideRoot || !targetFile.exists() || !targetFile.isFile) {
                val body = "<h1>404 Not Found</h1><p>$relPath</p>".toByteArray(Charsets.UTF_8)
                val hdr = "HTTP/1.1 404 Not Found\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                sock.getOutputStream().write(hdr.toByteArray(Charsets.UTF_8) + body)
                sock.getOutputStream().flush()
                return
            }

            val rawBytes = targetFile.readBytes()
            val bytes = if (targetFile.name.equals("index.html", ignoreCase = true)) {
                val htmlStr = String(rawBytes, Charsets.UTF_8)
                transformHtmlForBrowserPreview(htmlStr, canonicalRoot).toByteArray(Charsets.UTF_8)
            } else {
                rawBytes
            }
            val mime = guessMimeType(targetFile.name)
            val hdr = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: $mime\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n"
            sock.getOutputStream().write(hdr.toByteArray(Charsets.UTF_8) + bytes)
            sock.getOutputStream().flush()
        }
    }

    private fun guessMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "jsx", "ts", "tsx" -> "text/javascript; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "woff2" -> "font/woff2"
            "woff" -> "font/woff"
            "ico" -> "image/x-icon"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "txt", "md" -> "text/plain; charset=utf-8"
            else -> URLConnection.guessContentTypeFromName(fileName) ?: "application/octet-stream"
        }
    }

    companion object {
        private val VITE_JSX_ENTRY_REGEX = Regex(
            "<script[^>]*type\\s*=\\s*[\"']module[\"'][^>]*src\\s*=\\s*[\"']([^\"']+\\.(?:jsx|tsx))[\"'][^>]*>\\s*</script>",
            RegexOption.IGNORE_CASE
        )

        /**
         * If a React 18 / Vite project's index.html uses a raw `<script type="module" src="/src/main.jsx">`
         * without an in-browser JSX transpiler, automatically bridges it to React 18 + Babel Standalone
         * so BOTH Android In-App Live Preview and Chrome render the real React app without a Node build step.
         */
        fun transformHtmlForBrowserPreview(html: String, rootDir: File): String {
            val lower = html.lowercase()
            // Already has Babel standalone or React UMD — serve untouched
            if (lower.contains("@babel/standalone") || lower.contains("babel.min.js") || lower.contains("react.production.min.js")) {
                return html
            }
            val match = VITE_JSX_ENTRY_REGEX.find(html) ?: return html
            val entrySrc = match.groupValues[1].trimStart('/')

            // Collect CSS files inside src/ so styles load automatically even if imported inside JSX
            val cssLinks = buildString {
                val srcDir = File(rootDir, "src")
                if (srcDir.exists() && srcDir.isDirectory) {
                    srcDir.walkTopDown()
                        .filter { it.isFile && it.extension.equals("css", ignoreCase = true) }
                        .sortedBy { it.path }
                        .forEach { cssFile ->
                            val rel = cssFile.relativeTo(rootDir).invariantSeparatorsPath
                            if (!html.contains(rel)) {
                                append("  <link rel=\"stylesheet\" href=\"/$rel\" />\n")
                            }
                        }
                }
            }

            // Collect all JS/JSX/TS/TSX source files under src/ for local relative module resolution
            val moduleListJson = buildString {
                append("[")
                val srcDir = File(rootDir, "src")
                val files = if (srcDir.exists() && srcDir.isDirectory) {
                    srcDir.walkTopDown()
                        .filter { it.isFile && it.extension.lowercase() in setOf("jsx", "tsx", "js", "ts") }
                        .map { "/" + it.relativeTo(rootDir).invariantSeparatorsPath }
                        .sorted()
                        .toList()
                } else {
                    listOf("/$entrySrc")
                }
                append(files.joinToString(",") { "\"$it\"" })
                append("]")
            }

            val runtimeBootstrap = """
$cssLinks  <script crossorigin src="https://unpkg.com/react@18/umd/react.production.min.js"></script>
  <script crossorigin src="https://unpkg.com/react-dom@18/umd/react-dom.production.min.js"></script>
  <script src="https://unpkg.com/@babel/standalone/babel.min.js"></script>
  <script>
  (async function() {
    const ENTRY = "/$entrySrc";
    const KNOWN_FILES = $moduleListJson;
    const sources = {};
    await Promise.all(KNOWN_FILES.map(async (p) => {
      try {
        const res = await fetch(p, { cache: "no-store" });
        if (res.ok) sources[p] = await res.text();
      } catch (e) {}
    }));
    const moduleCache = {};
    function resolvePath(fromPath, spec) {
      if (!spec.startsWith(".")) return spec;
      const baseParts = fromPath.split("/").slice(0, -1);
      for (const seg of spec.split("/")) {
        if (!seg || seg === ".") continue;
        if (seg === "..") baseParts.pop();
        else baseParts.push(seg);
      }
      const joined = "/" + baseParts.filter(Boolean).join("/");
      const candidates = [joined, joined + ".jsx", joined + ".tsx", joined + ".js", joined + ".ts", joined + "/index.jsx", joined + "/index.js"];
      return candidates.find(c => sources[c] !== undefined) || joined;
    }
    function localRequire(fromPath, spec) {
      if (spec === "react") return Object.assign({ default: window.React }, window.React);
      if (spec === "react-dom") return Object.assign({ default: window.ReactDOM }, window.ReactDOM);
      if (spec === "react-dom/client") return { default: window.ReactDOM, createRoot: window.ReactDOM.createRoot, hydrateRoot: window.ReactDOM.hydrateRoot };
      if (spec.endsWith(".css")) return {};
      const resolved = resolvePath(fromPath, spec);
      if (moduleCache[resolved]) return moduleCache[resolved].exports;
      const code = sources[resolved];
      if (!code) throw new Error("Module not found: " + spec + " (from " + fromPath + ")");
      const transformed = window.Babel.transform(code, {
        filename: resolved,
        presets: [["env", { modules: "commonjs" }], "react"]
      }).code;
      const mod = { exports: {} };
      moduleCache[resolved] = mod;
      const fn = new Function("require", "module", "exports", "React", "ReactDOM", transformed);
      fn((s) => localRequire(resolved, s), mod, mod.exports, window.React, window.ReactDOM);
      return mod.exports;
    }
    try {
      const entryMod = localRequire("/", ENTRY);
      const rootEl = document.getElementById("root");
      if (rootEl && rootEl.childNodes.length === 0) {
        const AppComp = entryMod.default || entryMod.App;
        if (AppComp && window.ReactDOM && window.ReactDOM.createRoot) {
          window.ReactDOM.createRoot(rootEl).render(window.React.createElement(AppComp));
        }
      }
    } catch (err) {
      console.error("React Preview Runtime Error:", err);
      const rootEl = document.getElementById("root");
      if (rootEl) {
        rootEl.innerHTML = '<div style="font-family:monospace;padding:16px;color:#fecdd3;background:#1f0d14;border:1px solid #f43f5e;border-radius:12px;margin:12px;"><strong>React Runtime Error</strong><pre style="white-space:pre-wrap;margin-top:8px;">' + String(err && err.stack ? err.stack : err) + '</pre></div>';
      }
    }
  })();
  </script>
"""
            return html.replace(match.value, runtimeBootstrap)
        }
    }
}
