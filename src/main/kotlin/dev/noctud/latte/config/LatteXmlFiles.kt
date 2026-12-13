package dev.noctud.latte.config

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.project.Project
import com.intellij.util.xmlb.annotations.Attribute
import com.intellij.util.xmlb.annotations.Tag
import com.intellij.util.xmlb.annotations.XCollection

/** A `latte-intellij.xml` of the project or of a package it depends on. */
data class LatteXmlFile(
    val path: String,
    /** Belongs to a package in the vendor directory rather than to the project itself. */
    val library: Boolean,
    val data: LatteXmlData,
)

/**
 * The `latte-intellij.xml` files of a project, and the composer packages it has installed, as
 * [LatteXmlDiscovery] last found them.
 *
 * What was found is kept between sessions, outside the project, so that the templates indexed
 * while the IDE starts are parsed with the same definitions as before, not without them until the
 * files can be looked up again.
 */
@Service(Service.Level.PROJECT)
@State(name = "LatteXmlFiles", storages = [Storage(StoragePathMacros.CACHE_FILE)])
class LatteXmlFiles : PersistentStateComponent<LatteXmlFiles.PersistedState> {

    /** A file as found, with its text, from which [LatteXmlFile] is read again on load. */
    data class Found(val path: String, val library: Boolean, val vendorName: String, val text: String)

    @Volatile
    private var found: List<Found> = emptyList()

    @Volatile
    private var files: List<LatteXmlFile> = emptyList()

    @Volatile
    private var installedPackages: Set<String>? = null

    @Volatile
    private var modificationCount = 0L

    /** Changes whenever [files] or [installedPackages] do. */
    fun getModificationCount(): Long {
        return modificationCount
    }

    /** The files, those of the project first, then those of packages, each group by path. */
    fun files(): List<LatteXmlFile> {
        return files
    }

    /** The names of the installed composer packages, or null when they are not known. */
    fun installedPackages(): Set<String>? {
        return installedPackages
    }

    /** Replaces what is known with what was found; returns whether anything changed. */
    @Synchronized
    fun update(found: List<Found>, installedPackages: Set<String>?): Boolean {
        val sorted = found.distinctBy { it.path }.sortedWith(compareBy<Found> { it.library }.thenBy { it.path })
        if (sorted == this.found && installedPackages == this.installedPackages) {
            return false
        }

        this.found = sorted
        this.files = sorted.mapNotNull { file ->
            LatteXmlReader.read(file.text, LatteConfiguration.Vendor.OTHER, file.vendorName)?.let { LatteXmlFile(file.path, file.library, it) }
        }
        this.installedPackages = installedPackages
        modificationCount++
        return true
    }

    override fun getState(): PersistedState {
        val state = PersistedState()
        state.files = found.map { PersistedFile(it.path, it.library, it.vendorName, it.text) }.toMutableList()
        state.packagesKnown = installedPackages != null
        state.packages = installedPackages.orEmpty().sorted().toMutableList()
        return state
    }

    override fun loadState(state: PersistedState) {
        update(
            state.files.map { Found(it.path, it.library, it.vendorName, it.text) },
            if (state.packagesKnown) state.packages.toSet() else null,
        )
    }

    class PersistedState {
        @XCollection(propertyElementName = "files")
        var files: MutableList<PersistedFile> = mutableListOf()

        @Attribute
        var packagesKnown: Boolean = false

        @XCollection(propertyElementName = "packages", elementName = "package", valueAttributeName = "name")
        var packages: MutableList<String> = mutableListOf()
    }

    @Tag("file")
    class PersistedFile() {
        @Attribute
        var path: String = ""

        @Attribute
        var library: Boolean = false

        @Attribute
        var vendorName: String = ""

        @Tag("text")
        var text: String = ""

        constructor(path: String, library: Boolean, vendorName: String, text: String) : this() {
            this.path = path
            this.library = library
            this.vendorName = vendorName
            this.text = text
        }
    }

    companion object {
        /**
         * The project's files, or null in a project that has none: the default project behind the
         * settings for new projects, or a mock one where the service does not exist.
         */
        @JvmStatic
        fun getInstanceIfAvailable(project: Project): LatteXmlFiles? {
            if (project.isDefault) {
                return null
            }
            return project.getService(LatteXmlFiles::class.java)
        }
    }
}
