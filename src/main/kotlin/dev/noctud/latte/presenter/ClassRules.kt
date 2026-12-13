package dev.noctud.latte.presenter

import dev.noctud.latte.presenter.PresenterConventions.Role

/**
 * How the classes extending [baseClass] name their actions, signals and components, and where
 * their templates are. The rules of the nearest base class a class extends are the ones it follows.
 */
data class ClassRules(
    val kind: Kind,
    /** Fully qualified, with a leading backslash. */
    val baseClass: String,
    val roles: Map<Role, RoleRule>,
    /** Paths relative to the directory of the class, with `{presenter}`, `{action}` and `{class}` in them. */
    val templates: List<String>,
) {
    enum class Kind {
        /** Has actions and is what a link names, `Product` in `Product:edit`. */
        PRESENTER,

        /** Only rendered inside a presenter, with `{control}`. */
        COMPONENT,
    }
}

/**
 * Which methods play a role: those marked with [attribute], whose name is then the name a template
 * uses, or those starting with one of the [prefixes], which the name is the rest of.
 */
data class RoleRule(
    /** Fully qualified, with a leading backslash. */
    val attribute: String?,
    val prefixes: List<String>,
    /** Method names that never play the role. */
    val exclude: Set<String>,
)
