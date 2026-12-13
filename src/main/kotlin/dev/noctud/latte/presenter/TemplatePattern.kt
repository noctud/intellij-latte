package dev.noctud.latte.presenter

import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Where templates are relative to the class they belong to, as a rule writes it:
 * `templates/{presenter}/{action}.latte` under the directory of the class file.
 */
internal object TemplatePattern {

    data class Match @JvmOverloads constructor(
        /** The directory of the class the template belongs to. */
        val directory: String,
        val presenter: String?,
        val action: String?,
        /** The short name of the class, `RatingWidget` in `{class}.latte`. */
        val className: String? = null,
    )

    private val PLACEHOLDER = Regex("\\{(presenter|action|class)}")

    /** A pattern as a regular expression with the placeholders in the order they appear, or null when unusable. */
    private class Compiled(val regex: Regex, val groups: List<String>)

    private val compiled = ConcurrentHashMap<String, Optional<Compiled>>()

    /** What the path says when it fits the pattern, or null when it does not. */
    fun match(pattern: String, path: String): Match? {
        val compiled = compiled.computeIfAbsent(pattern) { Optional.ofNullable(compile(it)) }.orElse(null) ?: return null
        val result = compiled.regex.find(path) ?: return null
        val values = compiled.groups.withIndex().associate { (index, name) -> name to result.groupValues[index + 2] }
        return Match(result.groupValues[1], values["presenter"], values["action"], values["class"])
    }

    private fun compile(pattern: String): Compiled? {
        val relative = pattern.trim().removePrefix("./").trimStart('/')
        if (relative.isEmpty() || relative.split('/').any { it == ".." || it == "." }) {
            return null
        }

        val regex = StringBuilder("^(.*)/")
        val groups = mutableListOf<String>()
        var last = 0
        for (placeholder in PLACEHOLDER.findAll(relative)) {
            regex.append(Regex.escape(relative.substring(last, placeholder.range.first)))
            regex.append("([^/]+?)")
            groups.add(placeholder.groupValues[1])
            last = placeholder.range.last + 1
        }
        regex.append(Regex.escape(relative.substring(last))).append('$')
        return Compiled(Regex(regex.toString()), groups)
    }
}
