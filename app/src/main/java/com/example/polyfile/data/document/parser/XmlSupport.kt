package com.example.polyfile.data.document.parser

import java.io.ByteArrayInputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.SAXParserFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** Parses XML into a DOM tree without ever loading external entities. */
internal fun parseXml(bytes: ByteArray): Element {
    val builder = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
    builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
    return builder.parse(ByteArrayInputStream(bytes)).documentElement
}

/** Streams XML into [handler], for parts that may be too large for a DOM tree. */
internal fun parseSax(bytes: ByteArray, handler: LocalSaxHandler) {
    val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
    parser.parse(ByteArrayInputStream(bytes), handler)
}

internal abstract class LocalSaxHandler : DefaultHandler() {
    override fun resolveEntity(publicId: String?, systemId: String?): InputSource = InputSource(StringReader(""))
}

/** Element or attribute name without its namespace prefix. */
internal val Node.local: String
    get() = localName ?: nodeName.substringAfter(':')

internal fun Node.nodes(): List<Node> = childNodes.let { list -> List(list.length) { list.item(it) } }

internal fun Node.elements(): List<Element> = nodes().filterIsInstance<Element>()

internal fun Node.child(name: String): Element? = elements().firstOrNull { it.local == name }

internal fun Node.children(name: String): List<Element> = elements().filter { it.local == name }

/** Depth-first search over all descendants. */
internal fun Node.descendants(name: String): List<Element> =
    elements().flatMap { (if (it.local == name) listOf(it) else emptyList()) + it.descendants(name) }

internal fun Element.attr(name: String): String? {
    for (index in 0 until attributes.length) {
        val attribute = attributes.item(index)
        if (attribute.local == name) return attribute.nodeValue
    }
    return null
}

/** Reads an attribute of the OOXML relationships namespace, such as `r:id` or `r:embed`. */
internal fun Element.relationAttr(name: String): String? {
    for (index in 0 until attributes.length) {
        val attribute = attributes.item(index)
        if (attribute.local == name && attribute.namespaceURI.orEmpty().endsWith("/relationships")) {
            return attribute.nodeValue
        }
    }
    return null
}
