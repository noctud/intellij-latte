package dev.noctud.latte.config

import com.google.gson.JsonParser
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileEditor.impl.LoadTextUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.util.Alarm
import com.intellij.util.FileContentUtil
import com.intellij.util.concurrency.AppExecutorUtil
import com.jetbrains.php.PhpIndex
import dev.noctud.latte.LatteFileType
import org.jetbrains.annotations.TestOnly

/**
 * Finds the `latte-intellij.xml` files of a project and its packages, and the installed composer
 * packages, whenever the project opens or one of them may have changed, and hands them to
 * [LatteXmlFiles].
 *
 * The templates are parsed according to the definitions, so when what the parser reads changes,
 * they are parsed and indexed again; any other change only refreshes the highlighting.
 */
@Service(Service.Level.PROJECT)
class LatteXmlDiscovery(private val project: Project) : Disposable {

    private val alarm = Alarm(Alarm.ThreadToUse.POOLED_THREAD, this)

    /** What the parser read when the templates were last parsed. */
    @Volatile
    private var parsedWith: String = LatteConfiguration.getInstance(project).parseFingerprint

    @Volatile
    private var reparses = 0

    /** How many times the templates were parsed and indexed again, for tests. */
    @TestOnly
    fun reparseCount(): Int {
        return reparses
    }

    init {
        project.messageBus.connect(this).subscribe(VirtualFileManager.VFS_CHANGES, object : BulkFileListener {
            override fun after(events: List<VFileEvent>) {
                val known = LatteXmlFiles.getInstanceIfAvailable(project)?.files()?.map { it.path }.orEmpty()
                if (events.any { isRelevant(it, known) }) {
                    schedule()
                }
            }
        })
    }

    override fun dispose() {
    }

    /**
     * Looks again shortly, once however many times it is asked to in the meantime. Tests look when
     * they want to, with [refreshNow], so that nothing changes under a test that does not expect it.
     */
    fun schedule() {
        if (project.isDisposed || ApplicationManager.getApplication().isUnitTestMode) {
            return
        }
        alarm.cancelAllRequests()
        alarm.addRequest(::refresh, DELAY_MS)
    }

    private fun refresh() {
        ReadAction.nonBlocking<Pair<List<LatteXmlFiles.Found>, Set<String>?>> { find() }
            .inSmartMode(project)
            .expireWith(this)
            .finishOnUiThread(ModalityState.nonModal()) { (found, packages) -> apply(found, packages) }
            .submit(AppExecutorUtil.getAppExecutorService())
    }

    /** Looks now and applies what it finds before returning, templates parsed again included. */
    @TestOnly
    fun refreshNow() {
        val (found, packages) = ReadAction.compute<Pair<List<LatteXmlFiles.Found>, Set<String>?>, RuntimeException> { find() }
        apply(found, packages)
    }

    /**
     * After a change of the project settings: parses the templates again when the change touched
     * what the parser reads, a custom tag added or the files turned off.
     */
    fun settingsChanged() {
        definitionsChanged()
    }

    private fun apply(found: List<LatteXmlFiles.Found>, packages: Set<String>?) {
        val files = LatteXmlFiles.getInstanceIfAvailable(project) ?: return
        if (files.update(found, packages)) {
            definitionsChanged()
        }
    }

    /**
     * Parses the templates again when what the parser reads changed, or else drops the caches
     * built from the old definitions.
     */
    private fun definitionsChanged() {
        val fingerprint = LatteConfiguration.getInstance(project).parseFingerprint
        if (fingerprint != parsedWith) {
            parsedWith = fingerprint
            reparseTemplates()
        } else {
            PsiManager.getInstance(project).dropPsiCaches()
            DaemonCodeAnalyzer.getInstance(project).restart()
        }
    }

    private fun reparseTemplates() {
        // A test sees the result before it goes on.
        if (ApplicationManager.getApplication().isUnitTestMode) {
            reparse(ReadAction.compute<List<VirtualFile>, RuntimeException> { templates() })
            return
        }
        ReadAction.nonBlocking<List<VirtualFile>> { templates() }
            .inSmartMode(project)
            .expireWith(this)
            .finishOnUiThread(ModalityState.nonModal()) { reparse(it) }
            .submit(AppExecutorUtil.getAppExecutorService())
    }

    private fun templates(): List<VirtualFile> {
        return FileTypeIndex.getFiles(LatteFileType.INSTANCE, GlobalSearchScope.allScope(project)).toList()
    }

    private fun reparse(templates: List<VirtualFile>) {
        LOG.info("Latte definitions changed, parsing ${templates.size} templates again")
        reparses++
        FileContentUtil.reparseFiles(project, templates, true)
    }

    private fun find(): Pair<List<LatteXmlFiles.Found>, Set<String>?> {
        val scope = GlobalSearchScope.allScope(project)
        val projectDir = project.guessProjectDir()

        val found = FilenameIndex.getVirtualFilesByName(LatteXmlReader.FILE_NAME, scope).mapNotNull { file ->
            val text = try {
                LoadTextUtil.loadText(file).toString()
            } catch (e: Exception) {
                LOG.info("Cannot read ${file.path}: ${e.message}")
                return@mapNotNull null
            }
            val packageName = packageName(file)
            LatteXmlFiles.Found(file.path, packageName != null, packageName ?: projectName(file, projectDir), text)
        }

        return found to installedPackages(scope, projectDir)
    }

    /**
     * The installed composer packages, from every `vendor/composer/installed.json` of the project
     * that has Latte among them, or null when there is none: a manifest without Latte is some
     * tool's, as in `tools/vendor`, and says nothing about the application, whose own vendor
     * directory may be somewhere the IDE does not see. Nette counts as installed when its classes
     * are there too.
     */
    private fun installedPackages(scope: GlobalSearchScope, projectDir: VirtualFile?): Set<String>? {
        val manifests = FilenameIndex.getVirtualFilesByName(INSTALLED_JSON, scope).filter { it.parent?.name == "composer" }.toMutableSet()
        projectDir?.findFileByRelativePath("vendor/composer/$INSTALLED_JSON")?.let { manifests.add(it) }

        val packages = mutableSetOf<String>()
        var readAny = false
        for (manifest in manifests) {
            val names = readPackageNames(manifest)?.takeIf { LATTE_PACKAGE in it } ?: continue
            packages.addAll(names)
            readAny = true
        }
        if (!readAny) {
            return null
        }

        val phpIndex = PhpIndex.getInstance(project)
        for ((composerPackage, phpClass) in PACKAGE_CLASSES) {
            if (phpIndex.getAnyByFQN(phpClass).isNotEmpty()) {
                packages.add(composerPackage)
            }
        }
        return packages
    }

    companion object {
        private val LOG = logger<LatteXmlDiscovery>()

        private const val DELAY_MS = 500
        private const val INSTALLED_JSON = "installed.json"
        private const val LATTE_PACKAGE = "latte/latte"

        /** A class each package with bundled definitions certainly has. */
        private val PACKAGE_CLASSES = mapOf(
            "nette/application" to "\\Nette\\Application\\UI\\Presenter",
            "nette/forms" to "\\Nette\\Forms\\Form",
            "nette/caching" to "\\Nette\\Caching\\Cache",
            "nette/assets" to "\\Nette\\Assets\\Registry",
        )

        @JvmStatic
        fun getInstance(project: Project): LatteXmlDiscovery {
            return project.getService(LatteXmlDiscovery::class.java)
        }

        /** Where the file was as well as where it is: a renamed or moved file is gone from the old place. */
        private fun isRelevant(event: VFileEvent, known: List<String>): Boolean {
            val oldPath = when (event) {
                is VFileMoveEvent -> event.oldParent.path + "/" + event.file.name
                is VFilePropertyChangeEvent -> if (event.propertyName == VirtualFile.PROP_NAME) event.file.parent?.path?.let { "$it/${event.oldValue}" } else null
                else -> null
            }
            return listOfNotNull(event.path, oldPath).any { path -> isRelevant(path, known) { event.file?.isDirectory == true } }
        }

        /**
         * The same, and also a change at a file found before, or at a directory holding one, as
         * when a folder of the project with a latte-intellij.xml is deleted.
         */
        @JvmStatic
        fun isRelevant(path: String, known: Collection<String>, isDirectory: () -> Boolean): Boolean {
            return known.any { it == path || it.startsWith("$path/") } || isRelevant(path, isDirectory)
        }

        /**
         * Whether a change at the path may change what is found: one of the files, or a package
         * directory appearing or going away, or the whole vendor directory, as composer does.
         * Directories elsewhere come and go too often to look each time. [isDirectory] is asked
         * last, being the one check that may reach the file system.
         */
        @JvmStatic
        fun isRelevant(path: String, isDirectory: () -> Boolean): Boolean {
            val name = path.substringAfterLast('/')
            if (name == LatteXmlReader.FILE_NAME || name == INSTALLED_JSON) {
                return true
            }
            return (name == "vendor" || path.contains("/vendor/")) && isDirectory()
        }

        /** `acme/widgets` for a file in `vendor/acme/widgets`, or null for a file of the project. */
        internal fun packageName(file: VirtualFile): String? {
            val segments = file.path.split('/')
            val vendor = segments.lastIndexOf("vendor")
            if (vendor < 0 || vendor + 3 >= segments.size) {
                return null
            }
            return segments[vendor + 1] + "/" + segments[vendor + 2]
        }

        private fun projectName(file: VirtualFile, projectDir: VirtualFile?): String {
            val directory = file.parent ?: return "project"
            if (projectDir == null) {
                return "project"
            }
            return VfsUtilCore.getRelativePath(directory, projectDir)?.ifEmpty { "project" } ?: "project"
        }

        /** The package names in an `installed.json`, of composer 2 (an object) or 1 (a list), or null if unreadable. */
        internal fun readPackageNames(manifest: VirtualFile): Set<String>? {
            return try {
                readPackageNames(String(manifest.contentsToByteArray(), Charsets.UTF_8))
            } catch (e: Exception) {
                LOG.info("Cannot read ${manifest.path}: ${e.message}")
                null
            }
        }

        @JvmStatic
        fun readPackageNames(json: String): Set<String>? {
            val root = try {
                JsonParser.parseString(json)
            } catch (e: Exception) {
                return null
            }
            val packages = when {
                root.isJsonArray -> root.asJsonArray
                root.isJsonObject -> root.asJsonObject.get("packages")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
                else -> return null
            }
            return packages.mapNotNull { entry ->
                entry.takeIf { it.isJsonObject }?.asJsonObject?.get("name")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            }.toSet()
        }
    }
}

/** Looks for the files once the project has opened. */
class LatteXmlDiscoveryActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        LatteXmlDiscovery.getInstance(project).schedule()
    }
}
