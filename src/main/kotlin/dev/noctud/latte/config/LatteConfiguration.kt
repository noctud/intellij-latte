package dev.noctud.latte.config

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.ModificationTracker
import com.intellij.openapi.util.UserDataHolderEx
import com.intellij.ui.JBColor
import dev.noctud.latte.php.LattePhpVariableUtil
import dev.noctud.latte.presenter.ClassRules
import dev.noctud.latte.settings.BaseLatteSettings
import dev.noctud.latte.settings.LatteArgumentSettings
import dev.noctud.latte.settings.LatteFilterSettings
import dev.noctud.latte.settings.LatteFunctionSettings
import dev.noctud.latte.settings.LatteSettings
import dev.noctud.latte.settings.LatteTagSettings
import dev.noctud.latte.settings.LatteVariableSettings
import dev.noctud.latte.utils.LatteTagsUtil
import java.io.Serializable

/**
 * The tags, filters, functions and variables a project's templates can use, and the presenter
 * rules they follow. The definitions come from four places, the first to define a name winning:
 * the project settings, the `latte-intellij.xml` files of the project, those of its packages, and
 * the plugin's own (Latte's, and Nette's when Nette is installed).
 *
 * The merge is computed once per change of any of them, not per call: the parser asks for a tag
 * at every tag it reads.
 */
class LatteConfiguration(private val project: Project) {

    enum class Vendor(private val label: String, private val textColor: JBColor) {
        OTHER("Other", JBColor.GREEN.darker() as JBColor),
        NETTE_APPLICATION("nette/application", JBColor.BLUE),
        NETTE_FORMS("nette/forms", JBColor.BLUE),
        LATTE("Latte", JBColor.ORANGE),
        CUSTOM("Custom", JBColor.GRAY);

        fun getName(): String = label

        fun getColor(): JBColor = textColor
    }

    class VendorResult(@JvmField val vendor: Vendor, @JvmField val vendorName: String) : Serializable {
        companion object {
            @JvmField
            val CUSTOM = VendorResult(Vendor.CUSTOM, "")
        }
    }

    @Volatile
    private var snapshot: Snapshot? = null

    fun getTag(name: String?): LatteTagSettings? = name?.let { snapshot().tags[it] }

    fun getFilter(name: String?): LatteFilterSettings? = name?.let { snapshot().filters[it] }

    fun getFunction(name: String?): LatteFunctionSettings? = name?.let { snapshot().functions[it] }

    fun getVariable(name: String?): LatteVariableSettings? = LattePhpVariableUtil.normalizePhpVariable(name)?.let { snapshot().variables[it] }

    val variables: Collection<LatteVariableSettings>
        get() = snapshot().variables.values

    fun getVariables(enableCustom: Boolean): Map<String, LatteVariableSettings> {
        return if (enableCustom) snapshot().variables else snapshot().definedVariables
    }

    val functions: Collection<LatteFunctionSettings>
        get() = snapshot().functions.values

    val tags: Map<String, LatteTagSettings>
        get() = snapshot().tags

    val filters: Map<String, LatteFilterSettings>
        get() = snapshot().filters

    /** Changes whenever the definitions do, for what is cached from them. */
    val modificationTracker: ModificationTracker = ModificationTracker { snapshot().version }

    /**
     * Everything about the tags that the parser reads, as one string: when it changes, templates
     * parsed before no longer match what parsing them now gives.
     */
    val parseFingerprint: String
        get() = snapshot().parseFingerprint

    /**
     * Names, as written in a template (`go`, `n:go`), of the tags whose first argument is a link
     * destination, other than those the lexer already knows.
     */
    val linkTags: Set<String>
        get() = snapshot().linkTags

    /** Names of the tags whose first argument is the name of a component, other than those the lexer already knows. */
    val componentTags: Set<String>
        get() = snapshot().componentTags

    /** The presenter and component rules, those of the project first. */
    val classRules: List<ClassRules>
        get() = snapshot().classRules

    fun getVendorForTag(name: String?): VendorResult = vendorOf(name?.let { snapshot().definedTags[it] })

    fun getVendorForFilter(name: String?): VendorResult = vendorOf(name?.let { snapshot().definedFilters[it] })

    fun getVendorForVariable(name: String?): VendorResult = vendorOf(name?.let { snapshot().definedVariables[it] })

    fun getVendorForFunction(name: String?): VendorResult = vendorOf(name?.let { snapshot().definedFunctions[it] })

    private fun vendorOf(settings: BaseLatteSettings?): VendorResult {
        return if (settings != null) VendorResult(settings.getVendor(), settings.getVendorName()) else VendorResult.CUSTOM
    }

    private fun snapshot(): Snapshot {
        val settings = LatteSettings.getInstance(project) ?: DEFAULT_SETTINGS
        val files = LatteXmlFiles.getInstanceIfAvailable(project)
        val key = SnapshotKey(settings, files)

        snapshot?.let { current ->
            if (current.key == key) {
                return current
            }
        }

        return Snapshot(key, settings, sources(settings, files), classRules(settings, files)).also { snapshot = it }
    }

    /** What is defined outside the settings, the first source to define a name winning. */
    private fun sources(settings: LatteSettings, files: LatteXmlFiles?): List<LatteXmlData> {
        val (copiesOfBuiltIns, own) = fileData(settings, files).partition { it.describesBuiltIns }
        val installed = files?.installedPackages()
        val bundled = BundledConfiguration.Source.values().filter { isEnabled(it, settings, installed) }.map { BundledConfiguration.get(it) }
        return own + bundled + copiesOfBuiltIns
    }

    /**
     * The presenter rules, those of the files first. The bundled ones are always there: a rule only
     * applies to classes extending its base class, so Nette's do nothing where Nette is not.
     */
    private fun classRules(settings: LatteSettings, files: LatteXmlFiles?): List<ClassRules> {
        val bundled = BundledConfiguration.Source.values().map { BundledConfiguration.get(it) }
        return (fileData(settings, files) + bundled).flatMap { it.classRules }
    }

    private fun fileData(settings: LatteSettings, files: LatteXmlFiles?): List<LatteXmlData> {
        return if (files != null && settings.enableXmlLoading) files.files().map { it.data } else emptyList()
    }

    /**
     * Everything the merge depends on. The lists of the settings are compared by identity, since
     * the settings pages replace them on apply, and by size, since the intentions add to them.
     */
    private class SnapshotKey(settings: LatteSettings, files: LatteXmlFiles?) {
        private val settingsModifications = settings.modificationCount
        private val settingsLists: List<Any?> = listOf(settings.tagSettings, settings.filterSettings, settings.functionSettings, settings.variableSettings)
        private val settingsSizes = settingsLists.map { (it as List<*>?)?.size ?: -1 }
        private val flags = listOf(
            settings.enableNette, settings.enableNetteForms, settings.enableXmlLoading, settings.enableDefaultVariables,
            settings.enableCustomMacros, settings.enableCustomModifiers, settings.enableCustomFunctions,
        )
        private val filesModifications = files?.getModificationCount() ?: -1

        override fun equals(other: Any?): Boolean {
            return other is SnapshotKey
                && settingsModifications == other.settingsModifications
                && filesModifications == other.filesModifications
                && settingsLists.indices.all { settingsLists[it] === other.settingsLists[it] }
                && settingsSizes == other.settingsSizes
                && flags == other.flags
        }

        override fun hashCode(): Int {
            return listOf(settingsModifications, filesModifications, settingsSizes, flags).hashCode()
        }
    }

    private class Snapshot(val key: SnapshotKey, settings: LatteSettings, sources: List<LatteXmlData>, val classRules: List<ClassRules>) {

        val version = VERSIONS.incrementAndGet()

        /** What the files and the plugin define, without the settings: where a name comes from, for the settings pages. */
        val definedTags = merge(sources.map { it.tags }, ::withTagArguments) { it.macroName }
        val definedFilters = merge(sources.map { it.filters }, { _, _ -> null }) { it.modifierName }
        val definedFunctions = merge(sources.map { it.functions }, ::withFunctionArguments) { it.functionName }
        val definedVariables = merge(sources.map { it.variables }, { _, _ -> null }) { it.varName }

        val tags = withCustom(settings.tagSettings.takeIf { settings.enableCustomMacros }, definedTags, ::withTagArguments) { it.macroName }
        val filters = withCustom(settings.filterSettings.takeIf { settings.enableCustomModifiers }, definedFilters, { _, _ -> null }) { it.modifierName }
        val functions = withCustom(settings.functionSettings.takeIf { settings.enableCustomFunctions }, definedFunctions, ::withFunctionArguments) { it.functionName }
        val variables = withCustom(settings.variableSettings.takeIf { settings.enableDefaultVariables }, definedVariables, { _, _ -> null }) { it.varName }

        val linkTags = argumentTags(tags, LatteArgumentSettings.Type.LINK, LatteTagsUtil.LINK_TAGS_LIST)
        val componentTags = argumentTags(tags, LatteArgumentSettings.Type.COMPONENT, LatteTagsUtil.CONTROL_TAGS_LIST)

        val parseFingerprint: String by lazy {
            buildString {
                for (tag in tags.values.sortedBy { it.macroName }) {
                    append(tag.macroName).append(' ').append(tag.macroType).append('\n')
                }
                append("links ").append(linkTags.sorted()).append('\n')
                append("components ").append(componentTags.sorted()).append('\n')
            }
        }
    }

    companion object {
        const val LATTE_HELP_URL = "https://latte.nette.org/"
        const val FORUM_URL = "https://forum.nette.org/"

        private val KEY = Key.create<LatteConfiguration>("latte.configuration")

        private val DEFAULT_SETTINGS = LatteSettings()

        private val VERSIONS = java.util.concurrent.atomic.AtomicLong()

        /** Whom the plugin's own definitions belong to. */
        private val BUNDLED_VENDORS = BundledConfiguration.Source.values().map { it.vendor }.toSet()

        @JvmStatic
        fun getInstance(project: Project): LatteConfiguration {
            project.getUserData(KEY)?.let { return it }
            return (project as UserDataHolderEx).putUserDataIfAbsent(KEY, LatteConfiguration(project))
        }

        /**
         * Nette's definitions are on unless they are turned off in the settings or the installed
         * packages are known and Nette is not among them. When nothing is known about the
         * packages, which is also the case before the first look at the project, they stay on as
         * they always were.
         */
        private fun isEnabled(source: BundledConfiguration.Source, settings: LatteSettings, installed: Set<String>?): Boolean {
            if (!settings.isEnabledSourceVendor(source.vendor)) {
                return false
            }
            val composerPackage = source.composerPackage
            return composerPackage == null || installed == null || composerPackage in installed
        }

        /**
         * The first definition of each name wins, but what it leaves out comes from the next:
         * see [withTagArguments].
         */
        private fun <T : Any> merge(sources: List<List<T>>, fill: (T, T) -> T?, name: (T) -> String?): Map<String, T> {
            val out = HashMap<String, T>()
            for (entries in sources) {
                for (entry in entries) {
                    val key = name(entry) ?: continue
                    val existing = out[key]
                    if (existing == null) {
                        out[key] = entry
                    } else {
                        fill(existing, entry)?.let { out[key] = it }
                    }
                }
            }
            return out
        }

        private fun <T : Any> withCustom(custom: List<T?>?, defined: Map<String, T>, fill: (T, T) -> T?, name: (T) -> String?): Map<String, T> {
            if (custom.isNullOrEmpty()) {
                return defined
            }
            val out = HashMap<String, T>()
            for (entry in custom) {
                if (entry != null) {
                    name(entry)?.let { out[it] = entry }
                }
            }
            for ((key, value) in defined) {
                val existing = out[key]
                if (existing == null) {
                    out[key] = value
                } else {
                    fill(existing, value)?.let { out[key] = it }
                }
            }
            return out
        }

        /**
         * A tag defined without arguments, as the exporter and the intentions define one, keeps the
         * arguments a lower source gives it: a project's export does not undo the link of a package's
         * own tag. Null when there is nothing to take.
         */
        private fun withTagArguments(tag: LatteTagSettings, lower: LatteTagSettings): LatteTagSettings? {
            if (!tag.argumentSettings.isNullOrEmpty() || lower.argumentSettings.isNullOrEmpty()) {
                return null
            }
            return LatteTagSettings(
                tag.macroName, tag.type, tag.isAllowedModifiers, tag.arguments ?: "", tag.isMultiLine, tag.deprecatedMessage ?: "", lower.argumentSettings,
            ).also {
                it.setVendor(tag.getVendor())
                it.setVendorName(tag.getVendorName())
            }
        }

        /** The same for a function: see [withTagArguments]. */
        private fun withFunctionArguments(function: LatteFunctionSettings, lower: LatteFunctionSettings): LatteFunctionSettings? {
            if (function.argumentSettings.isNotEmpty() || lower.argumentSettings.isEmpty()) {
                return null
            }
            return LatteFunctionSettings(function.functionName, function.functionReturnType, function.functionHelp, function.functionDescription).also {
                it.argumentSettings = lower.argumentSettings
                it.setVendor(function.getVendor())
                it.setVendorName(function.getVendorName())
            }
        }
        /**
         * The names of the tags whose first argument has the type, in every form a template can
         * write them, without the tags the lexer handles itself and without the plugin's own:
         * those parse as they always have, {ifCurrent} included.
         */
        private fun argumentTags(tags: Map<String, LatteTagSettings>, type: LatteArgumentSettings.Type, lexerTags: List<String>): Set<String> {
            val names = HashSet<String>()
            for (tag in tags.values) {
                val first = tag.argumentSettings?.firstOrNull() ?: continue
                if (tag.macroName in lexerTags || tag.getVendor() in BUNDLED_VENDORS || first.argumentTypes?.contains(type) != true) {
                    continue
                }
                val attributes = if (tag.type == LatteTagSettings.Type.ATTR_ONLY) {
                    listOf("n:" + tag.macroName)
                } else {
                    names.add(tag.macroName)
                    tag.allowedNetteAttributes
                }
                names.addAll(attributes.filter { it !in lexerTags })
            }
            return names
        }
    }
}
