package org.jusecase.jte.intellij.language.refactoring;


import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * @author Jôph E.F. Yamba
 * @since 28/12/2026
 **/
public class KteRemoveUnusedImportsIntention implements IntentionAction {
    private static final String TEXT = "Optimize imports";
    private final VirtualFile template;
    private final long modificationStamp;
    private final List<TextRange> importRanges;
    
    public KteRemoveUnusedImportsIntention(@NotNull PsiFile file, @NotNull List<TextRange> importRanges) {
        template = file.getViewProvider().getVirtualFile();
        modificationStamp = file.getModificationStamp();
        this.importRanges = importRanges;
    }
    
    @Override
    public @NotNull String getText() {
        return TEXT;
    }
    
    @Override
    public @NotNull String getFamilyName() {
        return TEXT;
    }
    
    @Override
    public boolean isAvailable(@NotNull Project project, Editor editor, PsiFile file) {
        if (file == null || !template.equals(file.getViewProvider().getVirtualFile()) ||
                file.getModificationStamp() != modificationStamp) {
            return false;
        }
        // An edit anywhere in the template can turn an unused import into a used one.
        var document = file.getViewProvider().getDocument();
        return document != null && PsiDocumentManager.getInstance(project).isCommitted(document);
    }
    
    @Override
    public void invoke(@NotNull Project project, Editor editor, PsiFile file) {
        if (isAvailable(project, editor, file)) {
            KteNativeTemplateSourceEditUtil.removeImports(file, importRanges);
        }
    }
    
    @Override
    public boolean startInWriteAction() {
        return true;
    }
    
    @Override
    public @NotNull IntentionPreviewInfo generatePreview(@NotNull Project project,
                                                         @NotNull Editor editor,
                                                         @NotNull PsiFile file) {
        return IntentionPreviewInfo.EMPTY;
    }
}
