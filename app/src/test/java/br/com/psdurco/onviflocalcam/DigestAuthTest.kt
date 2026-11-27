package br.com.psdurco.onviflocalcam

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestAuthTest {

    @Test
    fun geraCabecalhoDigestComQop() {
        val challenge = """Digest realm="testrealm@host.com", qop="auth,auth-int",
            nonce="dcd98b7102dd2f0e8b11d0f600bfb0c093", opaque="5ccc069c403ebaf9f0171e9517f40e41""""
        val header = DigestAuth.header("Mufasa", "Circle Of Life", "GET", "/dir/index.html", challenge)
        assertNotNull(header)
        assertTrue(header!!.contains("Digest "))
        assertTrue(header.contains("username=\"Mufasa\""))
        assertTrue(header.contains("realm=\"testrealm@host.com\""))
        assertTrue(header.contains("nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\""))
        assertTrue(header.contains("qop=auth"))
        assertTrue(header.contains("nc=00000001"))
        assertTrue(header.contains("cnonce="))
        assertTrue(header.contains("response="))
    }

    @Test
    fun geraCabecalhoSemQop() {
        val challenge = """Digest realm="r", nonce="abc123""""
        val header = DigestAuth.header("u", "p", "POST", "/onvif/device_service", challenge)
        assertNotNull(header)
        assertTrue(header!!.contains("username=\"u\""))
        assertTrue(!header.contains("qop="))
    }

    @Test
    fun retornaNuloParaOutroEsquema() {
        assertNull(DigestAuth.header("u", "p", "GET", "/", """Basic realm="r""""))
    }
}
