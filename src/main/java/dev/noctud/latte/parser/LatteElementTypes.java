package dev.noctud.latte.parser;

import com.intellij.lang.*;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiElement;
import com.intellij.psi.tree.ILightStubFileElementType;
import com.intellij.util.diff.FlyweightCapableTreeStructure;
import org.jetbrains.annotations.NotNull;
import dev.noctud.latte.LatteLanguage;
import dev.noctud.latte.indexes.stubs.LatteFileStub;

public class LatteElementTypes {
    public static LatteLanguage LANG = LatteLanguage.INSTANCE;

    public static final ILightStubFileElementType<LatteFileStub> FILE = new ILightStubFileElementType<>(LANG) {
        @NotNull
        @Override
        public String getExternalId() {
            return "latte." + super.getExternalId();
        }

        /**
         * Raised whenever the same text may parse differently: the templates indexed before are
         * then indexed again rather than read with stubs that no longer match. 1: tags from
         * latte-intellij.xml files can take links and components.
         */
        @Override
        public int getStubVersion() {
            return 1;
        }

        @Override
        public FlyweightCapableTreeStructure<LighterASTNode> parseContentsLight(ASTNode chameleon) {
            PsiElement psi = chameleon.getPsi();
            assert psi != null : "Bad chameleon: " + chameleon;

            Project project = psi.getProject();
            PsiBuilderFactory factory = PsiBuilderFactory.getInstance();
            PsiBuilder builder = factory.createBuilder(project, chameleon);
            ParserDefinition parserDefinition = LanguageParserDefinitions.INSTANCE.forLanguage(getLanguage());
            assert parserDefinition != null : this;

            new LatteProjectParser().parseLight(this, builder);
            return builder.getLightTree();
        }
    };

}
