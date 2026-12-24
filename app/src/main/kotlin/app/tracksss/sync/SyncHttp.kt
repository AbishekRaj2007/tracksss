package app.tracksss.sync

import java.io.InputStream
import java.net.Socket
import java.security.MessageDigest

internal data class SyncRequest(val path: String, val code: String?, val tag: String?) {
    fun authorized(secret: String): Boolean =
        code != null && MessageDigest.isEqual(code.toByteArray(), secret.toByteArray())
}

/** The sync API only accepts two bounded HTTP requests and has no write route. */
internal fun readSyncRequest(input: InputStream): SyncRequest? {
    val header = StringBuilder()
    val deadline = System.nanoTime() + 3_000_000_000L
    while (header.length < 8192 && System.nanoTime() < deadline) {
        val byte = input.read()
        if (byte == -1 || (byte !in 32..126 && byte !in listOf(9, 10, 13))) return null
        header.append(byte.toChar())
        if (header.endsWith("\r\n\r\n")) {
            val lines = header.toString().dropLast(4).split("\r\n")
            val target = lines.first().split(' ')
            if (target.size != 3 || target.first() != "GET" || target.last() != "HTTP/1.1") return null
            val path = target[1]
            if (path != "/identity" && path != "/snapshot") return null
            val values = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon <= 0) return null
                val name = line.take(colon).lowercase()
                if (values.put(name, line.substring(colon + 1).trim()) != null) return null
            }
            if (values.containsKey("transfer-encoding") || values["content-length"]?.let { it != "0" } == true) {
                return null
            }
            return SyncRequest(
                path,
                values["authorization"]?.takeIf {
                    it.startsWith("Bearer ")
                }?.drop(7),
                values["if-none-match"]
            )
        }
    }
    return null
}

internal fun respond(socket: Socket, status: String, bytes: ByteArray? = null, tag: String? = null) {
    val headers = buildString {
        append("HTTP/1.1 $status\r\nConnection: close\r\nCache-Control: no-store\r\n")
        if (status != "204 No Content" &&
            status != "304 Not Modified"
        ) {
            append("Content-Length: ${bytes?.size ?: 0}\r\n")
        }
        if (bytes != null) append("Content-Type: application/json\r\n")
        if (tag != null) append("ETag: $tag\r\n")
        append("\r\n")
    }
    socket.getOutputStream().apply {
        write(headers.toByteArray(Charsets.US_ASCII))
        bytes?.let(::write)
        flush()
    }
}
