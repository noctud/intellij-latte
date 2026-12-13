package dev.noctud.latte.annotator;

import com.intellij.lang.annotation.*;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiRecursiveElementWalkingVisitor;
import com.intellij.psi.impl.source.tree.LeafPsiElement;
import dev.noctud.latte.config.LatteConfiguration;
import dev.noctud.latte.intentions.*;
import dev.noctud.latte.settings.LatteTagSettings;
import org.jetbrains.annotations.NotNull;
import dev.noctud.latte.intentions.AddCustomAttrOnlyMacro;
import dev.noctud.latte.intentions.AddCustomPairMacro;
import dev.noctud.latte.intentions.AddCustomUnpairedMacro;
import dev.noctud.latte.psi.*;
import dev.noctud.latte.syntaxHighlighter.LatteSyntaxHighlighter;

import java.util.Set;

/**
 * Annotator is mostly used to check semantic rules which can not be easily checked during parsing.
 */
public class LatteAnnotator implements Annotator {
    private static final Set<String> VALID_SYNTAX_MODES = Set.of("off", "double", "single");

    @Override
    public void annotate(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
        if (element instanceof LatteMacroClassic) {
            checkMacroClassic((LatteMacroClassic) element, holder);

        } else if (element instanceof LatteNetteAttr) {
            checkNetteAttr((LatteNetteAttr) element, holder);

        } else if (element instanceof LatteLinkPart || element instanceof LatteControlPart) {
            colorArgument(element, holder);

        } else if (element instanceof LeafPsiElement && element.getParent().getLastChild() instanceof PsiErrorElement) {
            LeafPsiElement leaf = (LeafPsiElement) element;
            if (leaf.getElementType() == LatteTypes.T_MACRO_OPEN_TAG_OPEN || leaf.getElementType() == LatteTypes.T_MACRO_CLOSE_TAG_OPEN) {
                createErrorAnnotation(holder, "Malformed tag. Missing closing }");
            }
        }
    }

    /**
     * Colors the destination of a link, or the name of a component, of a tag the project's
     * definitions add. The editor's lexer colors those of the tags it knows itself, but it cannot
     * know the project's.
     */
    private void colorArgument(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
        boolean link = element instanceof LatteLinkPart;
        LatteConfiguration configuration = LatteConfiguration.getInstance(element.getProject());
        Set<String> tags = link ? configuration.getLinkTags() : configuration.getComponentTags();
        if (tags.isEmpty()) {
            return;
        }

        String tagName = null;
        for (PsiElement parent = element.getParent(); parent != null && !(parent instanceof LatteFile); parent = parent.getParent()) {
            if (parent instanceof LatteMacroTag) {
                tagName = ((LatteMacroTag) parent).getMacroName();
                break;
            } else if (parent instanceof LatteNetteAttr) {
                tagName = ((LatteNetteAttr) parent).getAttrName().getText();
                break;
            }
        }

        if (tagName != null && tags.contains(tagName)) {
            holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                .textAttributes(link ? LatteSyntaxHighlighter.MACRO_LINK : LatteSyntaxHighlighter.MACRO_CONTROL)
                .create();
        }
    }

    private void checkNetteAttr(@NotNull LatteNetteAttr element, @NotNull AnnotationHolder holder) {
        PsiElement attrName = element.getAttrName();
        String tagName = attrName.getText();
        boolean prefixed = false;

        if (tagName.startsWith("n:inner-")) {
            prefixed = true;
            tagName = tagName.substring(8);
        } else if (tagName.startsWith("n:tag-")) {
            prefixed = true;
            tagName = tagName.substring(6);
        } else {
            tagName = tagName.substring(2);
        }

        Project project = element.getProject();
        LatteTagSettings macro = LatteConfiguration.getInstance(project).getTag(tagName);
        if (macro == null || macro.getType() == LatteTagSettings.Type.UNPAIRED) {
            AnnotationBuilder builder = holder.newAnnotation(HighlightSeverity.ERROR, "Unknown attribute tag " + attrName.getText())
                .range(attrName)
                .withFix(new AddCustomPairMacro(tagName));
            if (!prefixed) {
                builder = builder.withFix(new AddCustomAttrOnlyMacro(tagName));
            }
            builder.create();

        } else if (prefixed && macro.getType() != LatteTagSettings.Type.PAIR && macro.getType() != LatteTagSettings.Type.AUTO_EMPTY) {
            createErrorAnnotation(holder, attrName, "Attribute tag n:" + tagName + " can not be used with prefix.");
        }

        if (tagName.equals("syntax")) {
            LatteNetteAttrValue attrValue = element.getAttrValue();
            if (attrValue != null) {
                LatteMacroContent content = attrValue.getMacroContent();
                if (content != null) {
                    String mode = content.getText().trim();
                    if (!VALID_SYNTAX_MODES.contains(mode)) {
                        createErrorAnnotation(holder, content, "Invalid syntax mode '" + mode + "'. Expected: off, double, or single");
                    }
                }
            }
        }
    }

    private void checkMacroClassic(@NotNull LatteMacroClassic element, @NotNull AnnotationHolder holder) {
        LatteMacroTag openTag = element.getOpenTag();
        LatteMacroTag closeTag = element.getCloseTag();

        String openTagName = openTag.getMacroName();
        LatteTagSettings macro = LatteConfiguration.getInstance(element.getProject()).getTag(openTagName);
        if (macro == null || macro.getType() == LatteTagSettings.Type.ATTR_ONLY) {
            boolean isOk = false;
            LatteMacroContent content = openTag.getMacroContent();
            if (content != null) {
                LattePhpContent phpContent = content.getFirstPhpContent();
                if (phpContent != null && phpContent.getFirstChild() instanceof LattePhpVariable) {
                    isOk = true;
                }
            }

            if (!isOk) {
                if (macro != null) {
                    createErrorAnnotation(holder, openTag, "Can not use n:" + openTagName + " attribute as normal tag");
                    if (closeTag != null) {
                        createErrorAnnotation(holder, closeTag, "Tag n:" + openTagName + " can not be used as pair tag");
                    }

                } else {
                    AnnotationBuilder annotation = holder.newAnnotation(HighlightSeverity.ERROR, "Unknown tag {" + openTagName + "}").range(openTag);
                    annotation = annotation.withFix(new AddCustomPairMacro(openTagName));
                    annotation = annotation.withFix(new AddCustomUnpairedMacro(openTagName));
                    annotation.create();
                }
            }
        }

        if (openTagName.equals("syntax")) {
            checkSyntaxModeArgument(openTag, holder);
        }

        String closeTagName = closeTag != null ? closeTag.getMacroName() : null;
        if (closeTagName != null && !closeTagName.isEmpty() && !closeTagName.equals(openTagName)) {
            createErrorAnnotation(holder, closeTag, "Unexpected {/" + closeTagName + "}, expected {/" + openTagName + "}");
        }

        if (
            macro != null
                && closeTag == null
                && ((element instanceof LattePairMacro && macro.getType() == LatteTagSettings.Type.AUTO_EMPTY) || macro.getType() == LatteTagSettings.Type.PAIR)
        ) {
            final int[] unclosed = {0};
            openTag.getParent().acceptChildren(new PsiRecursiveElementWalkingVisitor() {
                @Override
                public void visitElement(@NotNull PsiElement element) {
                    if (element instanceof LattePairMacro) {
                        LatteMacroTag tag = ((LattePairMacro) element).getOpenTag();
                        if (tag.getMacroName().equals("block") && ((LattePairMacro) element).getCloseTag() == null) {
                            unclosed[0]++;
                        } else {
                            super.visitElement(element);
                        }

                    } else {
                        super.visitElement(element);
                    }
                }
            });
            //PsiElement el = PsiTreeUtil.getChildOfAnyType(openTag.getParent(), LattePairMacro.class);
            if (!macro.isTagBlock() || unclosed[0] > 0) {
                createErrorAnnotation(holder, openTag, "Unclosed tag " + openTagName);
            }
        }
    }

    private void checkSyntaxModeArgument(@NotNull LatteMacroTag tag, @NotNull AnnotationHolder holder) {
        LatteMacroContent content = tag.getMacroContent();
        if (content == null) {
            createErrorAnnotation(holder, tag, "Missing syntax mode. Expected: off, double, or single");
            return;
        }
        String mode = content.getText().trim();
        if (!VALID_SYNTAX_MODES.contains(mode)) {
            createErrorAnnotation(holder, content, "Invalid syntax mode '" + mode + "'. Expected: off, double, or single");
        }
    }

    private void createErrorAnnotation(final @NotNull AnnotationHolder holder, final @NotNull String message) {
        holder.newAnnotation(HighlightSeverity.ERROR, message).create();
    }

    private void createErrorAnnotation(
        final @NotNull AnnotationHolder holder,
        final @NotNull PsiElement element,
        final @NotNull String message
    ) {
        holder.newAnnotation(HighlightSeverity.ERROR, message).range(element).create();
    }
}
