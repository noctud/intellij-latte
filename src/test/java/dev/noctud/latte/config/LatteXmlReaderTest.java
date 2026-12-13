package dev.noctud.latte.config;

import dev.noctud.latte.presenter.ClassRules;
import dev.noctud.latte.presenter.PresenterConventions;
import dev.noctud.latte.presenter.RoleRule;
import dev.noctud.latte.settings.LatteArgumentSettings;
import dev.noctud.latte.settings.LatteFilterSettings;
import dev.noctud.latte.settings.LatteFunctionSettings;
import dev.noctud.latte.settings.LatteTagSettings;
import dev.noctud.latte.settings.LatteVariableSettings;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class LatteXmlReaderTest {

    /** The example of the old plugin's documentation, which packages copied, DOCTYPE and all. */
    private static final String VERSION_1 = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE latte PUBLIC "-//LATTE//Latte plugin XML V0.0.1//EN" ".idea/intellij-latte/xmlSources/Latte.dtd">
        <latte version="1" vendor="myVendor/myPackage">
            <tags>
                <tag name="myIf" type="PAIR" arguments="condition" deprecatedMessage="MyIf is deprecated, use {if ...} instead." />
                <tag name="myFor" type="PAIR" arguments="initialization; condition; afterthought" allowedFilters="true" multiLine="true" />
                <tag name="myBlock" type="PAIR" allowedFilters="true" multiLine="true">
                    <arguments>
                        <argument name="name" types="PHP_IDENTIFIER,VARIABLE,PHP_EXPRESSION" validType="string" required="true" />
                    </arguments>
                </tag>
            </tags>
            <variables>
                <variable name="testVar" type="\\Student" />
            </variables>
            <functions>
                <function name="testFunction" returnType="bool" arguments="(string $moduleName)" description="Test description" />
            </functions>
            <filters>
                <filter name="myFilter" arguments=":(?limit = 0)" description="Test filter description" insertColons=":" />
            </filters>
        </latte>
        """;

    @Test
    public void readsTheVersion1Example() {
        LatteXmlData data = read(VERSION_1);

        assertEquals(3, data.getTags().size());
        LatteTagSettings myIf = data.getTags().get(0);
        assertEquals("myIf", myIf.getMacroName());
        assertEquals(LatteTagSettings.Type.PAIR, myIf.getType());
        assertEquals("condition", myIf.getArguments());
        assertTrue(myIf.isDeprecated());
        assertEquals("MyIf is deprecated, use {if ...} instead.", myIf.getDeprecatedMessage());
        assertFalse(myIf.isAllowedModifiers());

        LatteTagSettings myFor = data.getTags().get(1);
        assertTrue(myFor.isAllowedModifiers());
        assertTrue(myFor.isMultiLine());
        assertFalse(myFor.isDeprecated());

        LatteArgumentSettings argument = data.getTags().get(2).getArgumentSettings().get(0);
        assertEquals("name", argument.getName());
        assertArrayEquals(
            new LatteArgumentSettings.Type[]{LatteArgumentSettings.Type.PHP_IDENTIFIER, LatteArgumentSettings.Type.VARIABLE, LatteArgumentSettings.Type.PHP_EXPRESSION},
            argument.getArgumentTypes()
        );
        assertEquals("string", argument.getValidType());
        assertTrue(argument.isRequired());
        assertFalse(argument.isRepeatable());

        LatteVariableSettings variable = data.getVariables().get(0);
        assertEquals("testVar", variable.getVarName());
        assertEquals("\\Student", variable.getVarType());

        LatteFunctionSettings function = data.getFunctions().get(0);
        assertEquals("testFunction", function.getFunctionName());
        assertEquals("bool", function.getFunctionReturnType());
        assertEquals("(string $moduleName)", function.getFunctionHelp());
        assertEquals("Test description", function.getFunctionDescription());
        assertTrue(function.getArgumentSettings().isEmpty());

        LatteFilterSettings filter = data.getFilters().get(0);
        assertEquals("myFilter", filter.getModifierName());
        assertEquals(":(?limit = 0)", filter.getModifierHelp());
        assertEquals("Test filter description", filter.getModifierDescription());
        assertEquals(":", filter.getModifierInsert());

        assertFalse(data.getDescribesBuiltIns());
    }

    @Test
    public void attributesEverythingToTheGivenVendorWhateverTheFileSays() {
        LatteXmlData data = read(VERSION_1, LatteConfiguration.Vendor.OTHER, "acme/widgets");

        assertEquals("acme/widgets", data.getTags().get(0).getVendorName());
        assertEquals(LatteConfiguration.Vendor.OTHER, data.getTags().get(0).getVendor());
        assertEquals("acme/widgets", data.getFilters().get(0).getVendorName());
        assertEquals("acme/widgets", data.getFunctions().get(0).getVendorName());
        assertEquals("acme/widgets", data.getVariables().get(0).getVendorName());
    }

    @Test
    public void keepsArgumentHintsWrittenAsText() {
        LatteXmlData data = read("""
            <latte version="1" vendor="myVendor/myPackage">
                <tags>
                    <tag name="formRow" type="UNPAIRED_ATTR" arguments="$element, attrs"/>
                    <tag name="formInput" type="UNPAIRED_ATTR" arguments="$element, "/>
                </tags>
            </latte>
            """);

        assertEquals(2, data.getTags().size());
        assertEquals("$element, attrs", data.getTags().get(0).getArguments());
        assertEquals("$element, attrs", data.getTags().get(0).getArgumentsInfo());
        assertTrue(data.getTags().get(0).getArgumentSettings().isEmpty());
        assertEquals(LatteTagSettings.Type.UNPAIRED_ATTR, data.getTags().get(1).getType());
    }

    @Test
    public void readsTheOldNamesOfAttributesAndTypes() {
        LatteXmlData data = read("""
            <latte version="1">
                <tags>
                    <tag name="go" type="UNPAIRED" allowedModifiers="true">
                        <arguments>
                            <argument name="destination" types="LINK_DESTINATION,PHP_EXPRESSION"/>
                        </arguments>
                    </tag>
                </tags>
            </latte>
            """);

        LatteTagSettings tag = data.getTags().get(0);
        assertTrue(tag.isAllowedModifiers());
        assertArrayEquals(
            new LatteArgumentSettings.Type[]{LatteArgumentSettings.Type.LINK, LatteArgumentSettings.Type.PHP_EXPRESSION},
            tag.getArgumentSettings().get(0).getArgumentTypes()
        );
    }

    @Test
    public void skipsWhatItCannotUseAndKeepsTheRest() {
        LatteXmlData data = read("""
            <latte version="1">
                <tags>
                    <tag type="PAIR"/>
                    <tag name="noType"/>
                    <tag name="badType" type="SOMETIMES"/>
                    <tag name="good" type="UNPAIRED">
                        <arguments>
                            <argument types="PHP_EXPRESSION"/>
                            <argument name="onlyUnknown" types="FUTURE_TYPE"/>
                            <argument name="someUnknown" types="FUTURE_TYPE, PHP_EXPRESSION"/>
                        </arguments>
                    </tag>
                </tags>
                <filters><filter description="no name"/><filter name="ok"/></filters>
                <functions><function/><function name="fn"/></functions>
                <variables><variable/><variable name="$dollar"/></variables>
                <somethingFromTheFuture with="attributes"><tag name="ignored" type="PAIR"/></somethingFromTheFuture>
            </latte>
            """);

        assertEquals(1, data.getTags().size());
        LatteTagSettings good = data.getTags().get(0);
        assertEquals("good", good.getMacroName());
        assertEquals(1, good.getArgumentSettings().size());
        assertEquals("someUnknown", good.getArgumentSettings().get(0).getName());
        assertArrayEquals(new LatteArgumentSettings.Type[]{LatteArgumentSettings.Type.PHP_EXPRESSION}, good.getArgumentSettings().get(0).getArgumentTypes());

        assertEquals(List.of("ok"), data.getFilters().stream().map(LatteFilterSettings::getModifierName).toList());
        assertEquals("fn", data.getFunctions().get(0).getFunctionName());
        assertEquals("mixed", data.getFunctions().get(0).getFunctionReturnType());
        assertEquals("dollar", data.getVariables().get(0).getVarName());
        assertEquals("mixed", data.getVariables().get(0).getVarType());
    }

    @Test
    public void recognizesACopyOfTheBuiltInDefinitions() {
        assertTrue(read("<latte version=\"1\" vendor=\"latte\"/>").getDescribesBuiltIns());
        assertTrue(read("<latte version=\"1\" vendor=\"nette/application\"/>").getDescribesBuiltIns());
        assertTrue(read("<latte version=\"1\" vendor=\"Nette/Forms\"/>").getDescribesBuiltIns());
        assertFalse(read("<latte version=\"1\" vendor=\"nette/caching\"/>").getDescribesBuiltIns());
        assertFalse(read("<latte version=\"2\"/>").getDescribesBuiltIns());
    }

    @Test
    public void isNullForWhatIsNotALatteDocument() {
        assertNull(readOrNull(""));
        assertNull(readOrNull("   "));
        assertNull(readOrNull("<latte><tags>"));
        assertNull(readOrNull("not xml at all"));
        assertNull(readOrNull("<project><component name=\"LattePluginSettings\"/></project>"));
    }

    @Test
    public void neverResolvesExternalEntities() throws IOException {
        Path secret = Files.createTempFile("latte-secret", ".txt");
        try {
            Files.writeString(secret, "LEAKED");
            LatteXmlData data = readOrNull("""
                <?xml version="1.0"?>
                <!DOCTYPE latte [<!ENTITY secret SYSTEM "%s">]>
                <latte version="1"><tags><tag name="x&secret;" type="PAIR"/></tags></latte>
                """.formatted(secret.toUri()));

            if (data != null) {
                for (LatteTagSettings tag : data.getTags()) {
                    assertFalse(tag.getMacroName(), tag.getMacroName().contains("LEAKED"));
                }
            }
        } finally {
            Files.delete(secret);
        }
    }

    @Test
    public void readsAFileThatNamesTheNamespace() {
        LatteXmlData data = read("""
            <latte version="2" xmlns="urn:latte-intellij">
                <tags><tag name="go" type="UNPAIRED"/></tags>
                <presenter base="App\\Base"><actions prefix="action"/></presenter>
            </latte>
            """);

        assertEquals("go", data.getTags().get(0).getMacroName());
        assertEquals(1, data.getClassRules().size());
    }

    @Test
    public void readsFunctionArguments() {
        LatteXmlData data = read("""
            <latte version="2">
                <functions>
                    <function name="go" returnType="string" arguments="(string $destination, mixed ...$args)">
                        <arguments>
                            <argument name="destination" types="LINK" required="true"/>
                            <argument name="args" types="PHP_EXPRESSION" repeatable="true"/>
                        </arguments>
                    </function>
                </functions>
            </latte>
            """);

        LatteFunctionSettings function = data.getFunctions().get(0);
        assertEquals("(string $destination, mixed ...$args)", function.getFunctionHelp());
        assertEquals(2, function.getArgumentSettings().size());
        assertArrayEquals(new LatteArgumentSettings.Type[]{LatteArgumentSettings.Type.LINK}, function.getArgumentSettings().get(0).getArgumentTypes());
        assertTrue(function.getArgumentSettings().get(1).isRepeatable());
    }

    @Test
    public void aRoleGivenTwiceAddsToTheFirst() {
        LatteXmlData data = read("""
            <latte version="2">
                <presenter base="App\\Base">
                    <actions prefix="action"/>
                    <actions attribute="App\\Page" prefix="render, action" exclude="actionInternal"/>
                </presenter>
            </latte>
            """);

        assertEquals(
            new RoleRule("\\App\\Page", List.of("action", "render"), Set.of("actionInternal")),
            data.getClassRules().get(0).getRoles().get(PresenterConventions.Role.ACTION)
        );
    }

    @Test
    public void readsPresenterAndComponentRules() {
        LatteXmlData data = read("""
            <latte version="2">
                <presenter base="App\\UI\\AttributePresenter">
                    <actions attribute="App\\Attribute\\Page"/>
                    <signals attribute="\\App\\Attribute\\Handler"/>
                    <components prefix="createComponent, make" exclude="createComponentInternal"/>
                    <renderModes/>
                    <templates path="templates/{action}.latte"/>
                    <templates path="{presenter}.{action}.latte"/>
                    <templates/>
                </presenter>
                <component base="\\App\\UI\\Widget">
                    <signals prefix="handle"/>
                </component>
                <presenter><actions prefix="action"/></presenter>
            </latte>
            """);

        assertEquals(2, data.getClassRules().size());

        ClassRules presenter = data.getClassRules().get(0);
        assertEquals(ClassRules.Kind.PRESENTER, presenter.getKind());
        assertEquals("\\App\\UI\\AttributePresenter", presenter.getBaseClass());
        assertEquals(new RoleRule("\\App\\Attribute\\Page", List.of(), Set.of()), presenter.getRoles().get(PresenterConventions.Role.ACTION));
        assertEquals(new RoleRule("\\App\\Attribute\\Handler", List.of(), Set.of()), presenter.getRoles().get(PresenterConventions.Role.SIGNAL));
        assertEquals(
            new RoleRule(null, List.of("createComponent", "make"), Set.of("createComponentInternal")),
            presenter.getRoles().get(PresenterConventions.Role.COMPONENT)
        );
        assertFalse("a role saying nothing is no role", presenter.getRoles().containsKey(PresenterConventions.Role.RENDER_MODE));
        assertEquals(List.of("templates/{action}.latte", "{presenter}.{action}.latte"), presenter.getTemplates());

        ClassRules component = data.getClassRules().get(1);
        assertEquals(ClassRules.Kind.COMPONENT, component.getKind());
        assertEquals("\\App\\UI\\Widget", component.getBaseClass());
        assertEquals(Set.of(PresenterConventions.Role.SIGNAL), component.getRoles().keySet());
        assertTrue(component.getTemplates().isEmpty());
    }

    private static LatteXmlData read(String text) {
        return read(text, LatteConfiguration.Vendor.OTHER, "test/package");
    }

    private static LatteXmlData read(String text, LatteConfiguration.Vendor vendor, String vendorName) {
        LatteXmlData data = LatteXmlReader.INSTANCE.read(text, vendor, vendorName);
        assertNotNull(data);
        return data;
    }

    private static LatteXmlData readOrNull(String text) {
        return LatteXmlReader.INSTANCE.read(text, LatteConfiguration.Vendor.OTHER, "test/package");
    }
}
