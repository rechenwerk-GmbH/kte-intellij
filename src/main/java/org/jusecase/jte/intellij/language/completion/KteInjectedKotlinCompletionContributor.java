package org.jusecase.jte.intellij.language.completion;

import com.intellij.codeInsight.completion.CompletionContributor;
import com.intellij.codeInsight.completion.CompletionParameters;
import com.intellij.codeInsight.completion.CompletionProvider;
import com.intellij.codeInsight.completion.CompletionResultSet;
import com.intellij.codeInsight.completion.CompletionType;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.ProcessingContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression;
import org.jetbrains.kotlin.psi.KtCodeFragment;
import org.jusecase.jte.intellij.language.kotlin.KteKotlinAnalysisContextService;
import org.jusecase.jte.intellij.language.kotlin.KteKotlinFunctionInsertion;
import org.jusecase.jte.intellij.language.template.KteKotlinImportResolver;
import org.jusecase.jte.intellij.language.template.KteKotlinImportResolver.ImportInfo;

import java.util.List;
import java.util.stream.Collectors;

import static com.intellij.patterns.PlatformPatterns.psiElement;

public final class KteInjectedKotlinCompletionContributor extends CompletionContributor {
    public KteInjectedKotlinCompletionContributor() {
        extend(CompletionType.BASIC, psiElement(), new KteInjectedKotlinCompletionProvider());
    }

    private static final class KteInjectedKotlinCompletionProvider extends CompletionProvider<CompletionParameters> {
        private final KteKotlinCompletionSupplement completionSupplement = new KteKotlinCompletionSupplement();

        @Override
        protected void addCompletions(@NotNull CompletionParameters parameters,
                                      @NotNull ProcessingContext context,
                                      @NotNull CompletionResultSet result) {
            KteCompletionHostContext hostContext = KteCompletionHostContext.fromInjectedKotlinCompletion(parameters);
            if (hostContext == null) {
                return;
            }

            if (KteTemplateParamCompletionProvider.addCompletions(
                    hostContext.hostElement(),
                    hostContext.hostOffset(),
                    result
            )) {
                result.stopHere();
                return;
            }

            var template = hostContext.kteFile();
            if (parameters.getOriginalFile() instanceof KtCodeFragment original) {
                KteKotlinAnalysisContextService.getInstance(template.getProject())
                        .configureCompletionFragment(template, original);
            }
            var imports = new KteKotlinImportResolver(template).imports();
            var kotlin = onFragmentCopy(parameters, imports);
            var reference = PsiTreeUtil.getParentOfType(kotlin.getPosition(), KtCallableReferenceExpression.class);
            boolean callableReference = reference != null && reference.getCallableReference() == kotlin.getPosition().getParent();
            var completions = callableReference ? null :
                    completionSupplement.expressionCompletions(template, hostContext.hostOffset());
            KteCompletionLookupPolicy.runVisibleContributors(kotlin, result, completionResult -> {
                if (completions == null) {
                    // Preserve ::name even when a same-named top-level function is importable.
                    result.passResult(completionResult);
                } else if (completions.acceptNative(completionResult.getLookupElement())) {
                    result.passResult(KteKotlinFunctionInsertion.wrap(completionResult));
                }
            });

            if (completions != null) {
                completions.addRemaining(result);
            }
            result.stopHere();
        }

        // K2 analyzes a completion copy. For injected Kotlin the platform can pass the
        // original fragment as the position file, which K2 rejects during copy analysis.
        private static CompletionParameters onFragmentCopy(CompletionParameters parameters, List<ImportInfo> imports) {
            var position = parameters.getPosition();
            if (!(position.getContainingFile() instanceof KtCodeFragment fragment)) {
                return parameters;
            }
            if (fragment == parameters.getOriginalFile() && fragment.getOriginalFile() == fragment) {
                fragment = (KtCodeFragment) fragment.copy();
                parameters = parameters.withPosition(PsiTreeUtil.findSameElementInCopy(position, fragment), parameters.getOffset());
            }
            // Import metadata lets K2 resolve extensions and aliases. Only a non-physical
            // copy can accept it without editing the host document.
            if (!imports.isEmpty() && !fragment.getViewProvider().isEventSystemEnabled()) {
                fragment.addImportsFromString(imports.stream().map(ImportInfo::text)
                        .collect(Collectors.joining(KtCodeFragment.IMPORT_SEPARATOR)));
            }
            return parameters;
        }
    }
}
