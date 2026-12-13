package dev.noctud.latte.psi.impl.elements

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import dev.noctud.latte.config.LatteConfiguration
import dev.noctud.latte.psi.LatteMacroContent
import dev.noctud.latte.psi.LatteMacroTag
import dev.noctud.latte.psi.LatteNetteAttr
import dev.noctud.latte.psi.LattePhpContent
import dev.noctud.latte.psi.LattePhpMethod
import dev.noctud.latte.psi.LattePhpMethodArgs
import dev.noctud.latte.psi.LatteTypes
import dev.noctud.latte.psi.impl.LattePsiElementImpl
import dev.noctud.latte.reference.references.LinkDestinations
import dev.noctud.latte.settings.LatteArgumentSettings

/**
 * A string, which is a link destination where a function or a tag takes one: the destination of
 * `isLinkCurrent('Product:edit')`, or a destination written quoted, `{link 'Product:edit'}`.
 */
abstract class LattePhpStringElementImpl(node: ASTNode) : LattePsiElementImpl(node) {

    override fun getReferences(): Array<PsiReference> {
        return CachedValuesManager.getCachedValue(this) {
            CachedValueProvider.Result.create(computeReferences(), PsiModificationTracker.getInstance(project))
        }.clone()
    }

    private fun computeReferences(): Array<PsiReference> {
        val open = firstChild?.node?.elementType
        if (open != LatteTypes.T_PHP_SINGLE_QUOTE_LEFT && open != LatteTypes.T_PHP_DOUBLE_QUOTE_LEFT) {
            return PsiReference.EMPTY_ARRAY
        }
        // A string with variables in it is not known before it runs.
        if (children.any { it.node.elementType == LatteTypes.PHP_VARIABLE }) {
            return PsiReference.EMPTY_ARRAY
        }
        if (!isDestination()) {
            return PsiReference.EMPTY_ARRAY
        }

        val close = lastChild?.node?.elementType
        val end = if (lastChild != firstChild && (close == LatteTypes.T_PHP_SINGLE_QUOTE_RIGHT || close == LatteTypes.T_PHP_DOUBLE_QUOTE_RIGHT)) textLength - 1 else textLength
        val start = firstChild.textLength
        if (end <= start) {
            return PsiReference.EMPTY_ARRAY
        }
        return LinkDestinations.references(this, start, text.substring(start, end))
    }

    private fun isDestination(): Boolean {
        val configuration = LatteConfiguration.getInstance(project)

        val args = parent
        val method = args?.parent
        if (args is LattePhpMethodArgs && method is LattePhpMethod && method.isFunction) {
            val function = configuration.getFunction(method.methodName) ?: return false
            val index = function.argumentSettings.indexOfFirst { it.isLink() }
            return index >= 0 && isWholeArgument(index)
        }

        val content = parent as? LattePhpContent ?: return false
        val macroContent = content.parent as? LatteMacroContent ?: return false
        if (firstMeaningfulChild(content) != this || firstMeaningfulChild(macroContent) != content) {
            return false
        }

        val tagName = when (val tag = macroContent.parent) {
            is LatteMacroTag -> tag.macroName
            else -> (tag?.parent as? LatteNetteAttr ?: tag as? LatteNetteAttr)?.attrName?.text?.let { attributeTagName(it) }
        } ?: return false
        return configuration.getTag(tagName)?.argumentSettings?.firstOrNull()?.isLink() == true
    }

    /** Whether the string alone is the argument at the index, `'a'` in `f(x, 'a')` but not in `f(x, 'a' . $b)`. */
    private fun isWholeArgument(index: Int): Boolean {
        val before = generateSequence(prevSibling) { it.prevSibling }.filterNot { it is PsiWhiteSpace || it.isWhitespaceToken() }
        val after = generateSequence(nextSibling) { it.nextSibling }.filterNot { it is PsiWhiteSpace || it.isWhitespaceToken() }

        val previous = before.firstOrNull()
        val next = after.firstOrNull()
        if ((previous != null && previous.text != ",") || (next != null && next.text != ",")) {
            return false
        }
        return before.count { it.text == "," } == index
    }

    private fun firstMeaningfulChild(element: PsiElement): PsiElement? {
        return generateSequence(element.firstChild) { it.nextSibling }.firstOrNull { it !is PsiWhiteSpace && !it.isWhitespaceToken() }
    }

    private fun PsiElement.isWhitespaceToken(): Boolean {
        return node.elementType == LatteTypes.T_WHITESPACE
    }

    private fun LatteArgumentSettings.isLink(): Boolean {
        return argumentTypes?.contains(LatteArgumentSettings.Type.LINK) == true
    }

    private fun attributeTagName(attribute: String): String {
        return attribute.removePrefix("n:").removePrefix("inner-").removePrefix("tag-")
    }
}
