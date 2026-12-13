package dev.noctud.latte.reference;

import java.util.List;

/**
 * A destination written as a string resolves and completes as a bare one: the argument of a
 * function whose definition says it takes a link, such as {@code isLinkCurrent()}, and a quoted
 * destination of a link tag.
 */
public class StringLinkTest extends NetteProjectTestCase {

    private static final String PRODUCT_DEFAULT = "app/UI/Product/default.latte";

    public void testTheDestinationOfIsLinkCurrent() {
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "{if isLinkCurrent('ed<caret>it')}x{/if}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent(\"ed<caret>it\")}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('ed<caret>it', [id => 1])}"));
    }

    public void testEveryPartOfTheDestination() {
        assertEquals("\\App\\UI\\Home\\HomePresenter", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('Ho<caret>me:default')}"));
        assertEquals("\\App\\UI\\Home\\HomePresenter::renderDefault", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('Home:def<caret>ault')}"));
        assertEquals("\\App\\UI\\Home\\HomePresenter::renderDefault", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent(':Home:def<caret>ault')}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::handleDelete", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('del<caret>ete!')}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('ed<caret>it#top')}"));
    }

    public void testAQuotedDestinationOfALinkTag() {
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "{link 'ed<caret>it'}"));
        assertEquals("\\App\\UI\\Home\\HomePresenter", resolve(PRODUCT_DEFAULT, "{link 'Ho<caret>me:', id: 1}"));
        assertEquals("\\App\\UI\\Product\\ProductPresenter::actionEdit", resolve(PRODUCT_DEFAULT, "<a n:href=\"'ed<caret>it'\">x</a>"));
    }

    public void testCompletionOffersWhatABareDestinationOffers() {
        assertEquals(complete(PRODUCT_DEFAULT, "{link <caret>}"), complete(PRODUCT_DEFAULT, "{=isLinkCurrent('<caret>')}"));
        assertEquals(complete(PRODUCT_DEFAULT, "{link Home:<caret>}"), complete(PRODUCT_DEFAULT, "{=isLinkCurrent('Home:<caret>')}"));
    }

    public void testOtherStringsAreNoDestinations() {
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('edit', 'ed<caret>it')}"));
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('Product:' . 'ed<caret>it')}"));
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{=isModuleCurrent('ed<caret>it')}"));
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{=strtoupper('ed<caret>it')}"));
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{=$presenter->isLinkCurrent('ed<caret>it')}"));
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{var $x = 'ed<caret>it'}"));
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{link edit, 'ed<caret>it'}"));
    }

    public void testAStringWithAVariableInItIsNoDestination() {
        assertEquals("no reference", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent(\"Product:ed<caret>it{$suffix}\")}"));
    }

    public void testASignalOfAComponent() {
        assertEquals("\\App\\UI\\Menu\\MenuControl::handleToggle", resolve(PRODUCT_DEFAULT, "{=isLinkCurrent('menu-tog<caret>gle!')}"));
    }

    public void testFindUsagesSeesAStringDestination() {
        template(PRODUCT_DEFAULT, "{if isLinkCurrent('edit')}x{/if} {if isLinkCurrent('Home:default')}y{/if}");

        assertEquals(List.of(PRODUCT_DEFAULT + ": 'edit'"), usagesOf(method("\\App\\UI\\Product\\ProductPresenter", "actionEdit")));
        assertEquals(List.of(PRODUCT_DEFAULT + ": 'Home:default'"), usagesOf(phpClass("\\App\\UI\\Home\\HomePresenter")));
    }
}
