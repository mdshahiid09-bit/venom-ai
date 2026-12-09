package com.venomai.free.buildstudio.web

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

            val bytes = targetFile.readBytes()
            val mime = guessMimeType(targetFile.name)
            val hdr = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: $mime\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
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
}
