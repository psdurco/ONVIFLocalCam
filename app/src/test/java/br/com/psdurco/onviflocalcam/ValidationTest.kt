package br.com.psdurco.onviflocalcam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationTest {

    @Test
    fun ipv4Valido() {
        assertTrue(Validation.isValidIpv4("192.168.1.10"))
        assertTrue(Validation.isValidIpv4("0.0.0.0"))
        assertTrue(Validation.isValidIpv4("255.255.255.255"))
        assertTrue(Validation.isValidIpv4("10.0.0.1"))
    }

    @Test
    fun ipv4Invalido() {
        assertFalse(Validation.isValidIpv4("999.1.1.1"))
        assertFalse(Validation.isValidIpv4("192.168.1"))
        assertFalse(Validation.isValidIpv4("192.168.1.10.5"))
        assertFalse(Validation.isValidIpv4("abc"))
        assertFalse(Validation.isValidIpv4("192.168.1.256"))
    }

    @Test
    fun hostnameValido() {
        assertTrue(Validation.isValidHostname("cam.local"))
        assertTrue(Validation.isValidHostname("camera"))
        assertTrue(Validation.isValidHostname("ipcam-01.example.com"))
    }

    @Test
    fun hostnameInvalido() {
        assertFalse(Validation.isValidHostname("-invalido"))
        assertFalse(Validation.isValidHostname(""))
        assertFalse(Validation.isValidHostname("câmera local"))
    }

    @Test
    fun hostAceitaIpOuHostname() {
        assertTrue(Validation.isValidHost("192.168.1.10"))
        assertTrue(Validation.isValidHost("cam.local"))
        assertFalse(Validation.isValidHost("999.999.999.999"))
    }

    @Test
    fun porta() {
        assertEquals(80, Validation.parsePort("80"))
        assertEquals(554, Validation.parsePort("554"))
        assertNull(Validation.parsePort("0"))
        assertNull(Validation.parsePort("65536"))
        assertNull(Validation.parsePort("abc"))
        assertNull(Validation.parsePort(""))
    }

    @Test
    fun rtspValido() {
        assertTrue(Validation.isValidRtsp("rtsp://192.168.1.10:554/stream1"))
        assertTrue(Validation.isValidRtsp("rtsp://cam.local/live/main"))
        assertTrue(Validation.isValidRtsp("RTSP://10.0.0.2/Streaming/Channels/101"))
    }

    @Test
    fun rtspInvalido() {
        assertFalse(Validation.isValidRtsp("http://192.168.1.10"))
        assertFalse(Validation.isValidRtsp("rtsp://"))
        assertFalse(Validation.isValidRtsp("rtsp://192.168.1.10:99999/x"))
        assertFalse(Validation.isValidRtsp(""))
    }

    @Test
    fun endpointOnvif() {
        assertEquals(
            "http://192.168.1.10:80/onvif/device_service",
            Validation.toOnvifEndpoint("192.168.1.10")
        )
        assertEquals(
            "http://192.168.1.10:8899/onvif/device_service",
            Validation.toOnvifEndpoint("192.168.1.10:8899")
        )
        assertEquals(
            "http://cam.local:80/onvif/device_service",
            Validation.toOnvifEndpoint("cam.local")
        )
        assertEquals(
            "http://cam.local:8000/onvif/device_service",
            Validation.toOnvifEndpoint("cam.local", 8000)
        )
        // URL completa é preservada.
        assertEquals(
            "https://cam.local/onvif/device_service",
            Validation.toOnvifEndpoint("https://cam.local/onvif/device_service")
        )
    }

    @Test
    fun endpointVazioPermitidoParaCameraSoRtsp() {
        assertTrue(Validation.isValidOnvifEndpoint(""))
    }
}
