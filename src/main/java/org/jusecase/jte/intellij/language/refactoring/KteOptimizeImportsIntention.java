package org.jusecase.jte.intellij.language.refactoring;


import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiFile;

import org.jetbrains.annotations.NotNull;

import java.util.List;


public final class KteOptimizeImportsIntention extends AbstractKteRemoveUnusedIntention {
    
    private static final String TEXT = "Optimize imports";
    
    private final List<TextRange> importRanges;
    
    public KteOptimizeImportsIntention(@NotNull PsiFile file, @NotNull List<TextRange> importRanges) {
        super(TEXT, file);
        this.importRanges = List.copyOf(importRanges);
    }
    
    @Override
    public void invoke(@NotNull Project project, Editor editor, PsiFile file) {
        if (isAvailable(project, editor, file)) {
            KteNativeTemplateSourceEditUtil.optimizeImports(file, importRanges);
        }
    }
}
