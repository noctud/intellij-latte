package dev.noctud.latte.reference;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VirtualFile;
import com.jetbrains.php.PhpIndex;
import com.jetbrains.php.lang.psi.elements.PhpClass;
import dev.noctud.latte.config.LatteXmlDiscovery;

import java.util.List;

/**
 * An application whose presenters override {@code formatActionMethod()} and
 * {@code formatSignalMethod()} to find actions and signals by attribute, and keep their templates
 * elsewhere, says so in a {@code latte-intellij.xml}; links, components and find usages follow.
 */
public class PresenterRulesTest extends NetteProjectTestCase {

    private static final String RULES = """
        <latte version="2">
            <presenter base="\\App\\UI\\AttributePresenter">
                <actions attribute="\\App\\Attribute\\Page"/>
                <signals attribute="\\App\\Attribute\\Handler"/>
                <templates path="templates/{action}.latte"/>
            </presenter>
            <component base="\\App\\UI\\Widget">
                <signals attribute="\\App\\Attribute\\Handler"/>
                <templates path="{class}.latte"/>
            </component>
        </latte>
        """;

    private static final String ATTRIBUTES_PHP = """
        <?php
        namespace App\\Attribute;

        #[\\Attribute(\\Attribute::TARGET_METHOD)]
        final class Page {}

        #[\\Attribute(\\Attribute::TARGET_METHOD)]
        final class Handler {}
        """;

    private static final String ATTRIBUTE_PRESENTER_PHP = """
        <?php
        namespace App\\UI;

        use Nette\\Application\\UI\\Presenter;

        abstract class AttributePresenter extends Presenter
        {
            public static function formatActionMethod(string $action): string {}

            public static function formatSignalMethod(string $signal): string {}

            public function formatTemplateFiles(): array {}
        }
        """;

    private static final String WIDGET_PHP = """
        <?php
        namespace App\\UI;

        use Nette\\Application\\UI\\Control;

        abstract class Widget extends Control
        {
            public static function formatSignalMethod(string $signal): string {}
        }
        """;

    private static final String ARTICLE_PRESENTER_PHP = """
        <?php
        namespace App\\UI\\Article;

        use App\\Attribute\\Handler;
        use App\\Attribute\\Page;
        use App\\UI\\Rating\\RatingWidget;
        use App\\UI\\AttributePresenter;
        use App\\UI\\Comments;

        final class ArticlePresenter extends AttributePresenter
        {
            use Comments;

            #[Page]
            public function detail(int $id): void {}

            #[Page]
            public function archive(): void {}

            public function helper(): void {}

            public function renderOld(): void {}

            #[Handler]
            public function publish(): void {}

            public function handleLegacy(): void {}

            protected function createComponentRating(): RatingWidget {}
        }
        """;

    private static final String COMMENTS_TRAIT_PHP = """
        <?php
        namespace App\\UI;

        trait Comments
        {
            protected function createComponentComments(): \\Nette\\Application\\UI\\Control {}
        }
        """;

    private static final String RATING_WIDGET_PHP = """
        <?php
        namespace App\\UI\\Rating;

        use App\\Attribute\\Handler;
        use App\\UI\\Widget;

        final class RatingWidget extends Widget
        {
            #[Handler]
            public function rate(int $stars): void {}

            public function handleReset(): void {}
        }
        """;

    private static final String STOCK_WIDGET_PHP = """
        <?php
        namespace App\\UI\\Product;

        use App\\Attribute\\Handler;
        use App\\UI\\Widget;

        final class StockWidget extends Widget
        {
            #[Handler]
            public function notify(): void {}
        }
        """;

    private static final String ARTICLE_DETAIL = "app/UI/Article/templates/detail.latte";
    private static final String RATING_DEFAULT = "app/UI/Rating/RatingWidget.latte";
    private static final String STOCK_DEFAULT = "app/UI/Product/StockWidget.latte";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addFileToProject("app/Attribute/Attributes.php", ATTRIBUTES_PHP);
        myFixture.addFileToProject("app/UI/AttributePresenter.php", ATTRIBUTE_PRESENTER_PHP);
        myFixture.addFileToProject("app/UI/Widget.php", WIDGET_PHP);
        myFixture.addFileToProject("app/UI/Comments.php", COMMENTS_TRAIT_PHP);
        myFixture.addFileToProject("app/UI/Article/ArticlePresenter.php", ARTICLE_PRESENTER_PHP);
        myFixture.addFileToProject("app/UI/Rating/RatingWidget.php", RATING_WIDGET_PHP);
        myFixture.addFileToProject("app/UI/Product/StockWidget.php", STOCK_WIDGET_PHP);
        myFixture.addFileToProject("latte-intellij.xml", RULES);
        LatteXmlDiscovery.getInstance(getProject()).refreshNow();
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            VirtualFile rules = myFixture.getTempDirFixture().getFile("latte-intellij.xml");
            if (rules != null) {
                WriteAction.run(() -> rules.delete(this));
            }
            LatteXmlDiscovery.getInstance(getProject()).refreshNow();
        } catch (Throwable e) {
            addSuppressedException(e);
        } finally {
            super.tearDown();
        }
    }

    public void testAnActionIsAMethodWithTheAttribute() {
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::detail", resolve(ARTICLE_DETAIL, "{link det<caret>ail}"));
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::archive", resolve("app/UI/Product/default.latte", "{link Article:arch<caret>ive}"));
    }

    public void testAMethodWithoutTheAttributeIsNoAction() {
        assertEquals("null", resolve(ARTICLE_DETAIL, "{link hel<caret>per}"));
        assertEquals("the attribute replaces the prefixes", "null", resolve(ARTICLE_DETAIL, "{link o<caret>ld}"));
    }

    public void testASignalIsAMethodWithTheAttribute() {
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::publish", resolve(ARTICLE_DETAIL, "{link pub<caret>lish!}"));
        assertEquals("null", resolve(ARTICLE_DETAIL, "{link leg<caret>acy!}"));
    }

    public void testAnAttributeAndAPrefixBothCount() throws Exception {
        VirtualFile rules = myFixture.getTempDirFixture().getFile("latte-intellij.xml");
        String both = RULES.replace("<actions attribute=\"\\App\\Attribute\\Page\"/>", "<actions attribute=\"\\App\\Attribute\\Page\" prefix=\"render\"/>");
        assertFalse("the fixture changed", both.equals(RULES));
        WriteAction.run(() -> rules.setBinaryContent(both.getBytes()));
        LatteXmlDiscovery.getInstance(getProject()).refreshNow();

        assertEquals("\\App\\UI\\Article\\ArticlePresenter::detail", resolve(ARTICLE_DETAIL, "{link det<caret>ail}"));
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::renderOld", resolve(ARTICLE_DETAIL, "{link o<caret>ld}"));
        assertEquals("null", resolve(ARTICLE_DETAIL, "{link renderO<caret>ld}"));
    }

    public void testWhatTheRulesDoNotSayComesFromNette() {
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::createComponentRating", resolve(ARTICLE_DETAIL, "{control rat<caret>ing}"));
        assertEquals("a component from a trait", "\\App\\UI\\Comments::createComponentComments", resolve(ARTICLE_DETAIL, "{control comm<caret>ents}"));
    }

    public void testOtherPresentersKeepNettesRules() {
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve("app/UI/Product/default.latte", "{link ed<caret>it}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(ARTICLE_DETAIL, "{link Product:ed<caret>it}"));
    }

    public void testTheTemplateBelongsToThePresenterItsLocationSays() {
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::detail", resolve(ARTICLE_DETAIL, "{link th<caret>is}"));
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::archive", resolve("app/UI/Article/templates/archive.latte", "{link th<caret>is}"));
    }

    public void testCompletionOffersTheActionsAndSignalsTheRulesFind() {
        List<String> variants = complete(ARTICLE_DETAIL, "{link <caret>}");
        assertContainsElements(variants, "detail", "archive", "publish!", "this");
        assertDoesntContain(variants, "helper", "old", "legacy!", "rate!");
    }

    public void testTheTemplateOfAComponentBelongsToTheComponent() {
        assertEquals("\\App\\UI\\Rating\\RatingWidget::rate", resolve(RATING_DEFAULT, "{link ra<caret>te!}"));
        assertEquals("null", resolve(RATING_DEFAULT, "{link res<caret>et!}"));

        List<String> variants = complete(RATING_DEFAULT, "{link <caret>}");
        assertContainsElements(variants, "rate!");
        assertDoesntContain(variants, "reset!", "publish!");
    }

    public void testAComponentNextToAPresenterOffersItsOwnSignals() {
        assertEquals("\\App\\UI\\Product\\StockWidget::notify", resolve(STOCK_DEFAULT, "{link noti<caret>fy!}"));

        List<String> variants = complete(STOCK_DEFAULT, "{link <caret>}");
        assertContainsElements(variants, "notify!", "edit");
        // The presenter of the directory is not the template's.
        assertDoesntContain(variants, "this", "delete!", "logout!");
    }

    public void testASignalOfAComponentByItsPath() {
        assertEquals("\\App\\UI\\Rating\\RatingWidget::rate", resolve(ARTICLE_DETAIL, "{link rating-ra<caret>te!}"));
    }

    public void testFindUsagesFollowsTheRules() {
        template(ARTICLE_DETAIL, "{link detail} {link publish!} {control comments}");

        assertEquals(List.of(ARTICLE_DETAIL + ": detail"), usagesOf(method("\\App\\UI\\Article\\ArticlePresenter", "detail")));
        assertEquals(List.of(ARTICLE_DETAIL + ": publish!"), usagesOf(method("\\App\\UI\\Article\\ArticlePresenter", "publish")));
        PhpClass trait = PhpIndex.getInstance(getProject()).getTraitsByFQN("\\App\\UI\\Comments").iterator().next();
        assertEquals(List.of(ARTICLE_DETAIL + ": comments"), usagesOf(trait.findOwnMethodByName("createComponentComments")));
    }

    public void testWithoutTheRulesNetteNamingIsBack() throws Exception {
        VirtualFile rules = myFixture.getTempDirFixture().getFile("latte-intellij.xml");
        WriteAction.run(() -> rules.delete(this));
        LatteXmlDiscovery.getInstance(getProject()).refreshNow();

        assertEquals("null", resolve("app/UI/Article/default.latte", "{link det<caret>ail}"));
        assertEquals("\\App\\UI\\Article\\ArticlePresenter::renderOld", resolve("app/UI/Article/default.latte", "{link o<caret>ld}"));
    }
}
