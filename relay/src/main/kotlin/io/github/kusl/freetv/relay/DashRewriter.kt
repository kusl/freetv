package io.github.kusl.freetv.relay

import okhttp3.HttpUrl
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.IOException
import java.io.StringReader
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

internal object DashRewriter {
    private val root = Regex("""<(?:\w+:)?MPD[\s>]""")
    private val urlAttributes = setOf("media", "initialization", "index", "bitstreamSwitching", "sourceURL", "href")
    private val urlElements = setOf("Location", "PatchLocation")

    fun matches(head: String): Boolean = root.containsMatchIn(head)

    fun rewrite(manifest: String, base: HttpUrl, relay: (HttpUrl) -> String): String {
        if (manifest.contains("<!DOCTYPE", ignoreCase = true)) throw IOException("Document types are not allowed")
        val document = parse(manifest.removePrefix("\uFEFF").trimStart())
        val mpd = document.documentElement
        val hasBase = mpd.childElements().any { it.localName == "BaseURL" }
        rewrite(mpd, base, relay)
        if (!hasBase) {
            val name = mpd.prefix?.let { "$it:BaseURL" } ?: "BaseURL"
            val element = document.createElementNS(mpd.namespaceURI, name)
            element.textContent = relay(base.resolve(".") ?: base)
            mpd.insertBefore(element, mpd.firstChild)
        }
        return StringWriter().also {
            TransformerFactory.newInstance().newTransformer().transform(DOMSource(document), StreamResult(it))
        }.toString()
    }

    private fun parse(manifest: String): Document = try {
        DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(InputSource(StringReader(manifest)))
    } catch (error: SAXException) {
        throw IOException("The manifest is not valid XML", error)
    }

    private fun rewrite(element: Element, parentBase: HttpUrl, relay: (HttpUrl) -> String) {
        val children = element.childElements()
        var base: HttpUrl? = null
        children.filter { it.localName == "BaseURL" }.forEach { child ->
            parentBase.resolve(child.textContent.trim())?.let { resolved ->
                base = base ?: resolved
                child.textContent = relay(resolved)
            }
        }
        val effectiveBase = base ?: parentBase
        for (index in 0 until element.attributes.length) {
            val attribute = element.attributes.item(index)
            if (attribute.localName in urlAttributes) {
                attribute.nodeValue = rewriteTemplate(attribute.nodeValue, effectiveBase, relay)
            }
        }
        children.forEach { child ->
            when (child.localName) {
                "BaseURL" -> Unit
                in urlElements -> parentBase.resolve(child.textContent.trim())?.let { child.textContent = relay(it) }
                else -> rewrite(child, effectiveBase, relay)
            }
        }
    }

    private fun rewriteTemplate(value: String, base: HttpUrl, relay: (HttpUrl) -> String): String {
        val absolute = value.startsWith("http://", true) || value.startsWith("https://", true)
        if (!absolute && !value.startsWith('/') && !value.contains("../")) return value
        val split = value.substringBefore('$').substringBefore('?').lastIndexOf('/') + 1
        val directory = base.resolve(value.substring(0, split)) ?: return value
        return relay(directory) + value.substring(split)
    }

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
}
