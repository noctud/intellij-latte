package dev.noctud.latte.parser;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import dev.noctud.latte.BasePsiParsingTestCase;
import dev.noctud.latte.config.LatteConfiguration;
import dev.noctud.latte.psi.LatteControlPart;
import dev.noctud.latte.psi.LatteLinkPart;
import dev.noctud.latte.settings.LatteArgumentSettings;
import dev.noctud.latte.settings.LatteSettings;
import dev.noctud.latte.settings.LatteTagSettings;

import java.util.ArrayList;
import java.util.List;

/** The destination of a tag the definitions say takes a link is parsed as one, and so is a component name. */
public class LatteArgumentTokensTest extends BasePsiParsingTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        LatteConfiguration.getInstance(getProject());
        getProject().registerService(LatteSettings.class);

        LatteSettings settings = LatteSettings.getInstance(getProject());
        settings.tagSettings = new ArrayList<>(List.of(
            tag("go", LatteTagSettings.Type.UNPAIRED, LatteArgumentSettings.Type.LINK, LatteArgumentSettings.Type.PHP_EXPRESSION),
            tag("to", LatteTagSettings.Type.ATTR_ONLY, LatteArgumentSettings.Type.LINK, LatteArgumentSettings.Type.PHP_EXPRESSION),
            tag("goBlock", LatteTagSettings.Type.PAIR, LatteArgumentSettings.Type.LINK),
            tag("widget", LatteTagSettings.Type.UNPAIRED, LatteArgumentSettings.Type.COMPONENT, LatteArgumentSettings.Type.PHP_EXPRESSION),
            tag("plain", LatteTagSettings.Type.UNPAIRED, LatteArgumentSettings.Type.PHP_EXPRESSION)
        ));
        settings.modified();
    }

    @Override
    protected String getTestDataPath() {
        return "";
    }

    public void testTheDestinationOfALinkTag() {
        assertEquals(List.of("Product", ":", "edit"), links("{go Product:edit}"));
        assertEquals(List.of(":", "Admin", ":", "Product", ":", "edit"), links("{go :Admin:Product:edit}"));
        assertEquals(List.of("delete!"), links("{go delete!}"));
        assertEquals(List.of("this"), links("{go this}"));
    }

    public void testStopsAtTheArguments() {
        assertEquals(List.of("edit"), links("{go edit, id => 1}"));
        assertEquals(List.of("edit"), links("{go edit id: 1}"));
        assertEquals(List.of("edit"), links("{go   edit}"));
    }

    public void testAnExpressionIsNoDestination() {
        assertEquals(List.of(), links("{go $destination}"));
        assertEquals(List.of(), links("{go 'Product:edit'}"));
    }

    public void testAnAttribute() {
        assertEquals(List.of("Product", ":", "edit"), links("<a n:to=\"Product:edit\">x</a>"));
        assertEquals(List.of("edit"), links("<a n:to='edit'>x</a>"));
    }

    public void testThePairFormsOfAPairTag() {
        assertEquals(List.of("edit"), links("{goBlock edit}x{/goBlock}"));
        assertEquals(List.of("edit"), links("<div n:goBlock=\"edit\">x</div>"));
        assertEquals(List.of("edit"), links("<div n:inner-goBlock=\"edit\">x</div>"));
        assertEquals(List.of("edit"), links("<div n:tag-goBlock=\"edit\">x</div>"));
    }

    public void testTheClosingTagEndsNothing() {
        assertEquals(List.of("edit"), links("{goBlock edit}{plain Product:edit}{/goBlock} {plain Product:edit}"));
        assertEquals(List.of("a", "b"), links("{goBlock a}{/goBlock}{goBlock b}{/goBlock}"));
    }

    /** The plugin's own tags parse as they always have: {ifCurrent} takes a link, but is no link tag here. */
    public void testTheBundledTagsAreLeftToTheLexer() {
        assertEquals(List.of(), links("{ifCurrent Product:edit}x{/ifCurrent}"));
        assertEquals(List.of(), links("<li n:ifCurrent=\"Product:edit\">x</li>"));
    }

    public void testAComponentTag() {
        assertEquals(List.of("menu"), components("{widget menu}"));
        assertEquals(List.of(), links("{widget menu}"));
    }

    public void testOtherTagsAreLeftAlone() {
        assertEquals(List.of(), links("{plain Product:edit}"));
        assertEquals(List.of(), links("{unknown Product:edit}"));
        assertEquals(List.of(), components("{plain menu}"));
    }

    public void testTheLexersOwnTagsAreUnchanged() {
        assertEquals(List.of("Product", ":", "edit"), links("{link Product:edit}"));
        assertEquals(List.of("edit"), links("<a n:href=\"edit\">x</a>"));
        assertEquals(List.of("menu"), components("{control menu}"));
    }

    public void testSeveralTagsInOneTemplate() {
        assertEquals(List.of("a", "b", "c"), links("{go a} {plain x} <a n:to=\"b\"></a> {var $y = 1} {go c}"));
    }

    private List<String> links(String text) {
        return texts(text, LatteLinkPart.class);
    }

    private List<String> components(String text) {
        return texts(text, LatteControlPart.class);
    }

    private List<String> texts(String text, Class<? extends PsiElement> type) {
        PsiFile file = createPsiFile("test", text);
        return PsiTreeUtil.findChildrenOfType(file, type).stream().map(PsiElement::getText).toList();
    }

    private static LatteTagSettings tag(String name, LatteTagSettings.Type type, LatteArgumentSettings.Type... types) {
        LatteArgumentSettings argument = new LatteArgumentSettings("argument", types, "", true, false);
        return new LatteTagSettings(name, type, false, "", false, "", List.of(argument));
    }
}
