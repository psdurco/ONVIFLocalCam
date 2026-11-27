package br.com.psdurco.onviflocalcam

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Parsing de XML seguro: desabilita DTD, entidades externas e expansão de entidades,
 * mitigando ataques de XXE (XML External Entity) contra respostas ONVIF.
 */
object Xml {

    private const val DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl"
    private const val EXTERNAL_GENERAL = "http://xml.org/sax/features/external-general-entities"
    private const val EXTERNAL_PARAMETER = "http://xml.org/sax/features/external-parameter-entities"
    private const val ACCESS_EXTERNAL_DTD = "http://javax.xml.XMLConstants/property/accessExternalDTD"
    private const val ACCESS_EXTERNAL_SCHEMA = "http://javax.xml.XMLConstants/property/accessExternalSchema"

    fun newDocumentBuilderFactory(): DocumentBuilderFactory =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature(DISALLOW_DOCTYPE, true) }
            runCatching { setFeature(EXTERNAL_GENERAL, false) }
            runCatching { setFeature(EXTERNAL_PARAMETER, false) }
            runCatching { setAttribute(ACCESS_EXTERNAL_DTD, "") }
            runCatching { setAttribute(ACCESS_EXTERNAL_SCHEMA, "") }
            isXIncludeAware = false
            isCoalescing = false
            isIgnoringComments = true
        }

    fun parse(xmlText: String): Element {
        val builder = newDocumentBuilderFactory().newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        builder.setErrorHandler(null)
        val doc: Document = builder.parse(InputSource(StringReader(xmlText)))
        return doc.documentElement
    }

    /** Retorna todos os elementos filhos (qualquer namespace) com o nome local [name]. */
    fun elements(e: Element, name: String): List<Element> {
        val list = e.getElementsByTagNameNS("*", name)
        val out = ArrayList<Element>(list.length)
        for (i in 0 until list.length) {
            val item = list.item(i)
            if (item is Element) out.add(item)
        }
        return out
    }

    fun first(e: Element, name: String): Element? = elements(e, name).firstOrNull()

    fun text(e: Element, name: String): String = first(e, name)?.textContent?.trim().orEmpty()

    fun textOf(e: Element?): String = e?.textContent?.trim().orEmpty()

    /** Escapa texto para uso dentro de um documento XML. */
    fun escape(s: String): String = buildString(s.length + 16) {
        for (ch in s) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
