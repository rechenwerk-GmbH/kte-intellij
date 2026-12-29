package org.jusecase.jte.intellij.language.refactoring;

import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiFile;

import org.jetbrains.annotations.NotNull;

public class KteRemoveParameterIntention extends AbstractKteRemoveUnusedIntention {
    private static final String TEXT = "Remove unused @param";
    private final TextRange parameterRange;
    
    public KteRemoveParameterIntention(@NotNull PsiFile file, @NotNull TextRange parameterRange) {
        super(TEXT, file);
        this.parameterRange = parameterRange;
    }
    
    @Override
    public void invoke(@NotNull Project project, Editor editor, PsiFile file) {
        if (isAvailable(project, editor, file)) {
            KteNativeTemplateSourceEditUtil.removeParameter(file, parameterRange);
        }
    }
}
