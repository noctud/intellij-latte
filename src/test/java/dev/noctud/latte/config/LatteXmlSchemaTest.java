package dev.noctud.latte.config;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.codeInsight.daemon.impl.analysis.XmlUnresolvedReferenceInspection;
import com.intellij.xml.util.CheckXmlFileWithXercesValidatorInspection;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.jetbrains.php.PhpIndex;
import com.jetbrains.php.lang.psi.elements.PhpClass;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Editing a latte-intellij.xml: the plugin's schema completes and validates it, and class names navigate. */
public class LatteXmlSchemaTest extends BasePlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.enableInspections(new CheckXmlFileWithXercesValidatorInspection(), new XmlUnresolvedReferenceInspection());
    }

    public void testCompletesTheElements() {
        myFixture.configureByText("latte-intellij.xml", "<latte version=\"2\"><<caret></latte>");
        myFixture.completeBasic();
        assertContainsElements(myFixture.getLookupElementStrings(), "tags", "filters", "functions", "variables", "presenter", "component");
    }

    public void testCompletesTheTypeOfATag() {
        myFixture.configureByText("latte-intellij.xml", "<latte version=\"2\"><tags><tag name=\"x\" type=\"<caret>\"/></tags></latte>");
        myFixture.completeBasic();
        assertContainsElements(myFixture.getLookupElementStrings(), "PAIR", "UNPAIRED", "UNPAIRED_ATTR", "ATTR_ONLY", "AUTO_EMPTY");
    }

    public void testTheBundledFilesAreValid() throws IOException {
        for (String resource : List.of("/config/latte.xml", "/config/nette-application.xml", "/config/nette-forms.xml", "/config/nette-caching.xml", "/config/nette-assets.xml")) {
            myFixture.configureByText("latte-intellij.xml", resource(resource));
            assertEquals(resource, List.of(), errors());
        }
    }

    /**
     * Valid but for the DOCTYPE, which names a DTD the old plugin used to copy into the project:
     * the editor reports it missing, as it has since that plugin stopped copying it.
     */
    public void testAVersion1FileWithItsDoctypeIsValid() {
        myFixture.configureByText("latte-intellij.xml", """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE latte PUBLIC "-//LATTE//Latte plugin XML V0.0.1//EN" ".idea/intellij-latte/xmlSources/Latte.dtd">
            <latte version="1" vendor="myVendor/myPackage">
                <tags>
                    <tag name="formRow" type="UNPAIRED_ATTR" arguments="$element, attrs" allowedModifiers="true"/>
                </tags>
                <filters><filter name="thumbnail" arguments=":(?width = 0)" insertColons=":"/></filters>
            </latte>
            """);
        assertEquals(List.of(), errors().stream().filter(error -> !error.startsWith("URI is not registered")).toList());
    }

    public void testAWrongValueIsAnError() {
        myFixture.configureByText("latte-intellij.xml", "<latte version=\"2\"><tags><tag name=\"x\" type=\"SOMETIMES\"/></tags></latte>");
        String text = myFixture.getEditor().getDocument().getText();

        List<String> highlighted = myFixture.doHighlighting(HighlightSeverity.ERROR).stream()
            .map(info -> text.substring(info.getStartOffset(), info.getEndOffset()))
            .toList();
        assertTrue(highlighted.toString(), highlighted.stream().anyMatch(range -> range.contains("SOMETIMES")));
    }

    public void testOtherXmlFilesAreLeftAlone() {
        myFixture.configureByText("other.xml", "<latte version=\"2\"><<caret></latte>");
        myFixture.completeBasic();
        List<String> lookups = myFixture.getLookupElementStrings();
        assertTrue(String.valueOf(lookups), lookups == null || !lookups.contains("presenter"));
    }

    public void testAClassNameNavigatesToTheClass() {
        myFixture.addFileToProject("app/Page.php", "<?php namespace App\\Attribute; final class Page {}");
        myFixture.configureByText("latte-intellij.xml", "<latte version=\"2\"><presenter base=\"\\App\\UI\\Base\"><actions attribute=\"App\\Attribute\\Pa<caret>ge\"/></presenter></latte>");

        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        PsiElement target = reference.resolve();
        assertTrue(String.valueOf(target), target instanceof PhpClass);
        assertEquals("\\App\\Attribute\\Page", ((PhpClass) target).getFQN());
    }

    public void testMovingTheClassToAnotherNamespaceFollows() {
        myFixture.addFileToProject("app/Page.php", "<?php namespace App\\Attribute; final class Page {}");
        myFixture.addFileToProject("app/Screen.php", "<?php namespace App\\Ui\\Marker; final class Screen {}");
        myFixture.configureByText("latte-intellij.xml", "<latte version=\"2\"><presenter base=\"\\App\\UI\\Base\"><actions attribute=\"App\\Attribute\\Pa<caret>ge\"/></presenter></latte>");

        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        PhpClass screen = PhpIndex.getInstance(getProject()).getClassesByFQN("\\App\\Ui\\Marker\\Screen").iterator().next();
        WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            reference.bindToElement(screen);
        });

        assertTrue(myFixture.getEditor().getDocument().getText(), myFixture.getEditor().getDocument().getText().contains("attribute=\"App\\Ui\\Marker\\Screen\""));
    }

    public void testRenamingTheClassRenamesItInTheFile() {
        myFixture.addFileToProject("app/Page.php", "<?php namespace App\\Attribute; final class Page {}");
        myFixture.configureByText("latte-intellij.xml", "<latte version=\"2\"><presenter base=\"\\App\\UI\\Base\"><actions attribute=\"\\App\\Attribute\\Page\"/></presenter></latte>");

        PhpClass page = PhpIndex.getInstance(getProject()).getClassesByFQN("\\App\\Attribute\\Page").iterator().next();
        myFixture.renameElement(page, "Screen");

        assertTrue(myFixture.getEditor().getDocument().getText(), myFixture.getEditor().getDocument().getText().contains("attribute=\"\\App\\Attribute\\Screen\""));
    }

    private List<String> errors() {
        return myFixture.doHighlighting(HighlightSeverity.ERROR).stream().map(HighlightInfo::getDescription).toList();
    }

    private static String resource(String path) throws IOException {
        try (InputStream input = LatteXmlSchemaTest.class.getResourceAsStream(path)) {
            assertNotNull(path, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
