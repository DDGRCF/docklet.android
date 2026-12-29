package dev.ddgrcf.docklet.data

import java.io.EOFException
import java.io.InputStream
import java.net.URI
import java.security.SecureRandom
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

/** 只接受显式回环地址。拒绝用户信息、隐式端口和宽松的 IPv4 表示。 */
internal class WebPreviewTarget private constructor(val url: String, val port: Int) {
    companion object {
        fun parse(url: String): WebPreviewTarget? {
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            if (!uri.scheme.equals("http", true) || uri.port !in 1024..65535 ||
                host.lowercase() !in setOf("localhost", "127.0.0.1") || uri.rawAuthority != "$host:" + uri.port ||
                uri.rawPath.startsWith("//") || '\\' in url
            ) return null
            val origin = "http://" + uri.rawAuthority.lowercase()
            val suffix = url.substringAfter("://").drop(uri.rawAuthority.length)
            return WebPreviewTarget(origin + (if (uri.rawPath.isEmpty()) "/" else "") + suffix, uri.port)
        }
    }
}

private val random = SecureRandom()
internal fun previewId() = ByteArray(16).also(random::nextBytes).toByteString().hex()

private const val MAX_HEAD = 24576
private const val AUTH = "X-Docklet-Preview"
private const val CRLF = "\r\n"
private val terminator = "\r\n\r\n".encodeUtf8()
private val token = Regex("[a-zA-Z0-9!#$%&'*+.^|~-]+")
private val hop = setOf("connection", "proxy-connection", "keep-alive", "te", "trailer", "upgrade",
    "proxy-authorization", "proxy-authenticate", "http2-settings")
private val stripRequest = hop + setOf("host", "cookie", "referer", "origin", AUTH.lowercase())
private val stripResponse = hop + setOf("set-cookie", "set-cookie2", "location", "alt-svc", "refresh", "x-docklet-preview-error",
    "clear-site-data", "report-to", "reporting-endpoints", "nel", "link", "service-worker-allowed", "cache-control")

internal data class PreviewRequest(val head: ByteString, val size: Int, val upgrade: Boolean, val bootstrap: Boolean)
internal data class PreviewResponse(val head: ByteString, val remainder: ByteString, val upgraded: Boolean)

private class Head(bytes: ByteString) {
    private val lines = bytes.string(Charsets.ISO_8859_1).removeSuffix("\r\n\r\n").split(CRLF)
    val first = lines.first()
    val fields = lines.drop(1).map {
        val name = it.substringBefore(':')
        require(':' in it && token.matches(name) && it.none { c -> c.code < 32 && c != '\t' || c.code == 127 })
        name.lowercase() to it.substringAfter(':').trim(' ', '\t')
    }

    init {
        require(first.all { it.code in 32..126 })
    }

    fun one(name: String): String? {
        val values = fields.filter { it.first == name }
        require(values.size <= 1)
        return values.firstOrNull()?.second
    }

    fun length(): Int {
        val raw = one("content-length") ?: return 0
        require(raw.isNotEmpty() && raw.all { it in '0'..'9' })
        return raw.toInt()
    }

    fun isWebSocket() = one("upgrade").equals("websocket", true) &&
        one("connection")?.split(',')?.any { it.trim().equals("upgrade", true) } == true
}

private fun String.wire() = toByteArray(Charsets.ISO_8859_1).toByteString()

/** 手机回环端口不是受信边界。每个 HTTP 请求先验证临时授权，再分配一个工作站流。 */
internal class WebPreviewHttp(target: WebPreviewTarget, localPort: Int) {
    private val authority = "127.0.0.1:$localPort"
    private val origin = "http://$authority"
    private val remote = URI(target.url).rawAuthority
    private val secret = previewId()
    private val cookieName = "docklet_" + previewId()
    private val cookie = "$cookieName=$secret"
    val expiredCookie = "$cookieName=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0"
    val url = origin + target.url.removePrefix("http://$remote")
    val headers = mapOf(AUTH to secret)

    fun allows(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme == "http" && uri.rawAuthority == authority && !uri.rawPath.startsWith("//")
    }.getOrDefault(false)

    fun request(input: InputStream): PreviewRequest {
        val buffer = Buffer()
        while (buffer.size < 4 || !buffer.rangeEquals(buffer.size - 4, terminator)) {
            require(buffer.size < MAX_HEAD)
            val b = input.read()
            if (b < 0) throw EOFException()
            buffer.writeByte(b)
        }
        val head = Head(buffer.readByteString())
        val line = head.first.split(' ')
        require(line.size == 3 && line.last() == "HTTP/1.1" && line[0] in
            setOf("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"))
        require(line[1].startsWith('/') && !line[1].startsWith("//") && '\\' !in line[1])
        require(head.one("host") == authority)
        val bootstrap = head.one(AUTH.lowercase()) == secret
        require(bootstrap || head.one("cookie")?.split(';')?.any { it.trim() == cookie } == true)
        val requestOrigin = head.one("origin")
        require(requestOrigin == null || requestOrigin == origin)
        require(head.one("sec-fetch-site") in setOf(null, "none", "same-origin"))
        require(head.one("transfer-encoding") == null && head.one("expect") == null)
        val size = head.length()
        require(size in 0..16 * 1024 * 1024)
        val ws = head.one("upgrade") != null
        if (ws) require(head.isWebSocket() && line[0] == "GET" && requestOrigin == origin &&
            size == 0 && head.one("sec-websocket-version") == "13" && !head.one("sec-websocket-key").isNullOrBlank())
        val encoded = buildString {
            append(head.first).append(CRLF).append("Host: $remote").append(CRLF)
            for ((name, value) in head.fields) {
                if (name !in stripRequest) append("$name: $value").append(CRLF)
            }
            if (requestOrigin != null) append("Origin: http://$remote").append(CRLF)
            append(if (ws) "Connection: Upgrade\r\nUpgrade: websocket" else "Connection: close")
            append("\r\n\r\n")
        }.wire()
        return PreviewRequest(encoded, size, ws, bootstrap)
    }

    // WebView 的导航回调不能覆盖重定向与 WebSocket，需要同时约束响应。
    suspend fun response(request: PreviewRequest, read: suspend () -> ByteString?): PreviewResponse {
        val buf = Buffer()
        var end = -1L
        while (end < 0) {
            require(buf.size < MAX_HEAD)
            buf.write(read() ?: throw EOFException())
            end = buf.indexOf(terminator)
        }
        require(end + 4 <= MAX_HEAD)
        val head = Head(buf.readByteString(end + 4))
        val code = head.first.split(' ', limit = 3)
        require(code.size >= 2 && code[0] in setOf("HTTP/1.0", "HTTP/1.1"))
        val upgraded = code[1] == "101"
        if (upgraded) require(request.upgrade && head.isWebSocket())
        else require(code[1].length == 3 && code[1].toInt() in 200..599)
        val transfer = head.one("transfer-encoding")
        if (transfer != null) require(transfer.equals("chunked", true) && head.one("content-length") == null)
        else head.length()
        val location = head.one("location")?.let {
            val uri = URI(it)
            require('\\' !in it && !it.startsWith("//"))
            if (uri.isAbsolute) {
                require(uri.scheme == "http" && uri.rawAuthority == remote)
                origin + it.removePrefix("http://$remote")
            } else it
        }
        val encoded = buildString {
            append(head.first).append(CRLF)
            for ((name, value) in head.fields) {
                if (name !in stripResponse) append("$name: $value").append(CRLF)
            }
            if (location != null) append("Location: $location").append(CRLF)
            if (request.bootstrap) append("Set-Cookie: $cookie; Path=/; HttpOnly; SameSite=Strict").append(CRLF)
            append("Content-Security-Policy: default-src 'self' data: blob:; script-src 'self' 'unsafe-inline' 'unsafe-eval'; ")
            append("style-src 'self' 'unsafe-inline'; connect-src 'self' ws://$authority; object-src 'none'; ")
            append("base-uri 'self'; form-action 'self'; frame-src 'none'; frame-ancestors 'none'; worker-src 'none'").append(CRLF)
            // 同源表单 POST 保留 Origin。发送给工作站前仍剥离 Referer。
            append("Referrer-Policy: same-origin").append(CRLF)
            append("Cache-Control: no-store").append(CRLF)
            append(if (upgraded) "Connection: Upgrade\r\nUpgrade: websocket" else "Connection: close")
            append("\r\n\r\n")
        }.wire()
        return PreviewResponse(encoded, buf.readByteString(), upgraded)
    }
}
