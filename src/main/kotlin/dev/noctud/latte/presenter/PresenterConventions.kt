package dev.noctud.latte.presenter

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.psi.util.CachedValue
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import com.jetbrains.php.PhpIndex
import com.jetbrains.php.lang.psi.PhpFile
import com.jetbrains.php.lang.psi.elements.Method
import com.jetbrains.php.lang.psi.elements.PhpClass
import dev.noctud.latte.config.LatteConfiguration
import dev.noctud.latte.ext.allSubclasses
import dev.noctud.latte.ext.capitalized
import dev.noctud.latte.ext.decapitalized
import dev.noctud.latte.psi.LatteFile

/**
 * How presenters and components name things: which classes are presenters, which method a name in
 * a link or a `{control}` tag stands for, and which class a template belongs to.
 *
 * The rules come from the definitions ([ClassRules]): Nette's, where the role of a method is in its
 * name (`actionEdit` and `renderEdit` are the action `edit`, `handleDelete` the signal `delete`,
 * `createComponentMenu` the component `menu`), and any a `latte-intellij.xml` adds, such as an
 * application whose presenters mark their actions with an attribute.
 */
object PresenterConventions {

    /** What a method is to a template. */
    enum class Role {
        /** An action of a presenter, `edit` in `{link edit}`. */
        ACTION,

        /** A signal of a presenter or a component, `delete` in `{link delete!}`. */
        SIGNAL,

        /** A component of a presenter or a component, `menu` in `{control menu}`. */
        COMPONENT,

        /** A way of rendering a component, `sidebar` in `{control menu:sidebar}`. */
        RENDER_MODE,
    }

    /** The class a template belongs to, found from where the template is, and the action it renders. */
    data class TemplateOwner(val phpClass: PhpClass, val action: String?)

    /** What separates the presenter from the action in a template's name, `Product.edit.latte`. */
    private val TEMPLATE_NAME_SEPARATORS = listOf(".", "-", "_")

    private val RULES_BY_BASE = Key.create<Pair<List<ClassRules>, Map<String, ClassRules>>>("latte.presenter.rulesByBase")

    private val PRESENTERS = Key.create<CachedValue<List<PhpClass>>>("latte.presenter.presenters")

    private val PRESENTER_BASES = Key.create<CachedValue<List<PhpClass>>>("latte.presenter.bases")

    fun isUsedIn(project: Project): Boolean {
        return presenterBases(project).isNotEmpty()
    }

    /** Every presenter of the project, the abstract ones included. */
    fun presenters(project: Project): List<PhpClass> {
        return CachedValuesManager.getManager(project).getCachedValue(project, PRESENTERS, {
            CachedValueProvider.Result.create(computePresenters(project), *dependencies(project))
        }, false)
    }

    private fun computePresenters(project: Project): List<PhpClass> {
        val presenters = LinkedHashMap<String, PhpClass>()
        for (base in presenterBases(project)) {
            for (subclass in base.allSubclasses()) {
                if (isPresenter(subclass)) {
                    presenters.putIfAbsent(subclass.fqn, subclass)
                }
            }
        }
        return presenters.values.toList()
    }

    fun isPresenter(phpClass: PhpClass): Boolean {
        return applicableRules(phpClass).firstOrNull()?.kind == ClassRules.Kind.PRESENTER
    }

    /**
     * The name a link calls the presenter by, `Product` for `ProductPresenter`. An abstract
     * presenter stands for a module, so `BaseAdminPresenter` is `Admin`.
     */
    fun linkName(presenter: PhpClass): String {
        val name = presenter.name.removeSuffix("Presenter")
        if (!presenter.isAbstract) {
            return name
        }

        return if (name.startsWith("Abstract")) name.removePrefix("Abstract") else name.removePrefix("Base")
    }

    /**
     * The name a template calls the method by in the role, or null when it does not play the
     * role. The rules are those of [owner], the class the method was found on, or else of the class
     * that declares it.
     */
    fun memberName(method: Method, role: Role, owner: PhpClass? = null): String? {
        val rules = roleRules(owner ?: method.containingClass, role, method.project)
        if (rules.any { method.name in it.exclude }) {
            return null
        }
        return rules.firstNotNullOfOrNull { nameOf(method, it) }
    }

    /**
     * The method a template means by the name in the role. With prefixes, the first prefix that
     * names a method wins: an action is the action method when there is one, and the render method
     * otherwise.
     */
    fun findMember(phpClass: PhpClass, role: Role, name: String): Method? {
        for (rule in roleRules(phpClass, role, phpClass.project)) {
            if (rule.attribute != null) {
                val method = phpClass.findMethodByName(name)
                if (method != null && memberName(method, role, phpClass).equals(name, ignoreCase = true)) {
                    return method
                }
            }
            for (prefix in rule.prefixes) {
                val method = phpClass.findMethodByName(prefix + name.capitalized())
                if (method != null && memberName(method, role, phpClass) != null) {
                    return method
                }
            }
        }

        return null
    }

    /**
     * The class the template belongs to by where it is, with the action it renders: the rules that
     * say where templates are, `templates/{action}.latte`, say it exactly. Null when no rule's
     * templates match, and the class is guessed from names instead.
     */
    fun templateOwner(template: LatteFile): TemplateOwner? {
        // Asked for by every link and component reference of the template.
        val latteFile = template.originalFile as? LatteFile ?: template
        return CachedValuesManager.getCachedValue(latteFile) {
            CachedValueProvider.Result.create(computeTemplateOwner(latteFile), *dependencies(latteFile.project))
        }
    }

    private fun computeTemplateOwner(template: LatteFile): TemplateOwner? {
        val file = template.virtualFile ?: return null
        val project = template.project
        for (rules in LatteConfiguration.getInstance(project).classRules) {
            for (pattern in rules.templates) {
                val match = TemplatePattern.match(pattern, file.path) ?: continue
                val directory = file.fileSystem.findFileByPath(match.directory) ?: continue
                val owner = classesIn(directory, project).firstOrNull { phpClass ->
                    applicableTemplates(phpClass) == rules.templates
                        && (match.presenter == null || linkName(phpClass) == match.presenter)
                        && (match.className == null || phpClass.name == match.className)
                }
                if (owner != null) {
                    return TemplateOwner(owner, match.action)
                }
            }
        }
        return null
    }

    /**
     * Names of the presenters the template may belong to, the likeliest first: the presenter of
     * `{templateType App\UI\Product\ProductTemplate}`, then the one named after the template's
     * directory, then after the template itself - `Product/edit.latte`, `Product.edit.latte` and
     * `Product.latte` are all `Product`.
     */
    fun templatePresenterNames(template: LatteFile): List<String> {
        val names = mutableListOf<String>()

        val templateType = template.firstLatteTemplateType?.types?.firstOrNull()
        if (templateType != null) {
            names.add(templateType.removeSuffix("Template") + "Presenter")
            names.add(templateType.substringAfterLast("\\").replace("Template", ""))
        }

        val file = template.originalFile
        val directoryName = file.containingDirectory?.name?.capitalized()
        if (directoryName != null && directoryName !in names) {
            names.add(directoryName)
        }

        val fileName = file.name.removeSuffix(".latte").capitalized()
        for (separator in TEMPLATE_NAME_SEPARATORS) {
            if (fileName.contains(separator)) {
                names.add(fileName.substringBefore(separator))
            }
        }

        if (fileName !in names) {
            names.add(fileName)
        }

        return names
    }

    /**
     * Names of the actions the template may be rendered by, the likeliest first: `edit.latte` and
     * `Product.edit.latte` are `edit`, and `default` is always a candidate.
     */
    fun templateActionNames(template: LatteFile): List<String> {
        val fileName = template.originalFile.name.removeSuffix(".latte")
        val names = mutableListOf<String>()

        for (separator in TEMPLATE_NAME_SEPARATORS) {
            val action = fileName.split(separator).getOrNull(1)
            if (!action.isNullOrEmpty()) {
                names.add(action)
            }
        }

        names.add(fileName.decapitalized())
        if ("default" !in names) {
            names.add("default")
        }

        return names
    }

    /** The name the rule gives the method, or null when the method does not play the role under it. */
    private fun nameOf(method: Method, rule: RoleRule): String? {
        val name = method.name
        if (name in rule.exclude) {
            return null
        }
        // A rule may give both: the attribute marks a method, and so does the prefix.
        if (rule.attribute != null && method.attributes.any { it.fqn == rule.attribute }) {
            return name
        }

        val prefix = rule.prefixes.firstOrNull { name.startsWith(it) && name.length > it.length } ?: return null
        return name.removePrefix(prefix).decapitalized()
    }

    /**
     * Who decides the role on the class: the nearest rules up its class hierarchy that have the role.
     * A class no rule applies to, such as a trait, is read with every rule that has the role.
     */
    private fun roleRules(owner: PhpClass?, role: Role, project: Project): List<RoleRule> {
        if (owner != null) {
            val applicable = applicableRules(owner)
            if (applicable.isNotEmpty()) {
                return listOfNotNull(applicable.firstNotNullOfOrNull { it.roles[role] })
            }
        }
        return LatteConfiguration.getInstance(project).classRules.mapNotNull { it.roles[role] }.distinct()
    }

    /** Where the templates of the class are, by the nearest rules that say. */
    private fun applicableTemplates(phpClass: PhpClass): List<String>? {
        return applicableRules(phpClass).firstOrNull { it.templates.isNotEmpty() }?.templates
    }

    /** The rules of the class and of each class it extends, the nearest first. */
    private fun applicableRules(phpClass: PhpClass): List<ClassRules> {
        // Asked for every method of a class and every presenter of the project: each step up the
        // hierarchy is a lookup in the index.
        return CachedValuesManager.getCachedValue(phpClass) {
            CachedValueProvider.Result.create(computeApplicableRules(phpClass), *dependencies(phpClass.project))
        }
    }

    private fun computeApplicableRules(phpClass: PhpClass): List<ClassRules> {
        val byBase = rulesByBase(phpClass.project)
        if (byBase.isEmpty()) {
            return emptyList()
        }

        val out = mutableListOf<ClassRules>()
        val seen = HashSet<String>()
        var current: PhpClass? = phpClass
        while (current != null && seen.add(current.fqn)) {
            byBase[current.fqn]?.let { out.add(it) }
            current = current.superClass
        }
        return out
    }

    /** Each base class with its rules, the first defined winning, kept until the rules change. */
    private fun rulesByBase(project: Project): Map<String, ClassRules> {
        val rules = LatteConfiguration.getInstance(project).classRules
        project.getUserData(RULES_BY_BASE)?.let { (cachedFor, map) ->
            if (cachedFor === rules) {
                return map
            }
        }

        val map = LinkedHashMap<String, ClassRules>()
        for (rule in rules) {
            map.putIfAbsent(rule.baseClass, rule)
        }
        project.putUserData(RULES_BY_BASE, rules to map)
        return map
    }

    private fun presenterBases(project: Project): List<PhpClass> {
        return CachedValuesManager.getManager(project).getCachedValue(project, PRESENTER_BASES, {
            val index = PhpIndex.getInstance(project)
            val bases = LatteConfiguration.getInstance(project).classRules
                .filter { it.kind == ClassRules.Kind.PRESENTER }
                .map { it.baseClass }
                .distinct()
                .mapNotNull { index.getAnyByFQN(it).firstOrNull() }
            CachedValueProvider.Result.create(bases, *dependencies(project))
        }, false)
    }

    /** What the classes and their rules are derived from: the PHP code, and the definitions. */
    private fun dependencies(project: Project): Array<Any> {
        return arrayOf(PsiModificationTracker.getInstance(project), LatteConfiguration.getInstance(project).modificationTracker)
    }

    private fun classesIn(directory: VirtualFile, project: Project): List<PhpClass> {
        val psiManager = PsiManager.getInstance(project)
        return directory.children
            .filter { !it.isDirectory && it.extension == "php" }
            .mapNotNull { psiManager.findFile(it) as? PhpFile }
            .flatMap { file -> file.topLevelDefs.values().filterIsInstance<PhpClass>() }
    }
}
