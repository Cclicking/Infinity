// Adapted from Ncrust f0a97f9. See assets/licenses/Ncrust.txt (MIT).
package moe.megurine.music.music.service.netease

internal object QrLoginProtocol {
    const val UNIKEY_PATH = "/api/login/qrcode/unikey"
    const val CLIENT_LOGIN_PATH = "/api/login/qrcode/client/login"

    const val UNIKEY_TYPE = 3

    private const val QR_CONTENT_PREFIX = "https://music.163.com/login?codekey="

    private const val PC_OSVER = "Microsoft-Windows-10-Professional-build-19045-64bit"
    private const val PC_OS = "pc"
    private const val PC_APPVER = "3.1.17.204416"
    private const val PC_VERSIONCODE = "140"
    private const val PC_RESOLUTION = "1920x1080"
    private const val PC_CHANNEL = "netease"

    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"

    private const val HEX = "0123456789ABCDEF"

    fun pcHeader(deviceId: String, nowMs: Long, requestSuffix: Int): LinkedHashMap<String, String> =
        linkedMapOf(
            "osver" to PC_OSVER,
            "deviceId" to deviceId,
            "os" to PC_OS,
            "appver" to PC_APPVER,
            "versioncode" to PC_VERSIONCODE,
            "mobilename" to "",
            "buildver" to (nowMs / 1000).toString(),
            "resolution" to PC_RESOLUTION,
            "__csrf" to "",
            "channel" to PC_CHANNEL,
            "requestId" to "${nowMs}_${requestSuffix.toString().padStart(4, '0')}",
        )

    fun cookieHeader(header: Map<String, String>): String =
        header.entries.joinToString("; ") { (name, value) -> "${encodeComponent(name)}=${encodeComponent(value)}" }

    fun envelope(fields: Map<String, Any>, header: Map<String, String>): LinkedHashMap<String, Any> {
        val payload = LinkedHashMap<String, Any>(fields)
        payload["e_r"] = false
        payload["header"] = header
        return payload
    }

    fun unikeyFields(): Map<String, Any> = linkedMapOf("type" to UNIKEY_TYPE)

    fun clientLoginFields(unikey: String): Map<String, Any> = linkedMapOf("key" to unikey, "type" to UNIKEY_TYPE)

    fun qrContent(unikey: String): String = QR_CONTENT_PREFIX + unikey

    fun sessionCookie(setCookies: List<String>): String? {
        val jar = LinkedHashMap<String, String>()
        for (line in setCookies) {
            val pair = line.substringBefore(';').trim()
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val value = pair.substring(eq + 1)
            if (value.isEmpty()) continue
            jar[pair.substring(0, eq).trim()] = value
        }
        if (jar["MUSIC_U"].isNullOrEmpty()) return null
        return jar.entries.joinToString("; ") { (name, value) -> "$name=$value" }
    }

    fun encodeComponent(value: String): String {
        val sb = StringBuilder(value.length)
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xFF
            if (code < 0x80 && UNRESERVED.indexOf(code.toChar()) >= 0) {
                sb.append(code.toChar())
            } else {
                sb.append('%').append(HEX[code shr 4]).append(HEX[code and 0x0F])
            }
        }
        return sb.toString()
    }
}
