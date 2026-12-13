package dev.noctud.latte.config

import com.intellij.openapi.util.TextRange
import com.intellij.patterns.PlatformPatterns
import com.intellij.patterns.XmlPatterns
import com.intellij.psi.ElementManipulators
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.psi.PsiReferenceContributor
import com.intellij.psi.PsiReferenceProvider
import com.intellij.psi.PsiReferenceRegistrar
import com.intellij.psi.xml.XmlAttribute
import com.intellij.psi.xml.XmlAttributeValue
import com.intellij.psi.xml.XmlFile
import com.intellij.psi.xml.XmlFileNSInfoProvider
import com.intellij.util.ProcessingContext
import com.jetbrains.php.PhpIndex
import com.jetbrains.php.lang.psi.elements.PhpClass

/**
 * Gives every `latte-intellij.xml` the namespace of the plugin's schema, so the editor completes
 * and validates it without the file declaring anything, the old files with their DOCTYPE included.
 */
class LatteXmlNamespaceProvider : XmlFileNSInfoProvider {

    override fun getDefaultNamespaces(file: XmlFile): Array<Array<String>>? {
        return if (file.name == LatteXmlReader.FILE_NAME) arrayOf(arrayOf("", NAMESPACE)) else null
    }

    override fun overrideNamespaceFromDocType(file: XmlFile): Boolean {
        return file.name == LatteXmlReader.FILE_NAME
    }

    companion object {
        const val NAMESPACE = "urn:latte-intellij"
    }
}

/**
 * Makes the PHP classes a `latte-intellij.xml` names, the base class of a presenter rule and the
 * attribute marking actions, navigable, and keeps them right when the class is renamed.
 */
class LatteXmlReferenceContributor : PsiReferenceContributor() {

    override fun registerReferenceProviders(registrar: PsiReferenceRegistrar) {
        registrar.registerReferenceProvider(
            XmlPatterns.xmlAttributeValue()
                .withLocalName("base", "attribute")
                .inFile(PlatformPatterns.psiFile().withName(LatteXmlReader.FILE_NAME)),
            object : PsiReferenceProvider() {
                override fun getReferencesByElement(element: PsiElement, context: ProcessingContext): Array<PsiReference> {
                    val value = element as? XmlAttributeValue ?: return PsiReference.EMPTY_ARRAY
                    val tag = (value.parent as? XmlAttribute)?.parent ?: return PsiReference.EMPTY_ARRAY
                    if (tag.localName !in CLASS_TAGS) {
                        return PsiReference.EMPTY_ARRAY
                    }
                    val text = value.value
                    if (text.isBlank()) {
                        return PsiReference.EMPTY_ARRAY
                    }
                    val start = value.valueTextRange.startOffset - value.textRange.startOffset
                    return arrayOf(PhpClassNameReference(value, TextRange(start, start + text.length), text))
                }
            },
        )
    }

    private class PhpClassNameReference(element: XmlAttributeValue, range: TextRange, private val name: String) :
        PsiReferenceBase<XmlAttributeValue>(element, range, true) {

        override fun resolve(): PsiElement? {
            val fqn = "\\" + name.trim().trimStart('\\')
            return PhpIndex.getInstance(element.project).getAnyByFQN(fqn).firstOrNull()
        }

        override fun handleElementRename(newElementName: String): PsiElement {
            val namespace = name.substringBeforeLast('\\', "")
            return super.handleElementRename(if (namespace.isEmpty()) newElementName else "$namespace\\$newElementName")
        }

        /** A class moved to another namespace: its new name, written the way the old one was. */
        override fun bindToElement(element: PsiElement): PsiElement {
            if (element !is PhpClass) {
                return super.bindToElement(element)
            }
            val fqn = if (name.trim().startsWith("\\")) element.fqn else element.fqn.removePrefix("\\")
            return ElementManipulators.handleContentChange(myElement, rangeInElement, fqn) ?: myElement
        }

        override fun isReferenceTo(element: PsiElement): Boolean {
            return element is PhpClass && element.manager.areElementsEquivalent(resolve(), element)
        }
    }

    companion object {
        /** The elements whose attributes name classes: the rules and the roles in them. */
        private val CLASS_TAGS = setOf("presenter", "component", "actions", "signals", "components", "renderModes")
    }
}
