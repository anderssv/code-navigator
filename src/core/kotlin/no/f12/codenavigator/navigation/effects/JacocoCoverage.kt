package no.f12.codenavigator.navigation.effects

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The methods a JaCoCo XML report says ran (at least one instruction covered), as outermost class and method name. */
class JacocoCoverage(private val covered: Set<Pair<String, String>>, private val classes: Set<String>) {

    /**
     * [className].[method] ran when that method, or a lambda or inner class written in it (`Outer$method$1`,
     * `method$lambda$0`), did. Overloads share a name, so a covered overload covers its siblings.
     */
    fun covers(className: String, method: String): Boolean = covered.any { (c, m) ->
        c.substringBefore('$') == className && (c == className && m == method || "$$method" in "$c$" || m.startsWith("$method\$lambda"))
    }

    /** False for a class the report doesn't mention at all: it is not known whether tests ran it. */
    fun knows(className: String): Boolean = className in classes

    companion object {
        fun read(file: File): JacocoCoverage {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isValidating = false
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
            }
            val doc = factory.newDocumentBuilder().parse(file)
            val covered = mutableSetOf<Pair<String, String>>()
            val classes = mutableSetOf<String>()
            val classNodes = doc.getElementsByTagName("class")
            for (i in 0 until classNodes.length) {
                val cls = classNodes.item(i) as org.w3c.dom.Element
                val name = cls.getAttribute("name").replace('/', '.')
                classes += name.substringBefore('$')
                val methods = cls.getElementsByTagName("method")
                for (j in 0 until methods.length) {
                    val method = methods.item(j) as org.w3c.dom.Element
                    val counters = method.getElementsByTagName("counter")
                    val ran = (0 until counters.length).map { counters.item(it) as org.w3c.dom.Element }
                        .any { it.getAttribute("type") == "INSTRUCTION" && it.getAttribute("covered").toIntOrNull()?.let { n -> n > 0 } == true }
                    if (ran) covered += name to method.getAttribute("name")
                }
            }
            return JacocoCoverage(covered, classes)
        }
    }
}
