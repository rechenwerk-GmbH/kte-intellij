package org.jusecase.jte.intellij.language.refactoring;

import com.intellij.modcommand.ActionContext;
import com.intellij.modcommand.ModCommand;
import com.intellij.modcommand.ModCommandAction;
import com.intellij.modcommand.Presentation;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jusecase.jte.intellij.language.template.KteKotlinImportResolver;
import org.jusecase.jte.intellij.language.template.KteTemplateSignatureService;

import java.util.List;

public final class KteAddImportIntention implements ModCommandAction {
    private final TextRange range;
    private final String name;

    private KteAddImportIntention(TextRange range, String name) {
        this.range = range;
        this.name = name;
    }

    @Nullable
    public static KteAddImportIntention forParameterType(@NotNull PsiFile file, @NotNull TextRange range) {
        if (range.isEmpty() || !isParameterType(file, range)) {
            return null;
        }
        CharSequence text = file.getViewProvider().getContents();
        int before = range.getStartOffset() - 1;
        while (before >= 0 && Character.isWhitespace(text.charAt(before))) {
            before--;
        }
        if (before >= 0 && text.charAt(before) == '.') {
            return null;
        }
        return new KteAddImportIntention(range, range.subSequence(text).toString());
    }

    private static boolean isParameterType(PsiFile file, TextRange range) {
        return KteTemplateSignatureService.resolve(file).parameters().stream().anyMatch(param ->
                param.declarationRange().contains(range) && range.getStartOffset() > param.nameRange().getEndOffset());
    }

    @Override
    public @NotNull String getFamilyName() {
        return "Add @import";
    }

    @Override
    public @Nullable Presentation getPresentation(@NotNull ActionContext context) {
        List<String> choices = candidates(context.file());
        return switch (choices.size()) {
            case 0 -> null;
            case 1 -> Presentation.of("Add @import '" + choices.getFirst() + "'");
            default -> Presentation.of("Add @import for '" + name + "'…");
        };
    }

    @Override
    public @NotNull ModCommand perform(@NotNull ActionContext context) {
        PsiFile file = context.file();
        List<String> choices = candidates(file);
        return switch (choices.size()) {
            case 0 -> ModCommand.nop();
            case 1 -> ModCommand.psiUpdate(file,
                    copy -> KteNativeTemplateSourceEditUtil.addImport(copy, choices.getFirst()));
            default -> ModCommand.chooseAction("Import '" + name + "'", choices.stream()
                    .map(fqn -> ModCommand.psiUpdateStep(file, fqn,
                            (copy, updater) -> KteNativeTemplateSourceEditUtil.addImport(copy, fqn)))
                    .toList());
        };
    }

    private List<String> candidates(PsiFile file) {
        PsiFile template = KteTemplateSignatureService.resolveKteFile(file);
        if (template == null || !KteNativeTemplateSourceEditUtil.isValidRange(template, range) ||
                !name.contentEquals(range.subSequence(template.getViewProvider().getContents())) ||
                !isParameterType(template, range)) {
            return List.of();
        }
        return new KteKotlinImportResolver(template).importableClassNames(name);
    }
}
