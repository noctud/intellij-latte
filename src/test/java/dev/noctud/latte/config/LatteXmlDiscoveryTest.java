package dev.noctud.latte.config;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import dev.noctud.latte.psi.LattePairMacro;
import dev.noctud.latte.settings.LatteSettings;
import dev.noctud.latte.settings.LatteTagSettings;
import kotlin.jvm.functions.Function0;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Finding the files in a project, keeping them between sessions, and parsing templates again. */
public class LatteXmlDiscoveryTest extends BasePlatformTestCase {

    private static final String WIDGET_TAG = """
        <latte version="1" vendor="myVendor/myPackage">
            <tags><tag name="widget" type="PAIR"/></tags>
        </latte>
        """;

    @Override
    protected void tearDown() throws Exception {
        try {
            files().update(List.of(), null);
            // The project outlives the test: what the templates were parsed with must follow.
            discovery().settingsChanged();
        } finally {
            super.tearDown();
        }
    }

    public void testFindsTheFilesOfThePackagesAndOfTheProject() {
        myFixture.addFileToProject("vendor/acme/widgets/latte-intellij.xml", WIDGET_TAG);
        myFixture.addFileToProject("app/Bridge/latte-intellij.xml", "<latte version=\"2\"><filters><filter name=\"shout\"/></filters></latte>");

        discovery().refreshNow();

        List<LatteXmlFile> found = files().files();
        assertEquals(2, found.size());
        assertFalse("the project comes first", found.get(0).getLibrary());
        assertTrue(found.get(1).getLibrary());

        assertNotNull(configuration().getTag("widget"));
        assertEquals("acme/widgets", configuration().getVendorForTag("widget").vendorName);
        assertNotNull(configuration().getFilter("shout"));
        assertEquals("app/Bridge", configuration().getVendorForFilter("shout").vendorName);
    }

    public void testSeesAFileChangeAndAFileGoing() throws IOException {
        PsiFile xml = myFixture.addFileToProject("vendor/acme/widgets/latte-intellij.xml", WIDGET_TAG);
        discovery().refreshNow();
        assertEquals(LatteTagSettings.Type.PAIR, configuration().getTag("widget").getType());

        VirtualFile file = xml.getVirtualFile();
        WriteAction.run(() -> file.setBinaryContent(WIDGET_TAG.replace("PAIR", "UNPAIRED").getBytes()));
        discovery().refreshNow();
        assertEquals(LatteTagSettings.Type.UNPAIRED, configuration().getTag("widget").getType());

        WriteAction.run(() -> file.delete(this));
        discovery().refreshNow();
        assertNull(configuration().getTag("widget"));
    }

    public void testATemplateIsParsedAgainWhenATagItUsesChanges() throws IOException {
        PsiFile template = myFixture.addFileToProject("app/default.latte", "{widget}inside{/widget}");
        assertNotNull("an unknown tag with a closing tag is a pair", PsiTreeUtil.findChildOfType(psi(template), LattePairMacro.class));

        PsiFile xml = myFixture.addFileToProject("vendor/acme/widgets/latte-intellij.xml", WIDGET_TAG.replace("PAIR", "UNPAIRED"));
        discovery().refreshNow();
        assertNull("an unpaired tag is never a pair", PsiTreeUtil.findChildOfType(psi(template), LattePairMacro.class));

        VirtualFile file = xml.getVirtualFile();
        WriteAction.run(() -> file.setBinaryContent(WIDGET_TAG.getBytes()));
        discovery().refreshNow();
        assertNotNull("the tag is a pair again", PsiTreeUtil.findChildOfType(psi(template), LattePairMacro.class));
    }

    public void testOnlyAChangeThatTheParserReadsParsesTheTemplatesAgain() throws IOException {
        myFixture.addFileToProject("app/default.latte", "{widget}inside{/widget}");
        int reparses = discovery().reparseCount();
        String fingerprint = configuration().getParseFingerprint();

        PsiFile xml = myFixture.addFileToProject("vendor/acme/money/latte-intellij.xml", "<latte version=\"2\"><filters><filter name=\"money\"/></filters><variables><variable name=\"rate\" type=\"float\"/></variables></latte>");
        discovery().refreshNow();
        assertNotNull(configuration().getFilter("money"));
        assertEquals(fingerprint, configuration().getParseFingerprint());
        assertEquals("a filter and a variable change no parse", reparses, discovery().reparseCount());

        VirtualFile file = xml.getVirtualFile();
        WriteAction.run(() -> file.setBinaryContent(WIDGET_TAG.getBytes()));
        discovery().refreshNow();
        assertFalse(fingerprint.equals(configuration().getParseFingerprint()));
        assertEquals("a tag does", reparses + 1, discovery().reparseCount());
    }

    public void testAChangeOfTheSettingsParsesTheTemplatesAgain() {
        PsiFile template = myFixture.addFileToProject("app/default.latte", "{widget}inside{/widget}");
        assertNotNull(PsiTreeUtil.findChildOfType(psi(template), LattePairMacro.class));
        discovery();
        LatteSettings settings = LatteSettings.getInstance(getProject());
        List<LatteTagSettings> original = settings.tagSettings;
        try {
            settings.tagSettings = new ArrayList<>(List.of(new LatteTagSettings("widget", LatteTagSettings.Type.UNPAIRED)));
            LatteSettings.changed(getProject());
            assertNull("the custom tag is unpaired", PsiTreeUtil.findChildOfType(psi(template), LattePairMacro.class));
        } finally {
            settings.tagSettings = original;
            LatteSettings.changed(getProject());
        }
        assertNotNull(PsiTreeUtil.findChildOfType(psi(template), LattePairMacro.class));
    }

    public void testLooksAgainOnlyForChangesThatMayMatter() {
        int[] asked = {0};
        Function0<Boolean> directory = () -> {
            asked[0]++;
            return true;
        };

        assertTrue(LatteXmlDiscovery.isRelevant("/p/vendor/acme/widgets/latte-intellij.xml", directory));
        assertTrue(LatteXmlDiscovery.isRelevant("/p/app/latte-intellij.xml", directory));
        assertTrue(LatteXmlDiscovery.isRelevant("/p/vendor/composer/installed.json", directory));
        assertEquals("a file is known by its name alone", 0, asked[0]);

        assertTrue(LatteXmlDiscovery.isRelevant("/p/vendor", directory));
        assertTrue(LatteXmlDiscovery.isRelevant("/p/vendor/acme/widgets", directory));
        assertFalse(LatteXmlDiscovery.isRelevant("/p/vendor/acme/widgets/src/Widget.php", () -> false));
        assertEquals(2, asked[0]);

        assertFalse(LatteXmlDiscovery.isRelevant("/p/temp/cache/latte", directory));
        assertFalse(LatteXmlDiscovery.isRelevant("/p/app/UI/Home/default.latte", directory));
        assertEquals("a path outside vendor never reaches the file system", 2, asked[0]);
    }

    public void testReadsTheInstalledPackagesOfComposer2And1() {
        assertEquals(Set.of("latte/latte", "nette/application"), LatteXmlDiscovery.readPackageNames("""
            {"packages": [{"name": "latte/latte", "version": "3.1.0"}, {"name": "nette/application"}], "dev": true}
            """));
        assertEquals(Set.of("latte/latte"), LatteXmlDiscovery.readPackageNames("[{\"name\": \"latte/latte\"}]"));
        assertEquals(Set.of(), LatteXmlDiscovery.readPackageNames("{\"packages\": []}"));
        assertNull(LatteXmlDiscovery.readPackageNames("not json"));
        assertNull(LatteXmlDiscovery.readPackageNames("{\"something\": 1}"));
        assertEquals(Set.of("ok/ok"), LatteXmlDiscovery.readPackageNames("{\"packages\": [1, {\"name\": 2}, {\"name\": \"ok/ok\"}]}"));
    }

    public void testUsesTheInstalledPackagesToSwitchNette() {
        myFixture.addFileToProject("vendor/composer/installed.json", "{\"packages\": [{\"name\": \"latte/latte\"}]}");
        discovery().refreshNow();

        assertEquals(Set.of("latte/latte"), files().installedPackages());
        assertNull(configuration().getTag("link"));
        assertNotNull(configuration().getTag("foreach"));
    }

    public void testCountsNetteAsInstalledWhenItsClassesAreThere() {
        myFixture.addFileToProject("vendor/composer/installed.json", "{\"packages\": [{\"name\": \"latte/latte\"}]}");
        myFixture.addFileToProject("lib/Presenter.php", "<?php namespace Nette\\Application\\UI; abstract class Presenter {}");
        discovery().refreshNow();

        assertTrue(files().installedPackages().contains("nette/application"));
        assertNotNull(configuration().getTag("link"));
    }

    public void testNoticesAFileGoingWithItsDirectory() {
        List<String> known = List.of("/p/app/Bridge/latte-intellij.xml");

        assertTrue("the directory holding it is deleted", LatteXmlDiscovery.isRelevant("/p/app/Bridge", known, () -> true));
        assertTrue(LatteXmlDiscovery.isRelevant("/p/app", known, () -> true));
        assertFalse("not a directory merely starting the same", LatteXmlDiscovery.isRelevant("/p/app/Bri", known, () -> true));
        assertFalse(LatteXmlDiscovery.isRelevant("/p/app/Other", known, () -> true));
    }

    public void testAManifestWithoutLatteSaysNothingAboutTheApplication() {
        myFixture.addFileToProject("tools/vendor/composer/installed.json", "{\"packages\": [{\"name\": \"phpstan/phpstan\"}]}");
        discovery().refreshNow();

        assertNull(files().installedPackages());
        assertNotNull("Nette stays on", configuration().getTag("link"));
    }

    public void testWithoutAnInstalledJsonThePackagesAreNotKnown() {
        discovery().refreshNow();

        assertNull(files().installedPackages());
        assertNotNull(configuration().getTag("link"));
    }

    public void testKeepsWhatItFoundBetweenSessions() {
        files().update(List.of(new LatteXmlFiles.Found("/p/vendor/acme/widgets/latte-intellij.xml", true, "acme/widgets", WIDGET_TAG)), Set.of("latte/latte"));

        LatteXmlFiles.PersistedState state = files().getState();
        LatteXmlFiles restored = new LatteXmlFiles();
        restored.loadState(state);

        assertEquals(files().files(), restored.files());
        assertEquals(Set.of("latte/latte"), restored.installedPackages());

        files().update(List.of(), null);
        LatteXmlFiles unknown = new LatteXmlFiles();
        unknown.loadState(files().getState());
        assertNull("not knowing the packages survives too", unknown.installedPackages());
    }

    public void testAFileThatCannotBeReadIsSkipped() {
        myFixture.addFileToProject("vendor/acme/broken/latte-intellij.xml", "<latte><tags>");
        myFixture.addFileToProject("vendor/acme/widgets/latte-intellij.xml", WIDGET_TAG);

        discovery().refreshNow();

        assertEquals(1, files().files().size());
        assertNotNull(configuration().getTag("widget"));
    }

    private PsiFile psi(PsiFile file) {
        return getPsiManager().findFile(file.getVirtualFile());
    }

    private LatteXmlDiscovery discovery() {
        return LatteXmlDiscovery.getInstance(getProject());
    }

    private LatteXmlFiles files() {
        LatteXmlFiles files = LatteXmlFiles.getInstanceIfAvailable(getProject());
        assertNotNull(files);
        return files;
    }

    private LatteConfiguration configuration() {
        return LatteConfiguration.getInstance(getProject());
    }
}
