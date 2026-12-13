package dev.noctud.latte.config;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import dev.noctud.latte.settings.LatteArgumentSettings;
import dev.noctud.latte.settings.LatteFunctionSettings;
import dev.noctud.latte.settings.LatteSettings;
import dev.noctud.latte.settings.LatteTagSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Where each definition comes from when several places define it, and when Nette's are on. */
public class LatteConfigurationTest extends BasePlatformTestCase {

    @Override
    protected void tearDown() throws Exception {
        try {
            files().update(List.of(), null);
            LatteSettings settings = LatteSettings.getInstance(getProject());
            settings.tagSettings = new ArrayList<>();
            settings.functionSettings = new ArrayList<>();
            settings.enableNette = true;
            settings.enableNetteForms = true;
            settings.enableXmlLoading = true;
            settings.modified();
        } finally {
            super.tearDown();
        }
    }

    public void testWithoutFilesTheBuiltInsAreWhatTheyWere() {
        LatteConfiguration configuration = configuration();

        assertNotNull(configuration.getTag("foreach"));
        assertNotNull(configuration.getTag("link"));
        assertNotNull(configuration.getTag("input"));
        assertNotNull(configuration.getVariable("presenter"));
        assertNotNull(configuration.getVariable("$presenter"));
        assertNotNull(configuration.getFunction("isLinkCurrent"));
        assertNotNull(configuration.getFilter("upper"));
        assertEquals(LatteConfiguration.Vendor.NETTE_APPLICATION, configuration.getVendorForTag("link").vendor);
        assertEquals(LatteConfiguration.Vendor.LATTE, configuration.getVendorForTag("foreach").vendor);
    }

    /** So a project with only Latte and Nette parses exactly as before, with no pass over the tokens. */
    public void testWithoutFilesNoTagIsLeftToTheParser() {
        assertEquals(Set.of(), configuration().getLinkTags());
        assertEquals(Set.of(), configuration().getComponentTags());
    }

    public void testNetteStaysOnWhileTheInstalledPackagesAreNotKnown() {
        files().update(List.of(), null);

        assertNotNull(configuration().getTag("link"));
        assertNotNull(configuration().getTag("input"));
    }

    public void testNetteGoesOffWhenTheInstalledPackagesAreKnownAndItIsNotAmongThem() {
        files().update(List.of(), Set.of("latte/latte"));

        assertNull(configuration().getTag("link"));
        assertNull(configuration().getTag("plink"));
        assertNull(configuration().getVariable("presenter"));
        assertNull(configuration().getFunction("isLinkCurrent"));
        assertNull(configuration().getTag("input"));
        assertNull(configuration().getTag("cache"));
        assertNull(configuration().getTag("asset"));
        assertNotNull("Latte itself is always on", configuration().getTag("foreach"));
        assertNotNull("$iterator is Latte's own", configuration().getVariable("iterator"));
    }

    public void testCacheAndAssetFollowTheirOwnPackages() {
        files().update(List.of(), Set.of("latte/latte", "nette/caching"));
        assertNotNull(configuration().getTag("cache"));
        assertNull(configuration().getTag("asset"));
        assertNull(configuration().getTag("link"));

        files().update(List.of(), Set.of("latte/latte", "nette/assets"));
        assertNull(configuration().getTag("cache"));
        assertNotNull(configuration().getTag("asset"));
    }

    public void testEachNettePackageSwitchesItsOwnDefinitions() {
        files().update(List.of(), Set.of("latte/latte", "nette/application"));
        assertNotNull(configuration().getTag("link"));
        assertNull(configuration().getTag("input"));

        files().update(List.of(), Set.of("latte/latte", "nette/forms"));
        assertNull(configuration().getTag("link"));
        assertNotNull(configuration().getTag("input"));
    }

    public void testTheSettingsStillTurnNetteOff() {
        LatteSettings settings = LatteSettings.getInstance(getProject());
        settings.enableNette = false;
        settings.modified();

        assertNull(configuration().getTag("link"));
        assertNotNull(configuration().getTag("input"));
    }

    public void testFilesAddDefinitions() {
        files().update(List.of(file("/vendor/acme/widgets/latte-intellij.xml", true, """
            <latte version="1" vendor="myVendor/myPackage">
                <tags><tag name="widget" type="PAIR"/></tags>
                <functions><function name="widgetUrl" returnType="string"/></functions>
            </latte>
            """, "acme/widgets")), null);

        LatteTagSettings widget = configuration().getTag("widget");
        assertNotNull(widget);
        assertEquals(LatteTagSettings.Type.PAIR, widget.getType());
        assertNotNull(configuration().getFunction("widgetUrl"));
        assertEquals("acme/widgets", configuration().getVendorForTag("widget").vendorName);
        assertNotNull("the built-ins are still there", configuration().getTag("foreach"));
    }

    public void testTheProjectBeatsPackagesWhichBeatTheBuiltIns() {
        files().update(List.of(
            file("/vendor/acme/a/latte-intellij.xml", true, """
                <latte version="2">
                    <tags><tag name="shared" type="PAIR"/><tag name="link" type="PAIR"/></tags>
                </latte>
                """, "acme/a"),
            file("/app/latte-intellij.xml", false, tag("shared", "UNPAIRED"), "project")
        ), null);

        assertEquals(LatteTagSettings.Type.UNPAIRED, configuration().getTag("shared").getType());
        assertEquals("a package may redefine a built-in", LatteTagSettings.Type.PAIR, configuration().getTag("link").getType());
    }

    public void testTheSettingsBeatEveryFile() {
        files().update(List.of(file("/app/latte-intellij.xml", false, tag("shared", "PAIR"), "project")), null);
        LatteSettings settings = LatteSettings.getInstance(getProject());
        settings.tagSettings = new ArrayList<>(List.of(new LatteTagSettings("shared", LatteTagSettings.Type.ATTR_ONLY)));
        settings.modified();

        assertEquals(LatteTagSettings.Type.ATTR_ONLY, configuration().getTag("shared").getType());
        assertEquals("where a name comes from ignores the settings", "project", configuration().getVendorForTag("shared").vendorName);
    }

    public void testACopyOfTheOldBuiltInsAddsNamesButReplacesNone() {
        files().update(List.of(file("/app/latte-intellij.xml", false, """
            <latte version="1" vendor="latte">
                <tags>
                    <tag name="foreach" type="UNPAIRED"/>
                    <tag name="oldOnly" type="PAIR"/>
                </tags>
            </latte>
            """, "project")), null);

        assertEquals(LatteTagSettings.Type.PAIR, configuration().getTag("foreach").getType());
        assertNotNull(configuration().getTag("oldOnly"));
    }

    public void testFilesAreIgnoredWhenXmlLoadingIsOff() {
        files().update(List.of(file("/app/latte-intellij.xml", false, tag("widget", "PAIR"), "project")), null);
        LatteSettings settings = LatteSettings.getInstance(getProject());
        settings.enableXmlLoading = false;
        settings.modified();

        assertNull(configuration().getTag("widget"));
    }

    public void testAChangeOfTheFilesIsSeenAtOnce() {
        assertNull(configuration().getTag("widget"));

        files().update(List.of(file("/app/latte-intellij.xml", false, tag("widget", "PAIR"), "project")), null);
        assertNotNull(configuration().getTag("widget"));

        files().update(List.of(), null);
        assertNull(configuration().getTag("widget"));
    }

    public void testATagAddedByAnIntentionIsSeenAtOnce() {
        assertNull(configuration().getTag("added"));

        LatteSettings.getInstance(getProject()).tagSettings.add(new LatteTagSettings("added", LatteTagSettings.Type.PAIR));

        assertNotNull("adding to the list is seen even without modified()", configuration().getTag("added"));
    }

    public void testTheSameMergeIsServedUntilSomethingChanges() {
        Map<String, LatteTagSettings> tags = configuration().getTags();
        assertSame(tags, configuration().getTags());

        LatteSettings.getInstance(getProject()).modified();
        assertNotSame(tags, configuration().getTags());
    }

    private static final String PACKAGE_LINK_TAG = """
        <latte version="2">
            <tags>
                <tag name="go" type="UNPAIRED">
                    <arguments><argument name="destination" types="LINK,PHP_EXPRESSION" required="true"/></arguments>
                </tag>
            </tags>
            <functions>
                <function name="goTo" returnType="string">
                    <arguments><argument name="destination" types="LINK"/></arguments>
                </function>
            </functions>
        </latte>
        """;

    /** What latte-xml-export.php writes: names and types, never arguments. */
    private static final String EXPORTED = """
        <latte version="2">
            <tags><tag name="go" type="UNPAIRED"/></tags>
            <functions><function name="goTo" returnType="string" arguments="(string $destination)"/></functions>
        </latte>
        """;

    public void testAnExportedDefinitionKeepsTheArgumentsOfThePackage() {
        files().update(List.of(
            file("/vendor/acme/go/latte-intellij.xml", true, PACKAGE_LINK_TAG, "acme/go"),
            file("/latte-intellij.xml", false, EXPORTED, "project")
        ), null);

        LatteTagSettings go = configuration().getTag("go");
        assertEquals(LatteArgumentSettings.Type.LINK, go.getArgumentSettings().get(0).getArgumentTypes()[0]);
        assertEquals("project", configuration().getVendorForTag("go").vendorName);
        assertTrue(configuration().getLinkTags().contains("go"));

        LatteFunctionSettings goTo = configuration().getFunction("goTo");
        assertEquals(1, goTo.getArgumentSettings().size());
        assertEquals("the project's signature is kept", "(string $destination)", goTo.getFunctionHelp());
    }

    public void testATagFromTheSettingsKeepsTheArgumentsOfAFile() {
        files().update(List.of(file("/vendor/acme/go/latte-intellij.xml", true, PACKAGE_LINK_TAG, "acme/go")), null);
        LatteSettings settings = LatteSettings.getInstance(getProject());
        settings.tagSettings = new ArrayList<>(List.of(new LatteTagSettings("go", LatteTagSettings.Type.UNPAIRED)));
        settings.modified();

        assertTrue(configuration().getLinkTags().contains("go"));
        assertFalse("the settings' own object is left as it is", settings.tagSettings.get(0).getArgumentSettings() != null && !settings.tagSettings.get(0).getArgumentSettings().isEmpty());
    }

    public void testADefinitionWithArgumentsKeepsItsOwn() {
        files().update(List.of(
            file("/vendor/acme/go/latte-intellij.xml", true, PACKAGE_LINK_TAG, "acme/go"),
            file("/latte-intellij.xml", false, """
                <latte version="2">
                    <tags>
                        <tag name="go" type="UNPAIRED"><arguments><argument name="expression" types="PHP_EXPRESSION"/></arguments></tag>
                    </tags>
                </latte>
                """, "project")
        ), null);

        assertFalse(configuration().getLinkTags().contains("go"));
    }

    public void testFunctionArgumentsFromAFileAreKept() {
        files().update(List.of(file("/app/latte-intellij.xml", false, """
            <latte version="2">
                <functions>
                    <function name="go" returnType="string">
                        <arguments><argument name="destination" types="LINK"/></arguments>
                    </function>
                </functions>
            </latte>
            """, "project")), null);

        LatteFunctionSettings function = configuration().getFunction("go");
        assertNotNull(function);
        assertEquals(1, function.getArgumentSettings().size());
    }

    public void testAnUpdateWithTheSameFilesChangesNothing() {
        List<LatteXmlFiles.Found> same = List.of(file("/app/latte-intellij.xml", false, tag("widget", "PAIR"), "project"));
        assertTrue(files().update(same, null));
        long count = files().getModificationCount();

        assertFalse(files().update(List.of(file("/app/latte-intellij.xml", false, tag("widget", "PAIR"), "project")), null));
        assertEquals(count, files().getModificationCount());
    }

    private LatteConfiguration configuration() {
        return LatteConfiguration.getInstance(getProject());
    }

    private LatteXmlFiles files() {
        LatteXmlFiles files = LatteXmlFiles.getInstanceIfAvailable(getProject());
        assertNotNull(files);
        return files;
    }

    private static String tag(String name, String type) {
        return "<latte version=\"2\"><tags><tag name=\"" + name + "\" type=\"" + type + "\"/></tags></latte>";
    }

    private static LatteXmlFiles.Found file(String path, boolean library, String text, String vendorName) {
        assertNotNull("the fixture must be readable", LatteXmlReader.INSTANCE.read(text, LatteConfiguration.Vendor.OTHER, vendorName));
        return new LatteXmlFiles.Found(path, library, vendorName, text);
    }
}
