package dev.noctud.latte.settings;

import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.SimpleModificationTracker;
import com.intellij.util.xmlb.XmlSerializerUtil;
import com.intellij.util.xmlb.annotations.Tag;
import dev.noctud.latte.config.LatteConfiguration;
import dev.noctud.latte.config.LatteXmlDiscovery;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

@State(
    name = "LattePluginSettings",
    storages = {
        @Storage("latte.xml")
    }
)
public class LatteSettings implements PersistentStateComponent<LatteSettings> {

    /** Counts the changes made through the settings pages, the intentions and loading the state. */
    private final SimpleModificationTracker modificationTracker = new SimpleModificationTracker();

    /** Whether the {@code latte-intellij.xml} files of the project and its packages are read. */
    public boolean enableXmlLoading = true;

    public boolean enableNette = true;

    public boolean enableNetteForms = true;

    public boolean enableDefaultVariables = true;

    public boolean enableCustomMacros = true;

    public boolean enableCustomModifiers = true;

    public boolean enableCustomFunctions = true;

    public List<LatteVariableSettings> variableSettings = new ArrayList<>();

    @Tag("customMacroSettings")
    public List<LatteTagSettings> tagSettings = new ArrayList<>();

    @Tag("customModifierSettings")
    public List<LatteFilterSettings> filterSettings = new ArrayList<>();

    @Tag("customFunctionSettings")
    public List<LatteFunctionSettings> functionSettings = new ArrayList<>();

    public static LatteSettings getInstance(Project project) {
        return project.getService(LatteSettings.class);
    }

    public boolean isEnabledSourceVendor(LatteConfiguration.Vendor vendor) {
        if (vendor == LatteConfiguration.Vendor.NETTE_APPLICATION) {
            return enableNette;
        } else if (vendor == LatteConfiguration.Vendor.NETTE_FORMS) {
            return enableNetteForms;
        }
        return true;
    }

    @Nullable
    @Override
    public LatteSettings getState() {
        // add initializing here if needed
        return this;
    }

    @Override
    public void loadState(@NotNull LatteSettings settings) {
        XmlSerializerUtil.copyBean(settings, this);
        modified();
    }

    /** Call after changing the settings, so that what is derived from them is derived again. */
    public void modified() {
        modificationTracker.incModificationCount();
    }

    /**
     * Call after changing the settings of the project from the settings pages or an intention:
     * besides {@link #modified()}, the templates are parsed again when the change touched what the
     * parser reads.
     */
    public static void changed(@NotNull Project project) {
        getInstance(project).modified();
        // The default project, behind the settings for new projects, has no templates to parse.
        if (!project.isDefault()) {
            LatteXmlDiscovery.getInstance(project).settingsChanged();
        }
    }

    public long getModificationCount() {
        return modificationTracker.getModificationCount();
    }
}

