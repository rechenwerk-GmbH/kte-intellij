package org.jusecase.jte.intellij.language.kotlin;


import com.intellij.lang.ImportOptimizer;
import com.intellij.openapi.util.EmptyRunnable;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiFile;

import org.jetbrains.annotations.NotNull;
import org.jusecase.jte.intellij.language.psi.KtePsiFile;
import org.jusecase.jte.intellij.language.refactoring.KteNativeTemplateSourceEditUtil;

import java.util.List;


public class KteImportOptimizer implements ImportOptimizer {
    
    private final KteKotlinFileAnalysis analysis = new KteKotlinFileAnalysis();
    
    @Override
    public boolean supports(@NotNull PsiFile file) {
        return file instanceof KtePsiFile;
    }
    
    @Override
    public @NotNull Runnable processFile(@NotNull PsiFile file) {
        
        if (!supports(file)) {
            return EmptyRunnable.INSTANCE;
        }
        
        KteKotlinFileAnalysis.Result result = analysis.collectForEditor(file);
        
        if (result.analysisUnavailable()) {
            return EmptyRunnable.INSTANCE;
        }
        
        List<TextRange> unusedImportRanges = result.diagnostics()
                .stream()
                .filter(diagnostic -> "UNUSED_IMPORT".equals(diagnostic.factoryName()))
                .map(KteKotlinFileAnalysis.Diagnostic::range)
                .toList();
        
        if (unusedImportRanges.isEmpty()) {
            return () -> KteNativeTemplateSourceEditUtil.organizeImports(file);
        }
        
        return () -> KteNativeTemplateSourceEditUtil.optimizeImports(file, unusedImportRanges);
    }
}
