package br.com.psdurco.onviflocalcam

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Cliente ONVIF: descoberta WS-Discovery, chamadas SOAP com autenticação
 * WS-Security UsernameToken (PasswordDigest) e HTTP Basic/Digest,
 * consulta de informações do dispositivo e obtenção de URLs RTSP.
 */
object Onvif {

    const val DISCOVERY_ADDRESS = "239.255.255.250"
    const val DISCOVERY_PORT = 3702

    const val NS_SOAP12 = "http://www.w3.org/2003/05/soap-envelope"
    const val NS_ADDRESSING = "http://schemas.xmlsoap.org/ws/2004/08/addressing"
    const val NS_DISCOVERY = "http://schemas.xmlsoap.org/ws/2005/04/discovery"
    const val NS_DEVICE = "http://www.onvif.org/ver10/device/wsdl"
    const val NS_MEDIA = "http://www.onvif.org/ver10/media/wsdl"
    const val NS_MEDIA2 = "http://www.onvif.org/ver20/media/wsdl"
    const val NS_SCHEMA = "http://www.onvif.org/ver10/schema"
    const val NS_SECURITY = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"
    const val NS_WSU = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd"

    /** Portas TCP comumente utilizadas por câmeras ONVIF. */
    val COMMON_PORTS = intArrayOf(80, 8000, 8080, 8899, 554, 443, 8554, 8081, 5000, 2020, 37777)

    /** Portas HTTP usadas para serviço ONVIF. */
    val ONVIF_PORTS = intArrayOf(80, 8000, 8080, 8899, 443, 8081, 5000, 2020, 37777)

    /** Portas RTSP comuns (inclusive Tuya). */
    val RTSP_PORTS = intArrayOf(554, 8554)

    /** Tipo do dispositivo encontrado na rede. */
    enum class DeviceKind { ONVIF, RTSP, RTSP_TUYA }

    /** Resultado de descoberta: dispositivo ONVIF ou câmera RTSP pura. */
    data class FoundDevice(
        val endpoint: String,   // URL do serviço ONVIF (vazio para RTSP pura)
        val rtspUrl: String,    // URL RTSP pré-preenchida (vazia para ONVIF)
        val host: String,       // IP/host do dispositivo (para exibição)
        val kind: DeviceKind = DeviceKind.ONVIF
    )

    data class DeviceInfo(
        val manufacturer: String,
        val model: String,
        val firmware: String,
        val serialNumber: String,
        val hardwareId: String
    )

    data class StreamInfo(
        val token: String,
        val url: String,
        val name: String,
        val resolution: String,
        val codec: String
    )

    data class Capabilities(
        val deviceXAddr: String,
        val mediaXAddr: String,
        val media2XAddr: String,
        val services: Map<String, String>
    )

    // ---------------------------------------------------------------------
    // Descoberta WS-Discovery (UDP multicast)
    // ---------------------------------------------------------------------

    fun discover(timeoutMs: Long = 4000): List<String> {
        val found = linkedSetOf<String>()
        DatagramSocket().use { socket ->
            socket.soTimeout = 450
            socket.reuseAddress = true
            val probe = buildProbe().toByteArray(Charsets.UTF_8)
            val addr = InetAddress.getByName(DISCOVERY_ADDRESS)
            repeat(2) {
                runCatching {
                    socket.send(DatagramPacket(probe, probe.size, addr, DISCOVERY_PORT))
                }
            }
            val end = System.nanoTime() + timeoutMs * 1_000_000L
            while (System.nanoTime() < end) {
                try {
                    val packet = DatagramPacket(ByteArray(65507), 65507)
                    socket.receive(packet)
                    val body = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val root = runCatching { Xml.parse(body) }.getOrNull() ?: continue
                    Xml.elements(root, "XAddrs")
                        .flatMap { it.textContent.trim().split(Regex("\\s+")) }
                        .filter { it.startsWith("http://") || it.startsWith("https://") }
                        .forEach { found.add(it) }
                } catch (_: Exception) {
                    // Timeout ou pacote inválido: segue a escuta.
                }
            }
        }
        return found.toList()
    }

    private fun buildProbe(): String {
        val id = "urn:uuid:${UUID.randomUUID()}"
        return """<?xml version="1.0" encoding="UTF-8"?>
<s:Envelope xmlns:s="$NS_SOAP12" xmlns:a="$NS_ADDRESSING" xmlns:d="$NS_DISCOVERY" xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
  <s:Header>
    <a:MessageID>$id</a:MessageID>
    <a:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</a:To>
    <a:Action>${NS_DISCOVERY}/Probe</a:Action>
  </s:Header>
  <s:Body>
    <d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe>
  </s:Body>
</s:Envelope>"""
    }

    // ---------------------------------------------------------------------
    // Núcleo SOAP com autenticação
    // ---------------------------------------------------------------------

    private val secureRandom = SecureRandom()

    private fun passwordDigestHeader(user: String, password: String, created: String, nonce: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest(nonce + created.toByteArray(Charsets.UTF_8) + password.toByteArray(Charsets.UTF_8))
        val nonceB64 = Base64.encodeToString(nonce, Base64.NO_WRAP)
        val digestB64 = Base64.encodeToString(digest, Base64.NO_WRAP)
        return """<wsse:Security xmlns:wsse="$NS_SECURITY" xmlns:wsu="$NS_WSU">
  <wsse:UsernameToken>
    <wsse:Username>${Xml.escape(user)}</wsse:Username>
    <wsse:Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest">$digestB64</wsse:Password>
    <wsse:Nonce EncodingType="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary">$nonceB64</wsse:Nonce>
    <wsu:Created>$created</wsu:Created>
  </wsse:UsernameToken>
</wsse:Security>"""
    }

    /**
     * Envia uma requisição SOAP e devolve o elemento raiz da resposta.
     * Aplica WS-Security UsernameToken e, em caso de 401, tenta HTTP Basic/Digest.
     */
    fun soap(url: String, user: String, password: String, body: String, timeoutMs: Int = 5000): Element {
        val nonce = ByteArray(20).also { secureRandom.nextBytes(it) }
        val created = Instant.now().toString()
        val security = if (user.isBlank()) "" else passwordDigestHeader(user, password, created, nonce)
        val envelope = """<?xml version="1.0" encoding="UTF-8"?>
<s:Envelope xmlns:s="$NS_SOAP12" xmlns:d="$NS_DEVICE" xmlns:m="$NS_MEDIA" xmlns:m2="$NS_MEDIA2" xmlns:t="$NS_SCHEMA">
  <s:Header>$security</s:Header>
  <s:Body>$body</s:Body>
</s:Envelope>"""

        val http = HttpURLConnectionFactory.connect(url, "POST", timeoutMs)
        return try {
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
            if (user.isNotEmpty()) {
                http.setRequestProperty(
                    "Authorization",
                    "Basic " + Base64.encodeToString("$user:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                )
            }
            http.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }

            if (http.responseCode == 401 && user.isNotEmpty()) {
                val challenge = http.getHeaderField("WWW-Authenticate")
                http.disconnect()
                val retry = HttpURLConnectionFactory.connect(url, "POST", timeoutMs)
                retry.doOutput = true
                retry.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
                if (challenge != null) {
                    val auth = DigestAuth.header(user, password, "POST", URI(url).rawPath.ifEmpty { "/" }, challenge)
                        ?: "Basic " + Base64.encodeToString("$user:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    retry.setRequestProperty("Authorization", auth)
                }
                retry.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
                return readResponse(retry)
            }

            readResponse(http)
        } finally {
            http.disconnect()
        }
    }

    private fun readResponse(conn: HttpURLConnection): Element {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val root = runCatching { Xml.parse(text) }.getOrElse {
            throw OnvifException("Resposta SOAP inválida (HTTP $code).")
        }
        val fault = Xml.first(root, "Fault")
        if (fault != null) {
            val reason = Xml.text(fault, "Reason") + " " + Xml.text(fault, "Text")
            throw OnvifException("Falha ONVIF: ${reason.trim()}".trim())
        }
        if (code !in 200..299) throw OnvifException("HTTP $code.")
        return root
    }

    class OnvifException(message: String) : Exception(message)

    // ---------------------------------------------------------------------
    // Operações ONVIF
    // ---------------------------------------------------------------------

    fun deviceInfo(endpoint: String, user: String, password: String): DeviceInfo {
        val root = soap(endpoint, user, password, """<d:GetDeviceInformation/>""")
        return DeviceInfo(
            manufacturer = Xml.text(root, "Manufacturer"),
            model = Xml.text(root, "Model"),
            firmware = Xml.text(root, "FirmwareVersion"),
            serialNumber = Xml.text(root, "SerialNumber"),
            hardwareId = Xml.text(root, "HardwareId")
        )
    }

    fun capabilities(endpoint: String, user: String, password: String): Capabilities {
        val root = soap(endpoint, user, password, """<d:GetCapabilities><d:Category>All</d:Category></d:GetCapabilities>""")
        fun xaddr(parent: String): String {
            val cap = Xml.first(root, "Capabilities") ?: return ""
            val child = Xml.first(cap, parent) ?: return ""
            return Xml.text(child, "XAddr")
        }
        val services = linkedMapOf<String, String>()
        Xml.first(root, "Capabilities")?.let { caps ->
            listOf("Device", "Media", "Media2", "PTZ", "Imaging", "Events", "Analytics").forEach { name ->
                Xml.first(caps, name)?.let { child ->
                    val addr = Xml.text(child, "XAddr")
                    if (addr.isNotEmpty()) services[name] = addr
                }
            }
        }
        return Capabilities(
            deviceXAddr = xaddr("Device"),
            mediaXAddr = xaddr("Media"),
            media2XAddr = xaddr("Media2"),
            services = services
        )
    }

    /** Obtém a lista de URLs RTSP do dispositivo (perfis de mídia). */
    fun streams(endpoint: String, user: String, password: String): List<StreamInfo> {
        val caps = capabilities(endpoint, user, password)
        val results = mutableListOf<StreamInfo>()

        // Media1 (mais comum)
        if (caps.mediaXAddr.isNotEmpty()) {
            val media = sameHost(caps.mediaXAddr, endpoint)
            runCatching {
                val profilesRoot = soap(media, user, password, """<m:GetProfiles/>""")
                Xml.elements(profilesRoot, "Profiles").forEach { profile ->
                    val token = profile.getAttribute("token")
                    val name = Xml.text(profile, "Name")
                    val resolution = Xml.first(profile, "VideoEncoderConfiguration")?.let {
                        val w = Xml.text(it, "Width")
                        val h = Xml.text(it, "Height")
                        if (w.isNotEmpty() && h.isNotEmpty()) "${w}x$h" else ""
                    }.orEmpty()
                    val codec = Xml.first(profile, "VideoEncoderConfiguration")?.let {
                        Xml.text(it, "Encoding")
                    }.orEmpty()
                    val uri = streamUri(media, user, password, token)
                    if (uri.isNotEmpty()) {
                        results.add(StreamInfo(token, uri, name, resolution, codec))
                    }
                }
            }
        }

        // Fallback Media2
        if (results.isEmpty() && caps.media2XAddr.isNotEmpty()) {
            val media2 = sameHost(caps.media2XAddr, endpoint)
            runCatching {
                val profilesRoot = soap(media2, user, password, """<m2:GetProfiles/>""")
                Xml.elements(profilesRoot, "Profiles").forEach { profile ->
                    val token = profile.getAttribute("token")
                    val uri = streamUriMedia2(media2, user, password, token)
                    if (uri.isNotEmpty()) {
                        results.add(StreamInfo(token, uri, Xml.text(profile, "Name"), "", ""))
                    }
                }
            }
        }

        return results.distinctBy { it.url }
    }

    private fun streamUri(mediaUrl: String, user: String, password: String, token: String): String {
        val body = """<m:GetStreamUri>
  <m:StreamSetup>
    <t:Stream>RTP-Unicast</t:Stream>
    <t:Transport><t:Protocol>RTSP</t:Protocol></t:Transport>
  </m:StreamSetup>
  <m:ProfileToken>${Xml.escape(token)}</m:ProfileToken>
</m:GetStreamUri>"""
        return Xml.text(soap(mediaUrl, user, password, body), "Uri")
    }

    private fun streamUriMedia2(mediaUrl: String, user: String, password: String, token: String): String {
        val body = """<m2:GetStreamUri>
  <m2:ProfileToken>${Xml.escape(token)}</m2:ProfileToken>
  <m2:Protocol>rtsp</m2:Protocol>
</m2:GetStreamUri>"""
        return Xml.text(soap(mediaUrl, user, password, body), "Uri")
    }

    /** Garante que o host do serviço de mídia não aponte para outro equipamento. */
    private fun sameHost(serviceUrl: String, endpoint: String): String {
        val s = runCatching { URI(serviceUrl).host }.getOrNull()
        val e = runCatching { URI(endpoint).host }.getOrNull()
        return if (s != null && e != null && s == e) serviceUrl else endpoint
    }

    // ---------------------------------------------------------------------
    // Varredura controlada da sub-rede
    // ---------------------------------------------------------------------

    /**
     * Varre uma sub-rede (ex.: base "192.168.1") com limite de concorrência,
     * timeout por porta e cancelamento cooperativo. Detecta câmeras ONVIF e
     * câmeras RTSP puras (ex.: Tuya). Devolve os dispositivos encontrados.
     */
    suspend fun scanSubnet(
        baseAddress: String,
        hosts: IntRange = 1..254,
        concurrency: Int = 64,
        connectTimeoutMs: Int = 350,
        onProgress: (done: Int, total: Int) -> Unit,
        isCancelled: () -> Boolean
    ): List<FoundDevice> = withContext(Dispatchers.IO) {
        val found = ConcurrentHashMap<String, FoundDevice>()
        val semaphore = Semaphore(concurrency)
        val total = hosts.count()
        val checked = java.util.concurrent.atomic.AtomicInteger(0)

        coroutineScope {
            hosts.map { lastOctet ->
                async {
                    semaphore.withPermit {
                        if (isCancelled()) return@withPermit
                        val host = "$baseAddress.$lastOctet"
                        // 1) ONVIF (HTTP)
                        val onvifPort = ONVIF_PORTS.firstOrNull { p -> isPortOpen(host, p, connectTimeoutMs) }
                        if (onvifPort != null) {
                            val endpoint = "http://$host:$onvifPort/onvif/device_service"
                            if (probeOnvif(endpoint)) {
                                found[host] = FoundDevice(endpoint, "", host, DeviceKind.ONVIF)
                            }
                        }
                        // 2) RTSP pura (sem ONVIF)
                        if (!found.containsKey(host)) {
                            for (rp in RTSP_PORTS) {
                                val dev = probeRtsp(host, rp, 900)
                                if (dev != null) {
                                    found[host] = dev
                                    break
                                }
                            }
                        }
                    }
                    onProgress(checked.incrementAndGet(), total)
                }
            }.awaitAll()
        }

        found.values.sortedBy { it.endpoint + it.rtspUrl }
    }

    private fun isPortOpen(host: String, port: Int, timeoutMs: Int): Boolean =
        runCatching {
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs); true }
        }.getOrDefault(false)

    /**
     * Detecta um servidor RTSP puro (ex.: Tuya). Envia OPTIONS para confirmar o
     * protocolo e DESCRIBE para identificar o servidor (realm). Pré-preenche
     * a URL RTSP principal (/stream1 para Tuya).
     */
    fun probeRtsp(host: String, port: Int, timeoutMs: Int = 900): FoundDevice? =
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs)
                s.soTimeout = timeoutMs
                val out = s.getOutputStream()
                val input = s.getInputStream()

                fun readResp(): String {
                    val sb = StringBuilder()
                    val buf = ByteArray(4096)
                    while (true) {
                        val n = try {
                            input.read(buf)
                        } catch (_: Exception) {
                            -1
                        }
                        if (n <= 0) break
                        sb.append(String(buf, 0, n, Charsets.UTF_8))
                        if (sb.contains("\r\n\r\n")) break
                    }
                    return sb.toString()
                }

                out.write("OPTIONS rtsp://$host:$port/ RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: ONVIFLocalCam\r\n\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
                val opt = readResp()
                if (!opt.trimStart().startsWith("RTSP/1.0")) return@runCatching null

                out.write("DESCRIBE rtsp://$host:$port/ RTSP/1.0\r\nCSeq: 2\r\nAccept: application/sdp\r\n\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
                val desc = readResp()
                val isTuya = desc.contains("Tuya", ignoreCase = true)
                val path = if (isTuya) "/stream1" else "/"
                FoundDevice(
                    endpoint = "",
                    rtspUrl = "rtsp://$host:$port$path",
                    host = host,
                    kind = if (isTuya) DeviceKind.RTSP_TUYA else DeviceKind.RTSP
                )
            }
        }.getOrNull()

    /** Confirma que um endpoint responde ao protocolo ONVIF. */
    fun probeOnvif(endpoint: String, timeoutMs: Int = 1500): Boolean =
        runCatching {
            soap(endpoint, "", "", """<d:GetCapabilities><d:Category>Device</d:Category></d:GetCapabilities>""", timeoutMs)
            true
        }.getOrDefault(false)

    /** Lista os endereços IPv4 locais (um por interface de rede). */
    fun localIpv4Addresses(): List<String> {
        val addrs = mutableListOf<String>()
        runCatching {
            NetworkInterface.getNetworkInterfaces().toList().forEach { nif ->
                if (!nif.isUp || nif.isLoopback) return@forEach
                nif.inetAddresses.toList().forEach { addr ->
                    val host = addr.hostAddress ?: return@forEach
                    if (!addr.isLoopbackAddress && host.contains('.') && !host.contains(':') && Validation.isValidIpv4(host)) {
                        addrs.add(host)
                    }
                }
            }
        }
        return addrs.distinct()
    }

    /** Deriva as bases /24 a partir dos endereços locais. */
    fun localSubnetBases(): List<String> =
        localIpv4Addresses().map { it.substringBeforeLast('.') }.distinct()
}

/**
 * Implementação do HTTP Digest (RFC 2617) para autenticação de câmeras que
 * usam esse mecanismo no transporte HTTP em vez de WS-Security.
 */
object DigestAuth {

    fun header(user: String, password: String, method: String, uri: String, challenge: String): String? {
        if (!challenge.trim().startsWith("Digest ", ignoreCase = true)) return null
        val params = parseParams(challenge.substringAfter(' '))
        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        val qop = params["qop"]
        val opaque = params["opaque"]
        val algorithm = params["algorithm"]?.uppercase() ?: "MD5"
        val cnonce = randomHex(16)
        val nc = "00000001"

        fun md5(s: String): String = MessageDigest.getInstance("MD5")
            .digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        val ha1 = when (algorithm) {
            "MD5-SESS" -> md5("${md5("$user:$realm:$password")}:$nonce:$cnonce")
            else -> md5("$user:$realm:$password")
        }
        val ha2 = md5("$method:$uri")

        val response = if (qop != null) {
            val q = qop.split(',').map { it.trim() }.firstOrNull { it == "auth" || it == "auth-int" } ?: "auth"
            md5("$ha1:$nonce:$nc:$cnonce:$q:$ha2")
        } else {
            md5("$ha1:$nonce:$ha2")
        }

        return buildString {
            append("Digest username=\"$user\"")
            append(", realm=\"$realm\"")
            append(", nonce=\"$nonce\"")
            append(", uri=\"$uri\"")
            append(", response=\"$response\"")
            if (qop != null) {
                append(", qop=$qop")
                append(", nc=$nc")
                append(", cnonce=\"$cnonce\"")
            }
            if (algorithm != "MD5") append(", algorithm=$algorithm")
            if (opaque != null) append(", opaque=\"$opaque\"")
        }
    }

    private fun parseParams(header: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        val regex = Regex("""(\w+)\s*=\s*("([^"]*)"|([^,\s]+))""")
        regex.findAll(header).forEach { m ->
            val key = m.groupValues[1]
            val value = m.groupValues[3].ifEmpty { m.groupValues[4] }
            map[key] = value
        }
        return map
    }

    private fun randomHex(bytes: Int): String {
        val b = ByteArray(bytes).also { SecureRandom().nextBytes(it) }
        return b.joinToString("") { "%02x".format(it) }
    }
}

/** Abre uma conexão HTTP com timeout de conexão e leitura. */
object HttpURLConnectionFactory {
    fun connect(url: String, method: String, timeoutMs: Int): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.requestMethod = method
        return conn
    }
}
