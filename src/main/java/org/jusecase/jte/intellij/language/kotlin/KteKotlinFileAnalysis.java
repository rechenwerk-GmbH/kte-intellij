package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiReference;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.analysis.api.components.KaDiagnosticCheckerFilter;
import org.jetbrains.kotlin.analysis.api.diagnostics.KaDiagnosticWithPsi;
import org.jetbrains.kotlin.analysis.api.diagnostics.KaSeverity;
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol;
import org.jetbrains.kotlin.idea.base.codeInsight.KotlinOptimizeImportsFacility;
import org.jetbrains.kotlin.idea.references.KtReference;
import org.jetbrains.kotlin.psi.KtCallExpression;
import org.jetbrains.kotlin.psi.KtClassOrObject;
import org.jetbrains.kotlin.psi.KtFile;
import org.jetbrains.kotlin.psi.KtImportDirective;
import org.jetbrains.kotlin.psi.KtNameReferenceExpression;
import org.jetbrains.kotlin.psi.KtNamedFunction;
import org.jetbrains.kotlin.psi.KtParameter;
import org.jetbrains.kotlin.psi.KtProperty;
import org.jusecase.jte.intellij.language.psi.JtePsiImport;
import org.jusecase.jte.intellij.language.psi.JtePsiParam;
import org.jusecase.jte.intellij.language.psi.KtePsiParamName;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Kotlin diagnostics, semantic colors and unused imports mapped back to the template. */
public final class KteKotlinFileAnalysis {
    private static final Logger LOG = Logger.getInstance(KteKotlinFileAnalysis.class);
    private static final Set<String> TEMPLATE_ARGUMENT_FACTORIES = Set.of(
            "NO_VALUE_FOR_PARAMETER", "ARGUMENT_PASSED_TWICE"
    );

    @NotNull
    Result collect(@NotNull PsiFile templateFile) {
        KteKotlinModelService.Model model = KteKotlinModelService.getInstance(templateFile.getProject())
                .getModel(templateFile);
        KteKotlinProjection projection = model.projection();
        KtFile ktFile = model.ktFile();
        Set<Diagnostic> diagnostics = new LinkedHashSet<>();
        for (PsiErrorElement error : PsiTreeUtil.findChildrenOfType(ktFile, PsiErrorElement.class)) {
            TextRange sourceRange = projection.mapKotlinErrorRangeToTemplate(error.getTextRange());
            if (sourceRange != null) {
                diagnostics.add(new Diagnostic(HighlightSeverity.ERROR,
                        "Kotlin syntax error: " + error.getErrorDescription(), sourceRange, "SYNTAX"));
            }
        }

        List<SemanticHighlight> highlights = new ArrayList<>();
        Set<PsiElement> usedTargets = new java.util.HashSet<>();
        
        KteKotlinAnalysisContextService.analyze(ktFile, session -> {
            for (KaDiagnosticWithPsi<?> diagnostic : session.collectDiagnostics(
                    ktFile, KaDiagnosticCheckerFilter.EXTENDED_AND_COMMON_CHECKERS)) {
                if (isSourceOwnedDiagnostic(diagnostic, projection)) {
                    continue;
                }
                for (TextRange range : diagnostic.getTextRanges()) {
                    TextRange fileRange = toFileRange(diagnostic.getPsi(), range);
                    TextRange sourceRange = fileRange == null ? null : projection.mapKotlinErrorRangeToTemplate(fileRange);
                    if (sourceRange != null) {
                        diagnostics.add(new Diagnostic(severity(diagnostic.getSeverity()),
                                diagnostic.getDefaultMessage(), sourceRange, diagnostic.getFactoryName()));
                    }
                }
            }

            for (KtNameReferenceExpression expression : PsiTreeUtil.findChildrenOfType(
                    ktFile, KtNameReferenceExpression.class)) {
                TextRange sourceRange = projection.mapKotlinRangeToTemplate(expression.getTextRange());
                if (sourceRange == null || isImportRange(projection, expression.getTextRange())) {
                    continue;
                }
                for (PsiReference reference : expression.getReferences()) {
                    if (!(reference instanceof KtReference ktReference)) {
                        continue;
                    }
                    Collection<KaSymbol> symbols = session.resolveToSymbols(ktReference);
                    for (KaSymbol symbol : symbols) {
                        PsiElement targetPsi = symbol.getPsi();
                        if (targetPsi != null) {
                            usedTargets.add(targetPsi);
                        }
                        TextAttributesKey key = colorFor(symbol.getPsi());
                        if (key != null) {
                            highlights.add(new SemanticHighlight(sourceRange, key));
                            break;
                        }
                    }
                    if (!symbols.isEmpty()) {
                        break;
                    }
                }
            }
        });
        
        collectUnusedParameters(templateFile, projection, ktFile,usedTargets, diagnostics);
        collectDeclarationHighlights(projection, ktFile, highlights);
        collectUnusedImports(templateFile, projection, ktFile, diagnostics);
        return new Result(List.copyOf(diagnostics), List.copyOf(new LinkedHashSet<>(highlights)), false);
    }

    @NotNull
    Result collectForEditor(@NotNull PsiFile templateFile) {
        try {
            return collect(templateFile);
        } catch (ProcessCanceledException exception) {
            throw exception;
        } catch (RuntimeException | LinkageError exception) {
            LOG.warn("Unable to analyze KTE Kotlin model", exception);
            return new Result(List.of(), List.of(), true);
        }
    }

    private static boolean isSourceOwnedDiagnostic(@NotNull KaDiagnosticWithPsi<?> diagnostic,
                                                   @NotNull KteKotlinProjection projection) {
        if ("UNUSED_IMPORT".equals(diagnostic.getFactoryName())) {
            return true;
        }
        if (!TEMPLATE_ARGUMENT_FACTORIES.contains(diagnostic.getFactoryName())) {
            return false;
        }

        KtCallExpression call = PsiTreeUtil.getParentOfType(diagnostic.getPsi(), KtCallExpression.class, false);
        return call != null && call.getCalleeExpression() != null &&
                call.getCalleeExpression().getText().startsWith(KteKotlinProjectionBuilder.TEMPLATE_CALL_PREFIX) &&
                projection.mapKotlinRangeToTemplate(call.getCalleeExpression().getTextRange()) == null;
    }

    private void collectDeclarationHighlights(@NotNull KteKotlinProjection projection,
                                              @NotNull KtFile ktFile,
                                              @NotNull List<SemanticHighlight> highlights) {
        for (KtParameter parameter : PsiTreeUtil.findChildrenOfType(ktFile, KtParameter.class)) {
            addNameHighlight(projection, parameter.getNameIdentifier(), DefaultLanguageHighlighterColors.PARAMETER, highlights);
        }
        for (KtProperty property : PsiTreeUtil.findChildrenOfType(ktFile, KtProperty.class)) {
            addNameHighlight(projection, property.getNameIdentifier(), DefaultLanguageHighlighterColors.LOCAL_VARIABLE, highlights);
        }
    }

    private void addNameHighlight(@NotNull KteKotlinProjection projection,
                                  @Nullable PsiElement identifier,
                                  @NotNull TextAttributesKey key,
                                  @NotNull List<SemanticHighlight> highlights) {
        if (identifier == null) {
            return;
        }
        TextRange sourceRange = projection.mapKotlinRangeToTemplate(identifier.getTextRange());
        if (sourceRange != null) {
            highlights.add(new SemanticHighlight(sourceRange, key));
        }
    }

    @Nullable
    private static TextAttributesKey colorFor(@Nullable PsiElement target) {
        if (target instanceof PsiClass || target instanceof KtClassOrObject) {
            return DefaultLanguageHighlighterColors.CLASS_NAME;
        }
        if (target instanceof PsiMethod || target instanceof KtNamedFunction) {
            return DefaultLanguageHighlighterColors.FUNCTION_CALL;
        }
        if (target instanceof KtParameter parameter && parameter.hasValOrVar()) {
            return DefaultLanguageHighlighterColors.INSTANCE_FIELD;
        }
        if (target instanceof PsiParameter || target instanceof KtParameter) {
            return DefaultLanguageHighlighterColors.PARAMETER;
        }
        if (target instanceof PsiField) {
            return DefaultLanguageHighlighterColors.INSTANCE_FIELD;
        }
        if (target instanceof KtProperty property) {
            return property.isLocal() ? DefaultLanguageHighlighterColors.LOCAL_VARIABLE
                    : DefaultLanguageHighlighterColors.INSTANCE_FIELD;
        }
        return null;
    }

    private static boolean isImportRange(@NotNull KteKotlinProjection projection, @NotNull TextRange range) {
        for (KteKotlinSourceMapping mapping : projection.getMappings()) {
            if (mapping.getKind() == KteKotlinSourceMapping.Kind.IMPORT &&
                    mapping.getKotlinRange().contains(range)) {
                return true;
            }
        }
        return false;
    }

    private void collectUnusedImports(@NotNull PsiFile templateFile,
                                      @NotNull KteKotlinProjection projection,
                                      @NotNull KtFile ktFile,
                                      @NotNull Set<Diagnostic> diagnostics) {
        if (ktFile.getImportDirectives().stream().allMatch(KtImportDirective::isAllUnder)) {
            return;
        }
        // Kotlin accounts for implicit uses such as an imported plus in a + b.
        var imports = KotlinOptimizeImportsFacility.Companion.getInstance().analyzeImports(ktFile);
        if (imports == null) {
            return;
        }
        for (var directive : imports.getUnusedImports()) {
            var reference = directive.getImportedReference();
            if (reference == null || directive.isAllUnder() || !directive.isValidImport()) {
                continue;
            }
            TextRange range = projection.mapKotlinRangeToTemplate(reference.getTextRange());
            if (range == null) {
                continue;
            }
            var source = PsiTreeUtil.getParentOfType(templateFile.findElementAt(range.getStartOffset()), JtePsiImport.class);
            if (source == null || diagnostics.stream().anyMatch(d -> d.severity() == HighlightSeverity.ERROR &&
                    d.range().intersects(source.getTextRange()))) {
                continue;
            }
            diagnostics.add(new Diagnostic(HighlightSeverity.WARNING,
                    "Unused KTE import", source.getTextRange(), "UNUSED_IMPORT"));
        }
    }
    
    private void collectUnusedParameters(@NotNull PsiFile templateFile,
                                         @NotNull KteKotlinProjection projection,
                                         @NotNull KtFile ktFile,
                                         @NotNull Set<PsiElement> usedTargets,
                                         @NotNull Set<Diagnostic> diagnostics) {
        
        for (KtNamedFunction function : PsiTreeUtil.findChildrenOfType(ktFile, KtNamedFunction.class)) {
            if (!"render".equals(function.getName())) {
                continue;
            }
            for (KtParameter parameter : function.getValueParameters()) {
                PsiElement nameIdentifier = parameter.getNameIdentifier();
                if (nameIdentifier == null) {
                    continue;
                }
                TextRange range = projection.mapKotlinRangeToTemplate(nameIdentifier.getTextRange());
                if (range == null || usedTargets.contains(parameter)) {
                    continue;
                }
                var source = PsiTreeUtil.getParentOfType(templateFile.findElementAt(range.getStartOffset()), JtePsiParam.class);
                if (source == null || diagnostics.stream().anyMatch(
                        d -> d.severity() == HighlightSeverity.ERROR && d.range().intersects(source.getTextRange())
                )) {
                    continue;
                }
                diagnostics.add(new Diagnostic(
                        HighlightSeverity.WARNING,
                        "Unused @param",
                        range,
                        "UNUSED_PARAMETER"
                ));
            }
        }
    }

    @Nullable
    private static TextRange toFileRange(@NotNull PsiElement psi, @NotNull TextRange range) {
        TextRange psiRange = psi.getTextRange();
        if (psiRange == null) {
            return null;
        }
        if (psiRange.contains(range)) {
            return range;
        }
        if (range.getStartOffset() >= 0 && range.getEndOffset() <= psi.getTextLength()) {
            return range.shiftRight(psiRange.getStartOffset());
        }
        return null;
    }

    private static HighlightSeverity severity(@NotNull KaSeverity severity) {
        return switch (severity) {
            case ERROR -> HighlightSeverity.ERROR;
            case WARNING -> HighlightSeverity.WARNING;
            case INFO -> HighlightSeverity.INFORMATION;
        };
    }

    record Result(@NotNull List<Diagnostic> diagnostics,
                  @NotNull List<SemanticHighlight> highlights,
                  boolean analysisUnavailable) {
    }

    public record Diagnostic(@NotNull HighlightSeverity severity,
                             @NotNull String message,
                             @NotNull TextRange range,
                             @NotNull String factoryName) {
    }

    record SemanticHighlight(@NotNull TextRange range, @NotNull TextAttributesKey key) {
    }
}
