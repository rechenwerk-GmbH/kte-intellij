package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.codeInsight.completion.CompletionResult;
import com.intellij.codeInsight.completion.InsertionContext;
import com.intellij.codeInsight.completion.OffsetsInFile;
import com.intellij.codeInsight.lookup.LookupElement;
import com.intellij.codeInsight.lookup.LookupElementDecorator;
import com.intellij.injected.editor.EditorWindow;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.impl.source.tree.injected.InjectedLanguageUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.kotlin.psi.KtFile;
import org.jetbrains.kotlin.psi.KtNamedFunction;

public final class KteKotlinFunctionInsertion {
    private static final Key<Boolean> INSERTING = Key.create("kte.kotlin.inserting");

    private KteKotlinFunctionInsertion() {
    }

    public static @NotNull CompletionResult wrap(@NotNull CompletionResult result) {
        var lookup = result.getLookupElement();
        if (!(lookup.getPsiElement() instanceof KtNamedFunction function) ||
                function.isTopLevel() && function.getReceiverTypeReference() == null) {
            return result;
        }
        return result.withLookupElement(LookupElementDecorator.withDelegateInsertHandler(
                lookup, KteKotlinFunctionInsertion::insert));
    }

    static boolean isInserting(@NotNull PsiElement element) {
        return element.getContainingFile().getUserData(INSERTING) != null;
    }

    private static void insert(InsertionContext host, LookupElement item) {
        var file = host.getFile();
        if (file instanceof KtFile || !(item.getPsiElement() instanceof KtNamedFunction function)) {
            item.handleInsert(host);
            return;
        }
        host.commitDocument();
        // The completion session can end before handleInsert. Reopen the injection only
        // for this edit so Kotlin sees a KtFile and offsets in its own document.
        Boolean previous = file.getUserData(INSERTING);
        file.putUserData(INSERTING, true);
        try {
            var offsets = new OffsetsInFile(file, host.getOffsetMap()).toInjectedIfAny(host.getStartOffset());
            if (!(offsets.getFile() instanceof KtFile fragment) ||
                    !(InjectedLanguageUtil.getInjectedEditorForInjectedFile(host.getEditor(), fragment) instanceof EditorWindow editor)) {
                item.handleInsert(host);
                return;
            }
            var context = new InsertionContext(offsets.getOffsets(), host.getCompletionChar(), host.getElements(),
                    fragment, editor, host.shouldAddCompletionChar());
            int start = host.getTailOffset();
            int length = host.getDocument().getTextLength();
            boolean hasParameters = !function.getValueParameters().isEmpty();
            item.handleInsert(context);
            restoreCaret(host, start, host.getDocument().getTextLength() - length, hasParameters);
            host.setTailOffset(editor.getDocument().injectedToHost(context.getTailOffset()));
            host.setAddCompletionChar(context.shouldAddCompletionChar());
            host.setLaterRunnable(context.getLaterRunnable());
        } finally {
            file.putUserData(INSERTING, previous);
        }
    }

    // On 263 Kotlin can re-read a stale injected character sequence after inserting the
    // delimiters. Only move a stranded caret, and never insert or replace text here.
    private static void restoreCaret(InsertionContext host, int start, int added, boolean hasParameters) {
        var caret = host.getEditor().getCaretModel();
        if (caret.getOffset() != start || added <= 0 || start + added > host.getDocument().getTextLength()) {
            return;
        }
        String inserted = host.getDocument().getText(TextRange.from(start, added));
        if ("()".equals(inserted)) {
            boolean inside = switch (host.getCompletionChar()) {
                case '(' -> true;
                case '.', ',', '=' -> false;
                default -> hasParameters;
            };
            caret.moveToOffset(start + (inside ? 1 : 2));
        } else if (" {  }".equals(inserted)) {
            caret.moveToOffset(start + 3);
        }
    }
}
