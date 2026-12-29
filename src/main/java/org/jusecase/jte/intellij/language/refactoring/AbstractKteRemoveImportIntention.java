package org.jusecase.jte.intellij.language.refactoring;

import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;

import org.jetbrains.annotations.NotNull;

public abstract class AbstractKteRemoveImportIntention implements IntentionAction {
    
    private final String text;
    private final VirtualFile template;
    private final long modificationStamp;
    
    protected AbstractKteRemoveImportIntention(@NotNull String text, @NotNull PsiFile file) {
        this.text = text;
        this.template = file.getViewProvider().getVirtualFile();
        this.modificationStamp = file.getModificationStamp();
    }
    
    @Override
    public @NotNull String getText() {
        return text;
    }
    
    @Override
    public @NotNull String getFamilyName() {
        return text;
    }
    
    @Override
    public boolean isAvailable(@NotNull Project project, Editor editor, PsiFile file) {
        if (file == null
            || !template.equals(file.getViewProvider().getVirtualFile())
            || file.getModificationStamp() != modificationStamp) {
            
            return false;
        }
        
        var document = file.getViewProvider().getDocument();
        return document != null && PsiDocumentManager.getInstance(project).isCommitted(document);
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