package dev.noctud.latte.config;

import dev.noctud.latte.settings.BaseLatteSettings;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * The built-in definitions moved from Java code to bundled XML. The expected files were dumped from
 * the Java code before it was deleted, so every field of every tag, filter, function and variable
 * the plugin shipped is pinned: a difference means the move changed what the plugin knows. Changed
 * since: the COMPONENT type of the first argument of {control} and {form}, which says what the
 * lexer already did for them, and where definitions live: $iterator is Latte's own, {cache} and
 * {asset} have files of their own, for the packages that provide them.
 */
public class BundledConfigurationTest {

    private static final Map<BundledConfiguration.Source, String> GOLDEN = Map.of(
        BundledConfiguration.Source.LATTE, "latte",
        BundledConfiguration.Source.NETTE_APPLICATION, "nette-application",
        BundledConfiguration.Source.NETTE_FORMS, "nette-forms",
        BundledConfiguration.Source.NETTE_CACHING, "nette-caching",
        BundledConfiguration.Source.NETTE_ASSETS, "nette-assets"
    );

    @Test
    public void bundledDefinitionsAreExactlyTheOnesTheJavaCodeHad() throws IOException {
        for (BundledConfiguration.Source source : BundledConfiguration.Source.values()) {
            LatteXmlData data = BundledConfiguration.get(source);
            String actual = ConfigurationDump.dump(data.getTags(), data.getFilters(), data.getFunctions(), data.getVariables());
            assertEquals(source.name(), golden(GOLDEN.get(source)), actual);
        }
    }

    @Test
    public void everyBundledDefinitionIsAttributedToItsSource() {
        for (BundledConfiguration.Source source : BundledConfiguration.Source.values()) {
            LatteXmlData data = BundledConfiguration.get(source);
            List<BaseLatteSettings> all = new ArrayList<>();
            all.addAll(data.getTags());
            all.addAll(data.getFilters());
            all.addAll(data.getFunctions());
            all.addAll(data.getVariables());

            assertFalse(source.name(), all.isEmpty());
            for (BaseLatteSettings settings : all) {
                assertEquals(source.getVendor(), settings.getVendor());
                assertEquals(source.getVendor().getName(), settings.getVendorName());
            }
        }
    }

    @Test
    public void onlyNetteDependsOnAnInstalledPackage() {
        assertNull(BundledConfiguration.Source.LATTE.getComposerPackage());
        assertEquals("nette/application", BundledConfiguration.Source.NETTE_APPLICATION.getComposerPackage());
        assertEquals("nette/forms", BundledConfiguration.Source.NETTE_FORMS.getComposerPackage());
        assertEquals("nette/caching", BundledConfiguration.Source.NETTE_CACHING.getComposerPackage());
        assertEquals("nette/assets", BundledConfiguration.Source.NETTE_ASSETS.getComposerPackage());
    }

    @Test
    public void noNameIsDefinedByTwoBundledFiles() {
        List<String> seen = new ArrayList<>();
        for (BundledConfiguration.Source source : BundledConfiguration.Source.values()) {
            LatteXmlData data = BundledConfiguration.get(source);
            data.getTags().forEach(tag -> assertUnique(seen, "tag " + tag.getMacroName()));
            data.getFilters().forEach(filter -> assertUnique(seen, "filter " + filter.getModifierName()));
            data.getFunctions().forEach(function -> assertUnique(seen, "function " + function.getFunctionName()));
            data.getVariables().forEach(variable -> assertUnique(seen, "variable " + variable.getVarName()));
        }
    }

    private static void assertUnique(List<String> seen, String name) {
        assertFalse(name + " is defined twice", seen.contains(name));
        seen.add(name);
    }

    private static String golden(String name) throws IOException {
        try (InputStream input = BundledConfigurationTest.class.getResourceAsStream("/data/config/builtins/" + name + ".txt")) {
            assertNotNull(name, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
