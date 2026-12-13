package dev.noctud.latte.presenter;

import org.junit.Test;

import static org.junit.Assert.*;

public class TemplatePatternTest {

    @Test
    public void anActionInADirectoryOfTheClass() {
        TemplatePattern.Match match = TemplatePattern.INSTANCE.match("view/{action}.latte", "/app/UI/Article/view/detail.latte");
        assertEquals(new TemplatePattern.Match("/app/UI/Article", null, "detail"), match);
    }

    @Test
    public void aPresenterAndAnAction() {
        assertEquals(
            new TemplatePattern.Match("/app/Presenters", "Product", "edit"),
            TemplatePattern.INSTANCE.match("templates/{presenter}/{action}.latte", "/app/Presenters/templates/Product/edit.latte")
        );
        assertEquals(
            new TemplatePattern.Match("/app/Presenters", "Product", "edit"),
            TemplatePattern.INSTANCE.match("templates/{presenter}.{action}.latte", "/app/Presenters/templates/Product.edit.latte")
        );
    }

    @Test
    public void theClassName() {
        assertEquals(
            new TemplatePattern.Match("/app/UI/Rating", null, null, "RatingWidget"),
            TemplatePattern.INSTANCE.match("{class}.latte", "/app/UI/Rating/RatingWidget.latte")
        );
    }

    @Test
    public void aFixedName() {
        assertEquals(new TemplatePattern.Match("/app/Rating", null, null), TemplatePattern.INSTANCE.match("view/default.latte", "/app/Rating/view/default.latte"));
        assertNull(TemplatePattern.INSTANCE.match("view/default.latte", "/app/Rating/view/other.latte"));
    }

    @Test
    public void besideTheClass() {
        assertEquals(new TemplatePattern.Match("/app/UI/Home", null, "default"), TemplatePattern.INSTANCE.match("{action}.latte", "/app/UI/Home/default.latte"));
    }

    @Test
    public void whatDoesNotFit() {
        assertNull(TemplatePattern.INSTANCE.match("view/{action}.latte", "/app/UI/Article/detail.latte"));
        assertNull(TemplatePattern.INSTANCE.match("view/{action}.latte", "/app/UI/Article/view/nested/detail.latte"));
        assertNull("the special characters of the pattern are literal", TemplatePattern.INSTANCE.match("view.x/{action}.latte", "/app/viewAx/detail.latte"));
    }

    @Test
    public void aPatternLeavingTheDirectoryIsNotSupported() {
        assertNull(TemplatePattern.INSTANCE.match("../templates/{action}.latte", "/app/templates/edit.latte"));
        assertNull(TemplatePattern.INSTANCE.match("", "/app/edit.latte"));
    }
}
