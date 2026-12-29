package org.jusecase.jte.intellij.language.refactoring;

import com.intellij.openapi.editor.Document;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.search.searches.ReferencesSearch;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.Query;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jusecase.jte.intellij.language.KteLanguage;
import org.jusecase.jte.intellij.language.psi.*;
import org.jusecase.jte.intellij.language.template.KteTemplateCallArguments;
import org.jusecase.jte.intellij.language.template.KteTemplateSignatureService;

import java.util.*;

public final class KteNativeTemplateSourceEditUtil {
    private KteNativeTemplateSourceEditUtil() {
    }

    public static boolean isKteFile(@NotNull PsiFile file) {
        return file instanceof KtePsiFile ||
                file.getViewProvider().getPsi(KteLanguage.INSTANCE) instanceof KtePsiFile;
    }

    public static boolean isValidRange(@NotNull PsiFile file, @NotNull TextRange range) {
        return range.getStartOffset() >= 0 &&
                range.getEndOffset() <= file.getTextLength() &&
                range.getStartOffset() <= range.getEndOffset();
    }

    public static void replace(@NotNull PsiFile file, @NotNull TextRange range, @NotNull String replacement) {
        Document document = document(file);
        if (document == null || !isValidRange(file, range)) {
            return;
        }

        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(file.getProject());
        if (documentManager.isDocumentBlockedByPsi(document)) {
            documentManager.doPostponedOperationsAndUnblockDocument(document);
        }

        document.replaceString(range.getStartOffset(), range.getEndOffset(), replacement);
        documentManager.commitDocument(document);
    }

    public static void delete(@NotNull PsiFile file, @NotNull TextRange range) {
        replace(file, range, "");
    }

    public static void insert(@NotNull PsiFile file, int offset, @NotNull String text) {
        replace(file, TextRange.create(offset, offset), text);
    }
    
    /**
     * Removes the import at the specified range.
     */
    static void removeImport(@NotNull PsiFile file, @NotNull TextRange range) {
        Document document = document(file);
        if (document == null || !isValidRange(file, range)) {
            return;
        }

        TextRange line = lineRange(document, range);
        CharSequence text = document.getCharsSequence();
        boolean standalone = line.contains(range) &&
                text.subSequence(line.getStartOffset(), range.getStartOffset()).toString().isBlank() &&
                text.subSequence(range.getEndOffset(), line.getEndOffset()).toString().isBlank();
        delete(file, standalone ? line : range);
    }    
    
    /**
     * Removes the parameter at the specified range.
     */
    static void removeParameter(@NotNull PsiFile file, @NotNull TextRange range) {
        PsiElement element = file.findElementAt(range.getStartOffset());
        
        JtePsiParam parameter = PsiTreeUtil.getParentOfType(element, JtePsiParam.class);
        
        if (parameter == null) {
            return;
        }
        
        Document document = document(file);
        if (document == null) {
            return;
        }
        
        removeArgumentsFromCallingTemplates(parameter);
        
        TextRange parameterRange = parameter.getTextRange();
        TextRange line = lineRange(document, parameterRange);
        CharSequence text = document.getCharsSequence();
        
        boolean standalone = line.contains(parameterRange) &&
                text.subSequence(line.getStartOffset(), parameterRange.getStartOffset()).toString().isBlank() &&
                text.subSequence(parameterRange.getEndOffset(), line.getEndOffset()).toString().isBlank();
        
        delete(file, standalone ? line : parameterRange);
    }
    
    private static void removeArgumentsFromCallingTemplates(@NotNull JtePsiParam parameter) {
        PsiFile declaringTemplate = parameter.getContainingFile();
        List<KteTemplateSignatureService.Parameter> signature = KteTemplateSignatureService.resolve(declaringTemplate).parameters();
        
        int parameterIndex = 0;
        while (parameterIndex < signature.size() && signature.get(parameterIndex).sourceElement() != parameter) {
            parameterIndex++;
        }
        if (parameterIndex == signature.size()) {
            return;
        }
        String parameterName = signature.get(parameterIndex).name();
        boolean canRemoveByPosition = signature.subList(0, parameterIndex + 1).stream()
                .noneMatch(KteTemplateSignatureService.Parameter::vararg);
        
        Set<JtePsiTemplate> templateCalls = new LinkedHashSet<>();
        for (PsiReference templateReference : ReferencesSearch.search(declaringTemplate).findAll()) {
            JtePsiTemplate templateCall = PsiTreeUtil.getParentOfType(templateReference.getElement(), JtePsiTemplate.class);
            
            if (templateCall != null) {
                templateCalls.add(templateCall);
            }
        }
        
        Map<PsiFile, List<TextRange>> removalRangesByCallingTemplate = new LinkedHashMap<>();
        for (JtePsiTemplate templateCall : templateCalls) {
            PsiFile callingTemplate = templateCall.getContainingFile();
            List<KteTemplateCallArguments.Argument> arguments = KteTemplateCallArguments.parse(templateCall);
            
            for (int argumentIndex = 0; argumentIndex < arguments.size(); argumentIndex++) {
                KteTemplateCallArguments.Argument argument = arguments.get(argumentIndex);
                boolean matchesByName = parameterName.equals(argument.name());
                boolean matchesByPosition = canRemoveByPosition
                        && argument.positional()
                        && argumentIndex == parameterIndex;
                
                if (matchesByName || matchesByPosition) {
                    removalRangesByCallingTemplate
                            .computeIfAbsent(callingTemplate, ignored -> new ArrayList<>())
                            .add(argumentRemovalRange(callingTemplate, argument.argumentRange()));
                }
            }
        }
        
        removalRangesByCallingTemplate.forEach(
            (callingTemplate, removalRanges) -> removalRanges.stream()
                .filter(removalRange -> removalRanges.stream().noneMatch(otherRange -> 
                    !otherRange.equals(removalRange) && otherRange.contains(removalRange)
                ))
                .sorted(Comparator.comparingInt(TextRange::getStartOffset).reversed())
                .forEach(removalRange -> delete(callingTemplate, removalRange))
        );
    }
    
    @NotNull
    public static TextRange argumentRemovalRange(@NotNull PsiFile file, @NotNull TextRange argumentRange) {
        if (!isValidRange(file, argumentRange)) {
            return argumentRange;
        }

        String text = file.getText();
        int startOffset = argumentRange.getStartOffset();
        int endOffset = argumentRange.getEndOffset();
        int after = skipWhitespaceForward(text, endOffset);
        if (after < text.length() && text.charAt(after) == ',') {
            return TextRange.create(startOffset, skipWhitespaceForward(text, after + 1));
        }

        int before = skipWhitespaceBackward(text, startOffset);
        if (before > 0 && text.charAt(before - 1) == ',') {
            return TextRange.create(before - 1, endOffset);
        }

        return argumentRange;
    }

    @Nullable
    public static ImportReplacement computeOrganizedImportReplacement(@NotNull PsiFile file) {
        if (!isKteFile(file)) {
            return null;
        }

        ImportBlock importBlock = findTopLevelImportBlock(file);
        if (importBlock == null) {
            return null;
        }

        Set<String> distinctImports = new LinkedHashSet<>(importBlock.imports());
        List<String> sortedImports = new ArrayList<>(distinctImports);
        sortedImports.sort(Comparator.naturalOrder());
        String optimizedText = String.join("\n", sortedImports) + "\n";
        String currentText = importBlock.range().substring(file.getText());
        if (currentText.equals(optimizedText)) {
            return null;
        }

        return new ImportReplacement(importBlock.range(), optimizedText);
    }
    
    /**
     * Organizes imports by applying the configured import ordering and formatting rules.
     * Does not remove unused imports.
     */
    public static boolean organizeImports(@NotNull PsiFile file) {
        ImportReplacement replacement = computeOrganizedImportReplacement(file);
        if (replacement == null) {
            return false;
        }

        replace(file, replacement.range(), replacement.newText());
        return true;
    }
    
    
    /**
     * Optimizes imports by removing unused imports and organizing the remaining imports.
     */
    public static void optimizeImports(@NotNull PsiFile file, @NotNull List<TextRange> ranges) {
        ranges.stream()
                .sorted(Comparator.comparing(TextRange::getStartOffset))
                .toList()
                .reversed()
                .forEach(range -> removeImport(file, range));
        organizeImports(file);
    }
    
    /**
     * Adds the specified import and organizes the imports afterward.
     */
    public static boolean addImport(@NotNull PsiFile file, @NotNull String qualifiedName) {
        if (!isKteFile(file) || hasImport(file, qualifiedName)) {
            return false;
        }

        ImportBlock importBlock = findLeadingImportBlock(file);
        int offset = importBlock == null ? 0 : importBlock.range().getEndOffset();
        insert(file, offset, "@import " + qualifiedName + "\n");
        organizeImports(file);
        return true;
    }

    @Nullable
    private static Document document(@NotNull PsiFile file) {
        // ModCommand edits a non-physical copy that PsiDocumentManager may not track.
        return file.getViewProvider().getDocument();
    }

    @Nullable
    private static ImportBlock findTopLevelImportBlock(@NotNull PsiFile file) {
        List<ImportEntry> entries = importEntries(file);
        if (entries.isEmpty() || !textBetween(file, 0, entries.get(0).lineRange().getStartOffset()).isBlank()) {
            return null;
        }

        ImportBlock block = contiguousLeadingImportBlock(file, entries);
        return block != null && block.imports().size() == entries.size() ? block : null;
    }

    @Nullable
    private static ImportBlock findLeadingImportBlock(@NotNull PsiFile file) {
        List<ImportEntry> entries = importEntries(file);
        if (entries.isEmpty() || !textBetween(file, 0, entries.get(0).lineRange().getStartOffset()).isBlank()) {
            return null;
        }

        return contiguousLeadingImportBlock(file, entries);
    }

    @Nullable
    private static ImportBlock contiguousLeadingImportBlock(@NotNull PsiFile file,
                                                           @NotNull List<ImportEntry> entries) {
        List<String> imports = new ArrayList<>();
        TextRange importRange = entries.get(0).lineRange();
        imports.add(entries.get(0).sourceText());

        for (int index = 1; index < entries.size(); index++) {
            ImportEntry previous = entries.get(index - 1);
            ImportEntry current = entries.get(index);
            if (!textBetween(file, previous.lineRange().getEndOffset(), current.lineRange().getStartOffset()).isEmpty()) {
                break;
            }

            imports.add(current.sourceText());
            importRange = TextRange.create(importRange.getStartOffset(), current.lineRange().getEndOffset());
        }

        return new ImportBlock(importRange, imports);
    }

    private static boolean hasImport(@NotNull PsiFile file, @NotNull String qualifiedName) {
        for (ImportEntry entry : importEntries(file)) {
            if (entry.qualifiedName().equals(qualifiedName)) {
                return true;
            }
        }

        return false;
    }

    @NotNull
    private static List<ImportEntry> importEntries(@NotNull PsiFile file) {
        Document document = document(file);
        if (document == null) {
            return List.of();
        }

        List<ImportEntry> result = new ArrayList<>();
        for (JtePsiImport importElement : PsiTreeUtil.findChildrenOfType(file, JtePsiImport.class)) {
            JtePsiJavaInjection injection = PsiTreeUtil.getChildOfType(importElement, JtePsiJavaInjection.class);
            if (injection == null) {
                continue;
            }

            String qualifiedName = injection.getText().trim();
            if (qualifiedName.isEmpty()) {
                continue;
            }

            result.add(new ImportEntry(
                    qualifiedName,
                    "@import " + qualifiedName,
                    importLineRange(document, importElement.getTextRange())
            ));
        }

        result.sort(Comparator.comparingInt(entry -> entry.lineRange().getStartOffset()));
        return result;
    }

    @NotNull
    private static String textBetween(@NotNull PsiFile file, int startOffset, int endOffset) {
        return file.getText().substring(startOffset, endOffset);
    }

    @NotNull
    private static TextRange importLineRange(@NotNull Document document, @NotNull TextRange range) {
        int line = document.getLineNumber(range.getStartOffset());
        int startOffset = document.getLineStartOffset(line);
        int endOffset = line < document.getLineCount() - 1
                ? document.getLineStartOffset(line + 1)
                : document.getLineEndOffset(line);
        return TextRange.create(startOffset, endOffset);
    }

    @NotNull
    private static TextRange lineRange(@NotNull Document document, @NotNull TextRange range) {
        int line = document.getLineNumber(range.getStartOffset());
        int startOffset = document.getLineStartOffset(line);
        int endOffset;
        if (line < document.getLineCount() - 1) {
            endOffset = document.getLineStartOffset(line + 1);
        } else {
            endOffset = document.getLineEndOffset(line);
            if (startOffset > 0) {
                int previousLine = line - 1;
                startOffset = previousLine >= 0 ? document.getLineEndOffset(previousLine) : startOffset;
            }
        }
        return TextRange.create(startOffset, endOffset);
    }

    private static int skipWhitespaceForward(@NotNull String text, int offset) {
        int result = offset;
        while (result < text.length() && Character.isWhitespace(text.charAt(result))) {
            result++;
        }
        return result;
    }

    private static int skipWhitespaceBackward(@NotNull String text, int offset) {
        int result = offset;
        while (result > 0 && Character.isWhitespace(text.charAt(result - 1))) {
            result--;
        }
        return result;
    }

    public record ImportReplacement(@NotNull TextRange range, @NotNull String newText) {
    }

    private record ImportEntry(@NotNull String qualifiedName,
                               @NotNull String sourceText,
                               @NotNull TextRange lineRange) {
    }

    private record ImportBlock(@NotNull TextRange range, @NotNull List<String> imports) {
    }
}
