package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.psi.KtNamedDeclaration;
import org.jusecase.jte.intellij.language.psi.JtePsiJavaInjection;
import org.jusecase.jte.intellij.language.psi.JtePsiParam;

/** Resolves .kte references through the shared Kotlin model. */
public final class KteKotlinSemanticService {
    private static final Logger LOG = Logger.getInstance(KteKotlinSemanticService.class);

    private KteKotlinSemanticService() {
    }

    @Nullable
    public static PsiElement resolveReferenceAtTemplateRange(@NotNull JtePsiJavaInjection injection,
                                                              @NotNull TextRange rangeInElement) {
        PsiFile sourceFile = injection.getContainingFile();
        if (sourceFile == null || rangeInElement.isEmpty()) {
            return null;
        }

        try {
            KteKotlinModelService.Model model = KteKotlinModelService.getInstance(sourceFile.getProject())
                    .getModel(sourceFile);
            int sourceOffset = injection.getTextRange().getStartOffset() + rangeInElement.getStartOffset()
                    + rangeInElement.getLength() / 2;
            Integer kotlinOffset = model.projection().mapTemplateOffsetToKotlin(sourceOffset);
            if (kotlinOffset == null) {
                return null;
            }

            PsiReference reference = model.ktFile().findReferenceAt(kotlinOffset);
            PsiElement target = reference == null ? null : reference.resolve();
            if (target == null) {
                return null;
            }
            if (target.getContainingFile() != model.ktFile()) {
                return target.getNavigationElement();
            }
            return mapModelTargetBackToTemplate(sourceFile, model.projection(), target);
        } catch (ProcessCanceledException exception) {
            throw exception;
        } catch (RuntimeException | LinkageError exception) {
            if (ApplicationManager.getApplication().isUnitTestMode()) {
                throw exception;
            }
            LOG.warn("Unable to resolve KTE Kotlin reference", exception);
            return null;
        }
    }

    @Nullable
    private static PsiElement mapModelTargetBackToTemplate(@NotNull PsiFile sourceFile,
                                                            @NotNull KteKotlinProjection projection,
                                                            @NotNull PsiElement target) {
        KtNamedDeclaration declaration = PsiTreeUtil.getParentOfType(target, KtNamedDeclaration.class, false);
        PsiElement name = declaration == null ? null : declaration.getNameIdentifier();
        TextRange mappedName = name == null ? null : projection.mapKotlinRangeToTemplate(name.getTextRange());
        if (mappedName != null) {
            PsiElement source = sourceFile.findElementAt(mappedName.getStartOffset());
            JtePsiJavaInjection injection = PsiTreeUtil.getParentOfType(source, JtePsiJavaInjection.class, false);
            // A loop or lambda may shadow an @param. Only its declaration offset identifies the parameter.
            if (injection != null && injection.getParent() instanceof JtePsiParam parameter &&
                    parameter.getTextOffset() == mappedName.getStartOffset()) {
                return parameter;
            }
            return injection == null ? source : injection;
        }

        TextRange range = projection.mapKotlinRangeToTemplate(target.getTextRange());
        return range == null ? null : sourceFile.findElementAt(range.getStartOffset());
    }
}
