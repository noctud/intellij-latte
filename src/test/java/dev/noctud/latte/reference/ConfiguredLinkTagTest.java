package dev.noctud.latte.reference;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import dev.noctud.latte.config.LatteXmlDiscovery;
import dev.noctud.latte.syntaxHighlighter.LatteSyntaxHighlighter;

import java.util.List;

/**
 * Tags a {@code latte-intellij.xml} says take a link or a component behave as {@code {link}} and
 * {@code {control}} do, though the plugin knows nothing else about them.
 */
public class ConfiguredLinkTagTest extends NetteProjectTestCase {

    private static final String PRODUCT_DEFAULT = "app/UI/Product/default.latte";

    private static final String DEFINITIONS = """
        <latte version="2">
            <tags>
                <tag name="go" type="UNPAIRED">
                    <arguments>
                        <argument name="destination" types="LINK,PHP_EXPRESSION" required="true"/>
                        <argument name="arguments" types="PHP_EXPRESSION" repeatable="true"/>
                    </arguments>
                </tag>
                <tag name="to" type="ATTR_ONLY">
                    <arguments>
                        <argument name="destination" types="LINK,PHP_EXPRESSION" required="true"/>
                    </arguments>
                </tag>
                <tag name="widget" type="UNPAIRED">
                    <arguments>
                        <argument name="name" types="COMPONENT,PHP_EXPRESSION" required="true"/>
                    </arguments>
                </tag>
            </tags>
        </latte>
        """;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addFileToProject("latte-intellij.xml", DEFINITIONS);
        LatteXmlDiscovery.getInstance(getProject()).refreshNow();
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            deleteDefinitions();
            LatteXmlDiscovery.getInstance(getProject()).refreshNow();
        } catch (Throwable e) {
            addSuppressedException(e);
        } finally {
            super.tearDown();
        }
    }

    private void deleteDefinitions() throws Exception {
        VirtualFile file = myFixture.getTempDirFixture().getFile("latte-intellij.xml");
        if (file != null) {
            WriteAction.run(() -> file.delete(this));
        }
    }

    public void testAnActionResolvesAsInALink() {
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "{go ed<caret>it}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::renderShow", resolve(PRODUCT_DEFAULT, "{go sh<caret>ow, id: 1}"));
    }

    public void testAPresenterAndASignalResolveAsInALink() {
        assertEquals("\\App\\UI\\Home\\HomePresenter", resolve(PRODUCT_DEFAULT, "{go Ho<caret>me:}"));
        assertEquals("\\App\\UI\\Home\\HomePresenter::renderDefault", resolve(PRODUCT_DEFAULT, "{go :Home:def<caret>ault}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::handleDelete", resolve(PRODUCT_DEFAULT, "{go del<caret>ete!}"));
    }

    public void testAnAttributeResolvesAsNHref() {
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "<a n:to=\"ed<caret>it\">x</a>"));
    }

    public void testCompletionOffersWhatALinkOffers() {
        List<String> link = complete(PRODUCT_DEFAULT, "{link <caret>}");
        assertFalse(link.isEmpty());
        assertEquals(link, complete(PRODUCT_DEFAULT, "{go <caret>}"));
        assertEquals(complete(PRODUCT_DEFAULT, "<a n:href=\"<caret>\">x</a>"), complete(PRODUCT_DEFAULT, "<a n:to=\"<caret>\">x</a>"));
    }

    public void testAComponentResolvesAsInAControlTag() {
        assertEquals("\\App\\UI\\BasePresenter::createComponentMenu", resolve(PRODUCT_DEFAULT, "{widget me<caret>nu}"));
        assertEquals(complete(PRODUCT_DEFAULT, "{control <caret>}"), complete(PRODUCT_DEFAULT, "{widget <caret>}"));
    }

    public void testAnExpressionIsWhatItIsInALink() {
        assertEquals(resolve(PRODUCT_DEFAULT, "{link $dest<caret>ination}"), resolve(PRODUCT_DEFAULT, "{go $dest<caret>ination}"));
    }

    public void testAnArgumentAfterTheDestinationIsNoLink() {
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{go edit, id: ed<caret>it}"));
    }

    public void testTheArgumentIsColoredAsInALink() {
        PsiFile file = template(PRODUCT_DEFAULT, "{go edit} {widget menu} <a n:to=\"show\">x</a> {link default}");
        myFixture.configureFromExistingVirtualFile(file.getVirtualFile());

        // The lexer colors {link} itself.
        assertEquals(List.of("edit", "show"), colored(LatteSyntaxHighlighter.MACRO_LINK));
        assertEquals(List.of("menu"), colored(LatteSyntaxHighlighter.MACRO_CONTROL));
    }

    private List<String> colored(TextAttributesKey key) {
        String text = myFixture.getEditor().getDocument().getText();
        return myFixture.doHighlighting().stream()
            .filter(info -> key.equals(info.forcedTextAttributesKey))
            .map(info -> text.substring(info.getStartOffset(), info.getEndOffset()))
            .sorted()
            .toList();
    }

    public void testTheTagIsNoLinkOnceItsDefinitionIsGone() throws Exception {
        deleteDefinitions();
        LatteXmlDiscovery.getInstance(getProject()).refreshNow();

        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{go ed<caret>it}"));
    }
}
