package org.jusecase.jte.intellij.language.completion;

import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

import com.intellij.lang.injection.InjectedLanguageManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;

import java.util.List;

public class KteInjectedKotlinCompletionScopeTest extends KtePluginFixtureSupport {
    public void testFunctionInsertionDoesNotLeaveAnInjectedFragment() {
        myFixture.addFileToProject("src/com/example/Page.kt", "package com.example\nclass Page { fun title() = \"Hi\" }");
        PsiFile configuredFile = myFixture.configureByText("page.kte", """
                @param page: com.example.Page
                ${page.tit<caret>}
                """);
        chooseCompletion("title");
        myFixture.checkResult("""
                @param page: com.example.Page
                ${page.title()<caret>}
                """);
        assertNoInjectedElementAtCaret(configuredFile);
    }

    public void testKteExpressionDoesNotCreateInjectedKotlinFileOutsideCompletion() {
        addProfileClassWithKotlinProperties();

        PsiFile configuredFile = myFixture.configureByText("profile.kte", """
                @import com.example.Profile
                @param profile: Profile
                ${profile.<caret>}
                """);

        assertNoInjectedElementAtCaret(configuredFile);
        assertDoesNotContainImportDirectiveCodeFragmentError();
    }

    public void testKteImportDoesNotCreateInjectedKotlinFileOutsideCompletion() {
        PsiFile configuredFile = myFixture.configureByText("imports.kte", """
                @import com.example.Profile<caret>
                """);

        assertNoInjectedElementAtCaret(configuredFile);
        assertDoesNotContainImportDirectiveCodeFragmentError();
    }

    public void testKteParamDoesNotCreateInjectedKotlinFileOutsideCompletion() {
        PsiFile configuredFile = myFixture.configureByText("params.kte", """
                @import com.example.Profile
                @param profile: Profile<caret>
                """);

        assertNoInjectedElementAtCaret(configuredFile);
        assertDoesNotContainImportDirectiveCodeFragmentError();
    }

    private void assertNoInjectedElementAtCaret(PsiFile configuredFile) {
        InjectedLanguageManager manager = InjectedLanguageManager.getInstance(getProject());
        PsiElement injectedElement = manager.findInjectedElementAt(configuredFile, myFixture.getCaretOffset());

        assertNull(injectedElement);
    }

    private void assertDoesNotContainImportDirectiveCodeFragmentError() {
        List<String> descriptions = errorDescriptions();
        assertFalse(
                "Did not expect Kotlin code-fragment import/package errors in " + descriptions,
                descriptions.stream().anyMatch(description ->
                        description.contains("Package directive and imports are forbidden in code fragments"))
        );
    }
}
