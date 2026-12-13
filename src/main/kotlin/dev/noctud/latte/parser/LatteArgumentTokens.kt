package dev.noctud.latte.parser

import com.intellij.lang.PsiBuilder
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import dev.noctud.latte.config.LatteConfiguration
import dev.noctud.latte.psi.LatteTypes

/**
 * Marks the destination of a link tag as a link and the name in a component tag as a component,
 * for the tags the project's definitions say take one.
 *
 * [dev.noctud.latte.lexer.LatteLookAheadLexer] does the same for the tags every project has
 * (`link`, `n:href`, `control`, ...). The others depend on the project, which a lexer cannot know
 * about, so they are marked here, before parsing, with the lexer's own rules: the run of names,
 * colons and slashes right after the tag name, up to the first whitespace or comma.
 */
object LatteArgumentTokens {

    private val WHITESPACES = TokenSet.create(TokenType.WHITE_SPACE, LatteTypes.T_WHITESPACE)

    private val TAG_TAGS = TokenSet.create(
        LatteTypes.T_HTML_TAG_ATTR_EQUAL_SIGN, LatteTypes.T_HTML_TAG_ATTR_SQ, LatteTypes.T_HTML_TAG_ATTR_DQ,
        LatteTypes.T_HTML_TAG_ATTR_CURLY_LEFT, LatteTypes.T_HTML_TAG_ATTR_CURLY_RIGHT,
    )

    private val COMPONENT_TOKENS = TokenSet.create(
        LatteTypes.T_PHP_IDENTIFIER, LatteTypes.T_PHP_ADDITIVE_OPERATOR, LatteTypes.T_CONTROL, LatteTypes.T_PHP_KEYWORD,
    )

    private val LINK_TOKENS = TokenSet.create(LatteTypes.T_PHP_IDENTIFIER, LatteTypes.T_CONTROL, LatteTypes.T_PHP_KEYWORD)

    /** Remaps the tokens of the builder, which must not have advanced yet. */
    @JvmStatic
    fun remap(builder: PsiBuilder) {
        val configuration = LatteConfiguration.getInstance(builder.project)
        val linkTags = configuration.linkTags
        val componentTags = configuration.componentTags
        if (linkTags.isEmpty() && componentTags.isEmpty()) {
            return
        }

        val remaps = compute(builder, linkTags, componentTags)
        if (remaps.isEmpty()) {
            return
        }

        val start = builder.mark()
        while (!builder.eof()) {
            remaps[builder.currentOffset]?.let { builder.remapCurrentToken(it) }
            builder.advanceLexer()
        }
        start.rollbackTo()
    }

    /** The new type of each token that changes, by its start offset. */
    private fun compute(builder: PsiBuilder, linkTags: Set<String>, componentTags: Set<String>): Map<Int, IElementType> {
        val text = builder.originalText
        val remaps = HashMap<Int, IElementType>()
        val links = Argument(linkTags)
        val components = Argument(componentTags)

        var i = 0
        while (true) {
            val original = builder.rawLookup(i) ?: break
            val start = builder.rawTokenTypeStart(i)
            val end = builder.rawTokenTypeStart(i + 1)
            val first = if (start in 0 until minOf(end, text.length)) text[start] else '\u0000'
            i++

            var type = original
            val wasComponent = components.active && (type in COMPONENT_TOKENS || (type == LatteTypes.T_MACRO_ARGS && (first == ':' || first == '-')))
            if (wasComponent) {
                type = LatteTypes.T_CONTROL
            }

            val wasLink = links.active && (type in LINK_TOKENS || (type == LatteTypes.T_MACRO_ARGS && (first == '#' || first == ':' || first == '/')))
            if (wasLink) {
                type = LatteTypes.T_LINK
            }

            if (type != original) {
                remaps[start] = type
            }

            if (type !in TAG_TAGS) {
                val isName = type == LatteTypes.T_MACRO_NAME || type == LatteTypes.T_HTML_TAG_NATTR_NAME
                val name = if (isName) text.subSequence(start, end).toString() else null
                links.next(type, name, wasLink)
                components.next(type, name, wasComponent)
            }
        }
        return remaps
    }

    /** Whether the tokens to come belong to the argument of one of the tags, as the lexer tracks it. */
    private class Argument(private val tags: Set<String>) {
        var active = false
            private set
        private var afterName = false

        fun next(type: IElementType, name: String?, remapped: Boolean) {
            val isTag = name != null && name in tags
            val isWhitespace = type in WHITESPACES
            active = (remapped && !isWhitespace) || (!remapped && afterName && isWhitespace) || isTag
            afterName = isTag
        }
    }
}
