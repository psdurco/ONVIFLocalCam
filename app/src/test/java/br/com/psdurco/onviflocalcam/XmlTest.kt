package br.com.psdurco.onviflocalcam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XmlTest {

    @Test
    fun parseBasico() {
        val e = Xml.parse("<root><child>valor</child></root>")
        assertEquals("valor", Xml.text(e, "child"))
    }

    @Test
    fun parseComNamespaces() {
        val xml = """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
            xmlns:d="http://www.onvif.org/ver10/device/wsdl">
            <s:Body><d:GetDeviceInformationResponse><d:Manufacturer>Test</d:Manufacturer></d:GetDeviceInformationResponse></s:Body>
        </s:Envelope>"""
        val e = Xml.parse(xml)
        assertEquals("Test", Xml.text(e, "Manufacturer"))
    }

    @Test
    fun escapeCorreto() {
        assertEquals("a&amp;b", Xml.escape("a&b"))
        assertEquals("&lt;x&gt;", Xml.escape("<x>"))
        assertEquals("&quot;q&quot;", Xml.escape("\"q\""))
        assertEquals("&apos;", Xml.escape("'"))
    }

    @Test
    fun naoResolveEntidadeExterna() {
        // Um parser vulnerável tentaria ler o arquivo e incluir seu conteúdo.
        // Com a proteção, o doctype é rejeitado OU a entidade não é resolvida.
        val xml = """<?xml version="1.0"?><!DOCTYPE r [<!ENTITY e SYSTEM "file:///etc/passwd">]><r>&e;</r>"""
        val result = runCatching { Xml.parse(xml).textContent }
        result.onSuccess { text ->
            assertFalse("Entidade externa foi resolvida", text.contains("root:"))
        }
        // Se a exceção foi lançada (doctype rejeitado), também está correto.
    }
}
