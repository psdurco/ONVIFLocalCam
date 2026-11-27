package br.com.psdurco.onviflocalcam

import java.net.URI

/**
 * Modelo de dados de uma câmera cadastrada.
 *
 * - [endpoint]: URL do serviço ONVIF (ex.: http://192.168.1.10:80/onvif/device_service)
 *   ou vazio quando a câmera é cadastrada apenas por URL RTSP.
 * - [rtspUrl]: URL RTSP principal (alta resolução).
 * - [rtspUrlSecondary]: URL RTSP secundária/sub-stream (usada em mosaicos), opcional.
 * - [user]/[password]: credenciais de acesso.
 * - [favorite]: câmera marcada como favorita.
 */
data class Camera(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val endpoint: String,
    val rtspUrl: String,
    val rtspUrlSecondary: String = "",
    val user: String = "",
    val password: String = "",
    val favorite: Boolean = false
)

/**
 * Funções puras de validação, sem dependência do Android,
 * para permitir testes unitários simples.
 */
object Validation {

    private val IPV4 = Regex(
        "^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)" +
            "(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$"
    )

    private val HOSTNAME = Regex(
        "^[A-Za-z0-9]([A-Za-z0-9\\-]{0,61}[A-Za-z0-9])?" +
            "(\\.[A-Za-z0-9]([A-Za-z0-9\\-]{0,61}[A-Za-z0-9])?)*$"
    )

    fun isValidIpv4(s: String): Boolean = IPV4.matches(s.trim())

    fun isValidHostname(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty() || t.length > 253) return false
        if (!HOSTNAME.matches(t)) return false
        // Um TLD totalmente numérico não é um hostname válido (RFC 1123).
        val tld = t.substringAfterLast('.')
        if (tld.isNotEmpty() && tld.all { it.isDigit() }) return false
        return true
    }

    /** Host válido: IPv4 ou hostname. */
    fun isValidHost(s: String): Boolean = isValidIpv4(s) || isValidHostname(s)

    fun isValidPort(p: Int): Boolean = p in 1..65535

    fun parsePort(p: String): Int? = p.trim().toIntOrNull()?.takeIf { isValidPort(it) }

    /** Valida uma URL RTSP (rtsp://host[:porta]/caminho). */
    fun isValidRtsp(url: String): Boolean {
        val u = url.trim()
        if (!u.startsWith("rtsp://", ignoreCase = true)) return false
        return runCatching {
            val uri = URI(u)
            uri.host != null && (uri.port == -1 || isValidPort(uri.port))
        }.getOrDefault(false)
    }

    /** Aceita URL ONVIF completa, host puro ou vazio (câmera só RTSP). */
    fun isValidOnvifEndpoint(s: String): Boolean {
        val u = s.trim()
        if (u.isEmpty()) return true
        if (u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true)) {
            return runCatching { URI(u).host != null }.getOrDefault(false)
        }
        return isValidHost(u)
    }

    /** Converte um host/URL informado pelo usuário em endpoint ONVIF. */
    fun toOnvifEndpoint(input: String, defaultPort: Int = 80): String {
        val v = input.trim()
        if (v.isEmpty()) return ""
        if (v.startsWith("http://", ignoreCase = true) || v.startsWith("https://", ignoreCase = true)) return v
        if (v.contains("://")) return v
        // host puro (possivelmente host:porta)
        val hostPart = v.substringBefore('/')
        val path = if (v.contains('/')) v.substringAfter('/') else "onvif/device_service"
        val hasPort = hostPart.substringAfterLast(':', "").toIntOrNull() != null && hostPart.count { it == ':' } == 1
        val authority = if (hasPort) hostPart else "$hostPart:$defaultPort"
        return "http://$authority/$path"
    }
}
