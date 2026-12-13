package dev.noctud.latte.config

import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.util.JDOMUtil
import dev.noctud.latte.presenter.ClassRules
import dev.noctud.latte.presenter.PresenterConventions.Role
import dev.noctud.latte.presenter.RoleRule
import dev.noctud.latte.settings.BaseLatteSettings
import dev.noctud.latte.settings.LatteArgumentSettings
import dev.noctud.latte.settings.LatteFilterSettings
import dev.noctud.latte.settings.LatteFunctionSettings
import dev.noctud.latte.settings.LatteTagSettings
import dev.noctud.latte.settings.LatteVariableSettings
import org.jdom.Element

/** What one `latte-intellij.xml` defines. */
data class LatteXmlData(
    val tags: List<LatteTagSettings> = emptyList(),
    val filters: List<LatteFilterSettings> = emptyList(),
    val functions: List<LatteFunctionSettings> = emptyList(),
    val variables: List<LatteVariableSettings> = emptyList(),
    val classRules: List<ClassRules> = emptyList(),
    /**
     * The file says it describes Latte or Nette itself, which the plugin already knows: an old copy
     * of the definitions the plugin used to ship. It may add names, but never replaces one.
     */
    val describesBuiltIns: Boolean = false,
)

/**
 * Reads `latte-intellij.xml`, both the version 1 files packages shipped for the old plugin and
 * version 2. Lenient: an entry it cannot use is skipped, an attribute or element it does not know
 * is ignored, and a file it cannot read at all is null, never an exception.
 */
object LatteXmlReader {

    const val FILE_NAME = "latte-intellij.xml"

    private val LOG = logger<LatteXmlReader>()

    /** What the plugin itself defines; a file claiming one of these is a copy of the built-ins. */
    private val BUILT_IN_VENDORS = setOf("latte", "nette/application", "nette/forms")

    private val TYPE_ALIASES = mapOf("LINK_DESTINATION" to LatteArgumentSettings.Type.LINK)

    private val ROLE_ELEMENTS = mapOf(
        "actions" to Role.ACTION,
        "signals" to Role.SIGNAL,
        "components" to Role.COMPONENT,
        "renderModes" to Role.RENDER_MODE,
    )

    /**
     * The definitions in the text, attributed to [vendor] and [vendorName] whatever the file says,
     * or null when the text is not a `<latte>` document.
     */
    fun read(text: CharSequence, vendor: LatteConfiguration.Vendor, vendorName: String): LatteXmlData? {
        val root = try {
            // JDOMUtil reads no DTD and resolves no external entity, so a DOCTYPE pointing at a
            // file that is not there costs nothing and cannot reach the disk or the network.
            JDOMUtil.load(text)
        } catch (e: Exception) {
            LOG.info("Cannot read a $FILE_NAME of $vendorName: ${e.message}")
            return null
        }

        // A file may name the namespace the editor gives it, urn:latte-intellij: its elements are
        // then all in it, and found in the namespace of the element they are in (see [named]).
        if (root.name != "latte") {
            return null
        }

        fun <T : BaseLatteSettings> T.attributed(): T = apply {
            setVendor(vendor)
            setVendorName(vendorName)
        }

        return LatteXmlData(
            tags = root.section("tags", "tag").mapNotNull { readTag(it)?.attributed() },
            filters = root.section("filters", "filter").mapNotNull { readFilter(it)?.attributed() },
            functions = root.section("functions", "function").mapNotNull { readFunction(it)?.attributed() },
            variables = root.section("variables", "variable").mapNotNull { readVariable(it)?.attributed() },
            classRules = root.children.mapNotNull { readClassRules(it) },
            describesBuiltIns = root.text("vendor").lowercase() in BUILT_IN_VENDORS,
        )
    }

    private fun readTag(element: Element): LatteTagSettings? {
        val name = element.text("name").ifEmpty { return null }
        val type = element.text("type").takeIf { LatteTagSettings.isValidType(it) } ?: return null

        return LatteTagSettings(
            name,
            LatteTagSettings.Type.valueOf(type),
            element.flag("allowedFilters") || element.flag("allowedModifiers"),
            element.text("arguments"),
            element.flag("multiLine"),
            element.text("deprecatedMessage").trim(),
            readArguments(element),
        )
    }

    private fun readFilter(element: Element): LatteFilterSettings? {
        val name = element.text("name").ifEmpty { return null }
        return LatteFilterSettings(name, element.text("description"), element.text("arguments"), element.text("insertColons"))
    }

    private fun readFunction(element: Element): LatteFunctionSettings? {
        val name = element.text("name").ifEmpty { return null }
        val function = LatteFunctionSettings(
            name,
            element.text("returnType").ifEmpty { "mixed" },
            element.text("arguments"),
            element.text("description"),
        )
        function.argumentSettings = readArguments(element)
        return function
    }

    private fun readVariable(element: Element): LatteVariableSettings? {
        val name = element.text("name").removePrefix("$").ifEmpty { return null }
        return LatteVariableSettings(name, element.text("type").ifEmpty { "mixed" })
    }

    private fun readArguments(element: Element): List<LatteArgumentSettings> {
        val arguments = element.named("arguments").firstOrNull() ?: return emptyList()
        return arguments.named("argument").mapNotNull { argument ->
            val name = argument.text("name").ifEmpty { return@mapNotNull null }
            val types = readTypes(argument.text("types")).ifEmpty { return@mapNotNull null }
            LatteArgumentSettings(name, types.toTypedArray(), argument.text("validType"), argument.flag("required"), argument.flag("repeatable"))
        }
    }

    /** The known types in a comma list; one this version does not know is left out. */
    private fun readTypes(text: String): List<LatteArgumentSettings.Type> {
        return text.split(",").map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { name ->
            TYPE_ALIASES[name] ?: LatteArgumentSettings.Type.values().firstOrNull { it.name == name }
        }.distinct()
    }

    private fun readClassRules(element: Element): ClassRules? {
        val kind = when (element.name) {
            "presenter" -> ClassRules.Kind.PRESENTER
            "component" -> ClassRules.Kind.COMPONENT
            else -> return null
        }
        val base = element.text("base").ifEmpty { return null }

        // An element given twice adds to the first: its prefixes and exclusions, and its attribute
        // when the first had none.
        val roles = ROLE_ELEMENTS.mapNotNull { (elementName, role) ->
            val roleElements = element.named(elementName).ifEmpty { return@mapNotNull null }
            val attribute = roleElements.firstNotNullOfOrNull { it.text("attribute").takeIf { name -> name.isNotEmpty() } }?.let { fqn(it) }
            val prefixes = roleElements.flatMap { it.list("prefix") }.distinct()
            if (attribute == null && prefixes.isEmpty()) {
                return@mapNotNull null
            }
            role to RoleRule(attribute, prefixes, roleElements.flatMap { it.list("exclude") }.toSet())
        }.toMap()

        val templates = element.named("templates").map { it.text("path") }.filter { it.isNotEmpty() }
        return ClassRules(kind, fqn(base), roles, templates)
    }

    /** The child elements of the name, in the namespace of this one, none or the file's own. */
    private fun Element.named(name: String): List<Element> {
        return getChildren(name, namespace)
    }

    private fun fqn(name: String): String {
        return "\\" + name.trim().trimStart('\\')
    }

    private fun Element.section(sectionName: String, entryName: String): List<Element> {
        return named(sectionName).flatMap { it.named(entryName) }
    }

    private fun Element.text(attribute: String): String {
        return getAttributeValue(attribute) ?: ""
    }

    private fun Element.flag(attribute: String): Boolean {
        return text(attribute).trim().equals("true", ignoreCase = true)
    }

    private fun Element.list(attribute: String): List<String> {
        return text(attribute).split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }
}
