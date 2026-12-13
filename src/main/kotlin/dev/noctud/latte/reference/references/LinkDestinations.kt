package dev.noctud.latte.reference.references

import com.intellij.codeInsight.completion.CompletionUtil
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import dev.noctud.latte.ext.isCapitalized

/** Link destinations as text: which parts they have, and the references to what the parts name. */
object LinkDestinations {

    /** Every capitalized name in the link, which are presenters wherever they are. */
    fun presenters(link: String): List<String> {
        return link
            .replace(CompletionUtil.DUMMY_IDENTIFIER_TRIMMED, "")
            .replace("/", "")
            .trim()
            .split(":")
            .filter { it.isNotEmpty() && it.isCapitalized() }
    }

    /**
     * The reference of one part of a link: [part] is its text, found at [offsetInLink] in the
     * whole [link], and at [range] in the element.
     */
    fun reference(element: PsiElement, range: TextRange, part: String, link: String, offsetInLink: Int, linkText: String? = null): PsiReference {
        val presenters = presenters(link)
        return LatteLinkReference(
            element,
            range,
            true,
            part.replace(CompletionUtil.DUMMY_IDENTIFIER_TRIMMED, ""),
            presenters.lastOrNull(),
            presenters.dropLast(1),
            presenters(link.substring(0, offsetInLink.coerceIn(0, link.length))),
            linkText,
        )
    }

    /**
     * The references of a destination written as a string, `'Product:edit'`, whose text starts at
     * [offset] in the element. A part is a name, with the `!` of a signal; colons and slashes
     * separate them, and a fragment after `#` is no part.
     */
    fun references(element: PsiElement, offset: Int, destination: String): Array<PsiReference> {
        val link = destination.substringBefore('#')
        val references = mutableListOf<PsiReference>()
        var start = -1
        for (i in 0..link.length) {
            val char = link.getOrNull(i)
            val isNamePart = char != null && (char.isLetterOrDigit() || char == '_' || char == '-' || char == '!')
            if (isNamePart && start < 0) {
                start = i
            } else if (!isNamePart && start >= 0) {
                val part = link.substring(start, i)
                references += reference(element, TextRange(offset + start, offset + i), part, link, start, link)
                start = -1
            }
        }
        return references.toTypedArray()
    }
}
