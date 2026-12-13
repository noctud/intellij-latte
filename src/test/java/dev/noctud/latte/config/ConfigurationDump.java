package dev.noctud.latte.config;

import dev.noctud.latte.settings.LatteArgumentSettings;
import dev.noctud.latte.settings.LatteFilterSettings;
import dev.noctud.latte.settings.LatteFunctionSettings;
import dev.noctud.latte.settings.LatteTagSettings;
import dev.noctud.latte.settings.LatteVariableSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Every field of a set of definitions that changes what the plugin does, one line each and in a
 * fixed order, so that two sets can be compared as text and a difference reads as a diff.
 */
final class ConfigurationDump {

    private ConfigurationDump() {
    }

    static String dump(
        Collection<LatteTagSettings> tags,
        Collection<LatteFilterSettings> filters,
        Collection<LatteFunctionSettings> functions,
        Collection<LatteVariableSettings> variables
    ) {
        List<String> lines = new ArrayList<>();

        tags.stream().sorted(Comparator.comparing(LatteTagSettings::getMacroName)).forEach(tag -> {
            lines.add("tag " + tag.getMacroName()
                + " type=" + tag.getMacroType()
                + " arguments=" + quote(tag.getArguments())
                + " filters=" + tag.isAllowedModifiers()
                + " multiLine=" + tag.isMultiLine()
                + " deprecated=" + tag.isDeprecated()
                + " deprecatedMessage=" + quote(tag.getDeprecatedMessage()));
            for (LatteArgumentSettings argument : tag.getArgumentSettings()) {
                lines.add("  argument " + argument.getName()
                    + " types=" + Arrays.stream(argument.getArgumentTypes()).map(Enum::name).collect(Collectors.joining(","))
                    + " validType=" + quote(argument.getValidType())
                    + " required=" + argument.isRequired()
                    + " repeatable=" + argument.isRepeatable());
            }
        });

        filters.stream().sorted(Comparator.comparing(LatteFilterSettings::getModifierName)).forEach(filter ->
            lines.add("filter " + filter.getModifierName()
                + " help=" + quote(filter.getModifierHelp())
                + " description=" + quote(filter.getModifierDescription())
                + " insert=" + quote(filter.getModifierInsert()))
        );

        functions.stream().sorted(Comparator.comparing(LatteFunctionSettings::getFunctionName)).forEach(function ->
            lines.add("function " + function.getFunctionName()
                + " returnType=" + quote(function.getFunctionReturnType())
                + " help=" + quote(function.getFunctionHelp())
                + " description=" + quote(function.getFunctionDescription()))
        );

        variables.stream().sorted(Comparator.comparing(LatteVariableSettings::getVarName)).forEach(variable ->
            lines.add("variable " + variable.getVarName() + " type=" + quote(variable.getVarType()))
        );

        return String.join("\n", lines) + "\n";
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
