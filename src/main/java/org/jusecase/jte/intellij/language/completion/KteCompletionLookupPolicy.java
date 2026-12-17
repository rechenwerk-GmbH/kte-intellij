package org.jusecase.jte.intellij.language.completion;

import com.intellij.codeInsight.completion.CompletionInitializationContext;
import com.intellij.codeInsight.completion.CompletionParameters;
import com.intellij.codeInsight.completion.CompletionResult;
import com.intellij.codeInsight.completion.CompletionResultSet;
import com.intellij.codeInsight.lookup.LookupElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.kotlin.analysis.api.scopes.KaScope;
import org.jetbrains.kotlin.name.FqName;
import org.jetbrains.kotlin.name.Name;
import org.jetbrains.kotlin.psi.KtCallableDeclaration;
import org.jetbrains.kotlin.psi.KtCodeFragment;
import org.jetbrains.kotlin.psi.KtFile;
import org.jetbrains.kotlin.psi.KtParameter;
import org.jetbrains.kotlin.psi.KtVariableDeclaration;
import org.jusecase.jte.intellij.language.kotlin.KteKotlinAnalysisContextService;
import org.jusecase.jte.intellij.language.psi.JtePsiJavaInjection;
import org.jusecase.jte.intellij.language.psi.JtePsiStatement;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class KteCompletionLookupPolicy {
    private static final Pattern GENERATED_COMPONENT_FUNCTION = Pattern.compile("component\\d+");
    private static final Pattern LOCAL_DECLARATION =
            Pattern.compile("\\b(?:val|var)\\s+([A-Za-z_][A-Za-z0-9_]*)");

    private KteCompletionLookupPolicy() {
    }

    // Stream ordinary members immediately. K2 can also suggest extensions that require
    // a new import, which its insertion handler cannot write into the fragment prefix.
    static void runVisibleContributors(@NotNull CompletionParameters parameters,
                                       @NotNull CompletionResultSet result,
                                       @NotNull Consumer<CompletionResult> accept) {
        var extensions = new ArrayList<Extension>();
        result.runRemainingContributors(parameters, candidate -> {
            var lookup = candidate.getLookupElement();
            if (isGenerated(lookup)) {
                return;
            }
            var fqName = lookup.getPsiElement() instanceof KtCallableDeclaration declaration &&
                    declaration.getReceiverTypeReference() != null ? declaration.getFqName() : null;
            if (fqName != null) {
                extensions.add(new Extension(lookup.getLookupString(), fqName, candidate));
            } else {
                accept.accept(candidate);
            }
        });
        if (extensions.isEmpty() || !(parameters.getPosition().getContainingFile() instanceof KtFile file)) {
            return;
        }

        // Resolve each visible name once, including aliases. Match the original qualified
        // name so an import from one package cannot admit an overload from another.
        KteKotlinAnalysisContextService.analyze(file, session -> {
            var scope = session.compositeScope(session.getImportingScopeContext(file), kind -> true);
            var imports = new HashMap<String, Set<FqName>>();
            for (var extension : extensions) {
                var targets = imports.computeIfAbsent(extension.name(), name -> importedCallables(scope, name));
                if (targets.contains(extension.fqName())) {
                    accept.accept(extension.result());
                }
            }
        });
    }

    private static Set<FqName> importedCallables(KaScope scope, String name) {
        var names = new HashSet<FqName>();
        scope.callables(Name.identifier(name)).iterator().forEachRemaining(symbol -> {
            var id = symbol.getCallableId();
            if (id != null) {
                names.add(id.asSingleFqName());
            }
        });
        return names;
    }

    private record Extension(String name, FqName fqName, CompletionResult result) {}

    private static boolean isGenerated(@NotNull LookupElement element) {
        for (String name : element.getAllLookupStrings()) {
            if (isGeneratedComponentFunction(name) || KteCompletionGeneratedLookupNames.isGeneratedLookup(name)) {
                return true;
            }
        }
        return false;
    }

    // K2 exposes template parameters and locals as properties, and loop and lambda bindings
    // as parameters. An import with the same name must not replace their insertion handlers.
    static boolean isScopedValue(@NotNull LookupElement element) {
        var declaration = element.getPsiElement();
        return (declaration instanceof KtParameter || declaration instanceof KtVariableDeclaration) &&
                declaration.getContainingFile() instanceof KtCodeFragment;
    }

    static boolean isGeneratedComponentFunction(@NotNull String lookupString) {
        return GENERATED_COMPONENT_FUNCTION.matcher(lookupString).matches();
    }

    @NotNull
    static Set<String> futureLocalNames(@NotNull PsiFile kteFile, int hostOffset) {
        Set<String> result = new HashSet<>();
        for (JtePsiStatement statement : PsiTreeUtil.findChildrenOfType(kteFile, JtePsiStatement.class)) {
            JtePsiJavaInjection injection = PsiTreeUtil.getChildOfType(statement, JtePsiJavaInjection.class);
            if (injection == null || injection.getTextRange().getStartOffset() <= hostOffset) {
                continue;
            }

            Matcher matcher = LOCAL_DECLARATION.matcher(injection.getText());
            if (matcher.find()) {
                result.add(matcher.group(1));
            }
        }
        return result;
    }

    @NotNull
    static String completionIdentifierPrefix(@NotNull String text, int offset) {
        return identifierPrefix(text, offset)
                .replace(CompletionInitializationContext.DUMMY_IDENTIFIER_TRIMMED, "");
    }

    @NotNull
    static String identifierPrefix(@NotNull String text, int offset) {
        int safeOffset = Math.clamp(offset, 0, text.length());
        int start = identifierStart(text, safeOffset);
        return text.substring(start, safeOffset);
    }

    static int identifierStart(@NotNull CharSequence text, int offset) {
        int index = Math.clamp(offset, 0, text.length());
        while (index > 0 && Character.isJavaIdentifierPart(text.charAt(index - 1))) {
            index--;
        }
        return index;
    }
}
