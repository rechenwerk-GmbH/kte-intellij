package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jusecase.jte.intellij.language.psi.JtePsiBlock;
import org.jusecase.jte.intellij.language.psi.JtePsiContent;
import org.jusecase.jte.intellij.language.psi.JtePsiElseIf;
import org.jusecase.jte.intellij.language.psi.JtePsiFor;
import org.jusecase.jte.intellij.language.psi.JtePsiIf;
import org.jusecase.jte.intellij.language.psi.JtePsiJavaInjection;
import org.jusecase.jte.intellij.language.psi.JtePsiOutput;
import org.jusecase.jte.intellij.language.psi.JtePsiStatement;
import org.jusecase.jte.intellij.language.psi.JtePsiTemplate;
import org.jusecase.jte.intellij.language.psi.KtePsiJavaContent;
import org.jusecase.jte.intellij.language.template.KteKotlinImportResolver;
import org.jusecase.jte.intellij.language.template.KteKotlinTypeText;
import org.jusecase.jte.intellij.language.template.KteTemplateCallArguments;
import org.jusecase.jte.intellij.language.template.KteTemplateSourceFacts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

record KteKotlinFragmentContext(@NotNull Map<String, String> parameters,
                                @NotNull String importPrefix,
                                @NotNull List<KteKotlinFragmentPlace> places) {
    KteKotlinFragmentContext {
        parameters = Collections.unmodifiableMap(new LinkedHashMap<>(parameters));
        places = List.copyOf(places);
    }

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    @NotNull
    static KteKotlinFragmentContext from(@NotNull KtePsiJavaContent host) {
        KteTemplateSourceFacts facts = KteTemplateSourceFacts.from(host.getContainingFile());
        if (facts == null) {
            throw new IllegalStateException("KTE completion host has no source facts");
        }
        return new KteKotlinFragmentContext(
                parameters(facts),
                importPrefix(facts),
                places(host)
        );
    }

    @NotNull
    Scaffolding scaffolding(@NotNull KteKotlinFragmentPlace place) {
        StringBuilder result = new StringBuilder();
        result.append(importPrefix)
                .append("@Suppress(\"unused\", \"UNUSED_PARAMETER\")\n")
                .append("fun __jte_render() {\n");
        appendLocalVariables(result);
        int depth = appendScope(result, place.injection());
        result.append(place.prefix());
        return new Scaffolding(result.toString(), place.suffix() + "}\n".repeat(depth + 1));
    }

    record Scaffolding(@NotNull String prefix, @NotNull String suffix) {
    }

    @NotNull
    private static Map<String, String> parameters(@NotNull KteTemplateSourceFacts facts) {
        Map<String, String> result = new LinkedHashMap<>();
        KteKotlinImportResolver importResolver = new KteKotlinImportResolver(facts.file());
        for (var parameter : facts.signature().parameters()) {
            result.put(parameter.name(), qualifyType(parameter.typeText(), importResolver));
        }
        return result;
    }

    @NotNull
    private static String importPrefix(@NotNull KteTemplateSourceFacts facts) {
        StringBuilder result = new StringBuilder();
        Set<String> declaredNames = new HashSet<>();
        KteKotlinImportResolver importResolver = new KteKotlinImportResolver(facts.file());
        for (var directive : facts.imports()) {
            KteKotlinImportResolver.ImportInfo importInfo = directive.info();
            if (importInfo.star() || !IDENTIFIER.matcher(importInfo.visibleName()).matches() ||
                    !declaredNames.add(importInfo.visibleName())) {
                continue;
            }

            PsiClass psiClass = importResolver.resolveClass(importInfo.visibleName());
            if (psiClass != null && psiClass.getQualifiedName() != null) {
                result.append("typealias ")
                        .append(importInfo.visibleName())
                        .append(" = ")
                        .append(psiClass.getQualifiedName())
                        .append('\n');
            }
        }
        return result.toString();
    }

    @NotNull
    private static String qualifyType(@NotNull String type, @NotNull KteKotlinImportResolver importResolver) {
        return KteKotlinTypeText.rewriteReferences(type,
                reference -> qualifyTypeReference(reference, importResolver));
    }

    @NotNull
    private static String qualifyTypeReference(@NotNull String typeName, @NotNull KteKotlinImportResolver importResolver) {
        if (KteKotlinTypeText.isTypeKeyword(typeName)) {
            return typeName;
        }

        int separator = typeName.indexOf('.');
        if (separator < 0 && KteKotlinTypeText.isKnownTypeName(typeName)) {
            return typeName;
        }
        String rootName = separator < 0 ? typeName : typeName.substring(0, separator);
        PsiClass psiClass = importResolver.resolveClass(rootName);
        String qualifiedName = psiClass == null ? null : psiClass.getQualifiedName();
        return qualifiedName == null ? typeName : qualifiedName + typeName.substring(rootName.length());
    }

    @NotNull
    private static List<KteKotlinFragmentPlace> places(@NotNull KtePsiJavaContent host) {
        List<KteKotlinFragmentPlace> result = new ArrayList<>();
        int hostStartOffset = host.getTextRange().getStartOffset();
        for (JtePsiJavaInjection injection : PsiTreeUtil.findChildrenOfType(host, JtePsiJavaInjection.class)) {
            if (injection.getParent() instanceof JtePsiTemplate template && injection.textContains(',')) {
                // The lexer can put multiple positional arguments in one injection. Only a single
                // value is a valid standalone Kotlin expression at the completion site.
                for (var argument : KteTemplateCallArguments.parse(template)) {
                    TextRange value = argument.valueRange();
                    if (value != null && injection.getTextRange().contains(value)) {
                        result.add(new KteKotlinFragmentPlace(injection, "", "\n", value.shiftLeft(hostStartOffset)));
                    }
                }
                continue;
            }
            KteKotlinFragmentPlace place = place(hostStartOffset, injection);
            if (place != null) {
                result.add(place);
            }
        }
        return result;
    }

    @Nullable
    private static KteKotlinFragmentPlace place(int hostStartOffset, @NotNull JtePsiJavaInjection injection) {
        TextRange range = injection.getTextRange().shiftLeft(hostStartOffset);
        PsiElement parent = injection.getParent();
        if (parent instanceof JtePsiIf) {
            return new KteKotlinFragmentPlace(injection, "if (", ") {\n}\n", range);
        }
        if (parent instanceof JtePsiElseIf) {
            return new KteKotlinFragmentPlace(injection, "if (true) {\n} else if (", ") {\n}\n", range);
        }
        if (parent instanceof JtePsiFor) {
            return new KteKotlinFragmentPlace(injection, "for (", ") {\n}\n", range);
        }
        if (parent instanceof JtePsiOutput || parent instanceof JtePsiStatement || parent instanceof JtePsiTemplate) {
            return new KteKotlinFragmentPlace(injection, "", "\n", range);
        }

        return null;
    }

    private void appendLocalVariables(@NotNull StringBuilder result) {
        for (Map.Entry<String, String> parameter : parameters.entrySet()) {
            result.append("val ")
                    .append(parameter.getKey())
                    .append(" = null as ")
                    .append(parameter.getValue())
                    .append('\n');
        }
    }

    // Each branch and inline content argument has its own block. Walk the path to the
    // caret from outside in, so locals are visible before any loop that uses them.
    private static int appendScope(StringBuilder result, PsiElement child) {
        PsiElement parent = child.getParent();
        int depth = parent instanceof KtePsiJavaContent ? 0 : appendScope(result, parent);
        if (parent instanceof JtePsiBlock || parent instanceof KtePsiJavaContent) {
            appendPreviousStatements(result, child);
        } else if (child instanceof JtePsiBlock block) {
            String opening = blockOpening(block);
            if (opening != null) {
                result.append(opening).append('\n');
                depth++;
            }
        }
        return depth;
    }

    private static void appendPreviousStatements(StringBuilder result, PsiElement child) {
        for (PsiElement sibling = child.getParent().getFirstChild(); sibling != child; sibling = sibling.getNextSibling()) {
            if (sibling instanceof JtePsiStatement statement) {
                var code = PsiTreeUtil.getChildOfType(statement, JtePsiJavaInjection.class);
                if (code != null) {
                    result.append(code.getText().strip()).append('\n');
                }
            }
        }
    }

    @Nullable
    private static String blockOpening(JtePsiBlock block) {
        PsiElement parent = block.getParent();
        // The loop binding only exists in its first block, never in @else.
        if (parent instanceof JtePsiFor && block == PsiTreeUtil.getChildOfType(parent, JtePsiBlock.class)) {
            var header = PsiTreeUtil.getChildOfType(parent, JtePsiJavaInjection.class);
            return header == null ? null : "for (" + header.getText() + ") {";
        }
        // Inline content can split a Kotlin lambda. Keep its opening so Kotlin infers the parameter type.
        if (parent instanceof JtePsiContent &&
                PsiTreeUtil.skipWhitespacesBackward(parent) instanceof JtePsiJavaInjection before) {
            String prefix = before.getText().stripTrailing();
            if (prefix.endsWith("->") || prefix.endsWith("{")) {
                return prefix;
            }
        }
        return null;
    }
}
