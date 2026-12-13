package dev.noctud.latte.parser

import com.intellij.lang.ASTNode
import com.intellij.lang.LightPsiParser
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiParser
import com.intellij.psi.tree.IElementType

/**
 * The generated parser, after [LatteArgumentTokens] has marked the arguments of the project's link
 * and component tags. Both a [PsiParser] and a [LightPsiParser], as the generated one is.
 */
class LatteProjectParser : PsiParser, LightPsiParser {

    override fun parse(root: IElementType, builder: PsiBuilder): ASTNode {
        LatteArgumentTokens.remap(builder)
        return LatteParser().parse(root, builder)
    }

    override fun parseLight(root: IElementType, builder: PsiBuilder) {
        LatteArgumentTokens.remap(builder)
        LatteParser().parseLight(root, builder)
    }
}
