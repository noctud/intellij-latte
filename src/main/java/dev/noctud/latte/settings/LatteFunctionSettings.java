package dev.noctud.latte.settings;

import com.intellij.util.xmlb.annotations.Attribute;
import com.intellij.util.xmlb.annotations.Transient;
import dev.noctud.latte.config.LatteConfiguration;
import org.jetbrains.annotations.NotNull;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class LatteFunctionSettings extends BaseLatteSettings implements Serializable {

    private String functionName;
    private String functionReturnType;
    private String functionHelp;
    private String functionDescription;

    /** What the arguments are, from a {@code latte-intellij.xml}; never stored in the settings. */
    private List<LatteArgumentSettings> argumentSettings = Collections.emptyList();

    public LatteFunctionSettings() {
        super();
    }

    public LatteFunctionSettings(String functionName) {
        this(functionName, "mixed", "", "");
    }

    public LatteFunctionSettings(String functionName, String functionReturnType, String functionHelp) {
        this(functionName, functionReturnType, functionHelp, "");
    }

    public LatteFunctionSettings(String functionName, String functionReturnType, String functionHelp, String functionDescription) {
        this(functionName, functionReturnType, functionHelp, functionDescription, LatteConfiguration.Vendor.OTHER, "");
    }

    public LatteFunctionSettings(
        String functionName,
        String functionReturnType,
        String functionHelp,
        String functionDescription,
        LatteConfiguration.Vendor vendor,
        String vendorName
    ) {
        super(vendor, vendorName);
        this.functionName = functionName;
        this.functionReturnType = functionReturnType;
        this.functionHelp = functionHelp;
        this.functionDescription = functionDescription;
    }

    public LatteFunctionSettings setVendor(LatteConfiguration.Vendor vendor) {
        super.setVendor(vendor);
        return this;
    }

    public void setFunctionName(String functionName) {
        this.functionName = functionName;
    }

    public void setFunctionReturnType(String returnType) {
        this.functionReturnType = returnType;
    }

    public void setFunctionHelp(String functionHelp) {
        this.functionHelp = functionHelp;
    }

    public void setFunctionDescription(String functionDescription) {
        this.functionDescription = functionDescription;
    }

    @Attribute("FunctionName")
    public String getFunctionName() {
        return functionName;
    }

    @Attribute("FunctionReturnType")
    public String getFunctionReturnType() {
        return functionReturnType;
    }

    @Attribute("FunctionHelp")
    public String getFunctionHelp() {
        return functionHelp;
    }

    @Attribute("FunctionDescription")
    public String getFunctionDescription() {
        return functionDescription;
    }

    @Transient
    public @NotNull List<LatteArgumentSettings> getArgumentSettings() {
        return argumentSettings;
    }

    @Transient
    public void setArgumentSettings(@NotNull List<LatteArgumentSettings> argumentSettings) {
        this.argumentSettings = argumentSettings;
    }

    @Override
    public int hashCode() {
        return Objects.hash(functionName, functionReturnType, functionHelp, functionDescription, argumentSettings);
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof LatteFunctionSettings &&
            Objects.equals(((LatteFunctionSettings) obj).getFunctionName(), this.getFunctionName()) &&
            Objects.equals(((LatteFunctionSettings) obj).getFunctionReturnType(), this.getFunctionReturnType()) &&
            Objects.equals(((LatteFunctionSettings) obj).getFunctionDescription(), this.getFunctionDescription()) &&
            Objects.equals(((LatteFunctionSettings) obj).getFunctionHelp(), this.getFunctionHelp()) &&
            Objects.equals(((LatteFunctionSettings) obj).getArgumentSettings(), this.getArgumentSettings());
    }
}
