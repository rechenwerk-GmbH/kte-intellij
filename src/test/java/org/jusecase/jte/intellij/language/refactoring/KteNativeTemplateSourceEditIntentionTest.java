package org.jusecase.jte.intellij.language.refactoring;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.colors.CodeInsightColors;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;

import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

import java.util.List;

public class KteNativeTemplateSourceEditIntentionTest extends KtePluginFixtureSupport {
    public void testOrganizeImportsSortsAndDeduplicatesTopLevelImports() {
        addImportTargets();

        myFixture.configureByText("imports.kte", """
                @import com.example.Zed
                @import com.example.Alpha
                @import com.example.Zed

                @param title: String
                ${title}
                """);
        WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            KteNativeTemplateSourceEditUtil.organizeImports(myFixture.getFile());
        });

        assertEquals("""
                @import com.example.Alpha
                @import com.example.Zed

                @param title: String
                ${title}
                """, myFixture.getFile().getText());
    }

    public void testUnusedImportWarningOffersSourceRemoval() {
        myFixture.addFileToProject("src/com/example/Unused.kt", "package com.example\nclass Unused\n");
        myFixture.configureByText("unused.kte", """
                @import com.example.Unu<caret>sed
                @param title: String
                ${title}
                """);
        var warning = assertOneElement(myFixture.doHighlighting().stream()
                .filter(info -> "Unused KTE import".equals(info.getDescription())).toList());
        assertEquals(HighlightSeverity.WARNING, warning.getSeverity());
        assertSame(CodeInsightColors.NOT_USED_ELEMENT_ATTRIBUTES, warning.forcedTextAttributesKey);
        assertEquals("@import com.example.Unused",
                topLevelFileText().substring(warning.getStartOffset(), warning.getEndOffset()));

        myFixture.launchAction(singleIntention("Remove unused .kte import"));

        assertEquals("@param title: String\n${title}\n", topLevelFileText());
    }

    public void testRemovalCannotDeleteContentAtAnOldImportOffset() {
        assertStaleRemovalDoesNothing("<h1>Important template content</h1>\n@import com.example.Profile\n");
    }

    public void testRemovalCannotDeleteAReplacementImport() {
        assertStaleRemovalDoesNothing("@import com.example.Another\n");
    }

    public void testRemovalExpiresWhenTheImportBecomesUsed() {
        assertStaleRemovalDoesNothing("@import com.example.Profile\n@param item: Profile\n${item}\n");
    }

    public void testRemovalPreservesCommentBeforeImportOnSameLine() {
        addProfileClass();
        myFixture.configureByText("unused.kte", "<%-- Keep --%>@import com.example.Pro<caret>file\n");
        myFixture.launchAction(singleIntention("Remove unused .kte import"));
        assertEquals("<%-- Keep --%>\n", topLevelFileText());
    }

    private void assertStaleRemovalDoesNothing(String updated) {
        addProfileClass();
        var file = myFixture.configureByText("unused.kte", "@import com.example.Pro<caret>file\n");
        var action = singleIntention("Remove unused .kte import");
        var editor = myFixture.getEditor();
        WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            editor.getDocument().setText(updated);
            assertFalse(action.isAvailable(getProject(), editor, file));
            PsiDocumentManager.getInstance(getProject()).commitDocument(editor.getDocument());
        });

        boolean available = action.isAvailable(getProject(), editor, file);
        WriteCommandAction.runWriteCommandAction(getProject(), () -> action.invoke(getProject(), editor, file));
        assertEquals(updated, topLevelFileText());
        assertFalse(available);
    }

    public void testOptimizeImportsUnavailableForSeparatedImportBlocks() {
        addImportTargets();

        myFixture.configureByText("imports.kte", """
                @import com.example.Alpha

                @param title: String
                @import com.example.Zed
                ${title}
                """);

        List<IntentionAction> actions = myFixture.filterAvailableIntentions("Optimize .kte imports");

        assertTrue(actions.toString(), actions.isEmpty());
    }

    public void testInsertMissingAssignmentQuickFixAddsAssignmentAndMovesCaret() {
        addProfileClass();
        addTemplateRoot();
        addCardTemplate();

        myFixture.configureByText("profile.kte", """
                @import com.example.Profile
                @param profile: Profile
                @param title: String
                @template.components.card(profile = profile, <caret>title =, content = @`
                    ${profile.displayName}
                `)
                """);
        errorDescriptions();

        myFixture.launchAction(singleIntention("Insert missing parameter assignment"));

        assertTrue(myFixture.getFile().getText(), myFixture.getFile().getText().contains("title = , content"));
        assertEquals(myFixture.getFile().getText().indexOf("title = ") + "title = ".length(),
                myFixture.getEditor().getCaretModel().getOffset());
    }

    public void testRemoveDuplicateTemplateParameterQuickFixRemovesLaterArgument() {
        addProfileClass();
        addTemplateRoot();
        addCardTemplate();

        myFixture.configureByText("profile.kte", """
                @import com.example.Profile
                @param profile: Profile
                @param title: String
                @template.components.card(profile = profile, title = title, <caret>title = profile.displayName, content = @`
                    ${profile.displayName}
                `)
                """);
        errorDescriptions();

        myFixture.launchAction(singleIntention("Remove duplicate template parameter"));

        assertFalse(myFixture.getFile().getText(), myFixture.getFile().getText().contains("title = profile.displayName"));
        assertTrue(myFixture.getFile().getText(), myFixture.getFile().getText().contains("profile = profile, title = title, content = @`"));
    }

    public void testAddMissingTemplateParametersQuickFixAppendsPlaceholdersAndMovesCaret() {
        addProfileClass();
        addTemplateRoot();
        addManualCardTemplate();

        myFixture.configureByText("profile.kte", """
                @import com.example.Profile
                @param profile: Profile
                @template.components.card(<caret>)
                """);
        errorDescriptions();

        myFixture.launchAction(singleIntention("Add missing template parameters"));

        assertTrue(myFixture.getFile().getText(), myFixture.getFile().getText()
                .contains("@template.components.card(profile = , tags = )"));
        assertEquals(myFixture.getFile().getText().indexOf("profile = ") + "profile = ".length(),
                myFixture.getEditor().getCaretModel().getOffset());
    }

    private void addImportTargets() {
        myFixture.addFileToProject("src/com/example/Alpha.kt", """
                package com.example

                class Alpha
                """);
        myFixture.addFileToProject("src/com/example/Zed.kt", """
                package com.example

                class Zed
                """);
    }

    private IntentionAction singleIntention(String text) {
        List<IntentionAction> actions = myFixture.filterAvailableIntentions(text);
        assertEquals(actions.toString(), 1, actions.size());
        return actions.get(0);
    }
    
    
    public void testRemoveImportsAcceptsRangesInAnyOrderAndOrganizeTheRemaining() {
        myFixture.configureByText("imports.kte", """
            @import com.example.First
            @import dev.example.Person
            @import com.example.Last
            @import com.example.Used
            <p>Hello</p>
            """);
        
        TextRange firstImportRange = rangeOf("@import com.example.First");
        TextRange lastImportRange = rangeOf("@import com.example.Last");
        
        WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            KteNativeTemplateSourceEditUtil.optimizeImports(myFixture.getFile(), List.of(lastImportRange, firstImportRange));
        });
        
        assertEquals("""
            @import com.example.Used
            @import dev.example.Person
            <p>Hello</p>
            """, 
            myFixture.getFile().getText()
        );
    }
    
    public void testUnusedImportWarningOffersOptimizeImports() {
        myFixture.addFileToProject("src/com/example/Unused.kt", "package com.example\nclass Unused\n");
        myFixture.configureByText("unused.kte", """
                @import com.example.Unu<caret>sed
                @param title: String
                ${title}
                """);
        
        List<HighlightInfo> highlightInfos = myFixture.doHighlighting().stream()
                .filter(info -> "Unused KTE import".equals(info.getDescription()))
                .toList();
        var warning = assertOneElement(highlightInfos);
        String unusedImportText = topLevelFileText().substring(warning.getStartOffset(), warning.getEndOffset());
        
        assertEquals(HighlightSeverity.WARNING, warning.getSeverity());
        assertSame(CodeInsightColors.NOT_USED_ELEMENT_ATTRIBUTES, warning.forcedTextAttributesKey);
        assertEquals("@import com.example.Unused", unusedImportText);
        
        myFixture.launchAction(singleIntention("Optimize imports"));
        
        assertEquals("@param title: String\n${title}\n", topLevelFileText());
    }
    
    public void testUnusedParameterWarningHighlightsParameterName() {
        myFixture.configureByText("unused.kte", """
                @param title: String
                @param unused: String
                ${title}
                """);
        
        var warning = assertOneElement(myFixture.doHighlighting().stream()
                .filter(info -> "Unused @param".equals(info.getDescription()))
                .toList());
        
        assertEquals(HighlightSeverity.WARNING, warning.getSeverity());
        assertSame(CodeInsightColors.NOT_USED_ELEMENT_ATTRIBUTES, warning.forcedTextAttributesKey);
        assertEquals("unused",
                topLevelFileText().substring(warning.getStartOffset(), warning.getEndOffset()));
    }
    
    public void testUnusedParameterWarningOffersSourceRemoval() {
        myFixture.configureByText("unused.kte", """
                @param title: String
                @param unu<caret>sed: String
                ${title}
                """);
        
        myFixture.launchAction(singleIntention("Remove unused @param"));
        
        assertEquals("""
                @param title: String
                ${title}
                """, topLevelFileText());
    }
    
    public void testUnusedFunctionalParameterCanBeRemoved() {
        myFixture.configureByText("functional-params.kte", """
                @param usedAction: (String) -> String
                @param unused<caret>Action: (Int, String) -> Unit
                ${usedAction("ok")}
                """);
        
        myFixture.launchAction(singleIntention("Remove unused @param"));
        
        assertEquals("""
                @param usedAction: (String) -> String
                ${usedAction("ok")}
                """, topLevelFileText());
    }
    
    public void testRemovingFirstArgumentInCaller() {
        assertCallerAfterRemovingUnusedParameter(
                "@template.components.card(unused = \"value\", title = \"Title\")\n",
                "@template.components.card(title = \"Title\")\n");
    }
    
    public void testRemovingLastArgumentInCaller() {
        assertCallerAfterRemovingUnusedParameter(
                "@template.components.card(title = \"My-Title\", unused = \"value\")\n",
                "@template.components.card(title = \"My-Title\")\n");
    }
    
    private void assertCallerAfterRemovingUnusedParameter(String callerBefore, String callerAfter) {
        addTemplateRoot();
        PsiFile childTemplate = myFixture.addFileToProject("components/card.kte", """
            @param title: String
            @param unused: String
            ${title}
            """);
        PsiFile callerTemplate = myFixture.addFileToProject("caller.kte", callerBefore);
        myFixture.configureFromExistingVirtualFile(childTemplate.getVirtualFile());
        myFixture.getEditor().getCaretModel().moveToOffset(childTemplate.getText().indexOf("unused"));
        
        myFixture.launchAction(singleIntention("Remove unused @param"));
        
        assertEquals(callerAfter, callerTemplate.getText());
    }
    
    
    public void testRemovesFirstPositionalArgumentInSeveralTemplates() {
        assertUnusedParameterRemoval("""
            @param unused: String
            @param title: String
            ${title}
            """,
                caller("first.kte", "\"x\", \"A\"", "\"A\""),
                caller("pages/second.kte", "\"y\", \"B\"", "\"B\""));
    }
    
    public void testRemovesMiddlePositionalArgument() {
        assertUnusedParameterRemoval("""
            @param title: String
            @param unused: String
            @param footer: String
            ${title} ${footer}
            """,
                caller("first.kte", "\"A\", \"x\", \"B\"", "\"A\", \"B\""),
                caller("pages/second.kte", "title = \"A\", unused = \"x\", footer = \"B\"",
                        "title = \"A\", footer = \"B\""));
    }
    
    public void testRemovesLastArgumentAndKeepsOmittedDefault() {
        assertUnusedParameterRemoval("""
            @param title: String
            @param unused: String = "default"
            ${title}
            """,
                caller("explicit.kte", "\"A\", \"x\"", "\"A\""),
                caller("omitted.kte", "\"B\"", "\"B\""),
                caller("mixed.kte", "\"C\", unused = \"y\"", "\"C\""));
    }
    
    public void testRemovesUnusedFunctionParameter() {
        assertUnusedParameterRemoval("""
            @param title: String
            @param unused: (String, String) -> String
            @param footer: String
            ${title} ${footer}
            """,
                caller("positional.kte", "\"A\", { first, second -> first }, \"B\"", "\"A\", \"B\""),
                caller("named.kte", "title = \"A\", unused = { first, second -> second }, footer = \"B\"",
                        "title = \"A\", footer = \"B\""));
    }
    
    public void testKeepsUsedFunctionArgumentIntact() {
        assertUnusedParameterRemoval("""
            @param format: (String, String) -> String
            @param unused: String
            ${format("a", "b")}
            """,
                caller("first.kte", "{ first, second -> first }, \"x\"", "{ first, second -> first }"));
    }
    
    public void testRemovesArgumentFromTwoCallsInSameTemplate() {
        assertUnusedParameterRemoval("""
            @param unused: String
            @param title: String
            ${title}
            """,
                new CallingTemplate("twice.kte",
                        "@template.components.card(\"x\", \"A\")\n@template.components.card(\"y\", \"B\")\n",
                        "@template.components.card(\"A\")\n@template.components.card(\"B\")\n"));
    }
    
    public void testRemovesArgumentContainingNestedCall() {
        assertUnusedParameterRemoval("""
            @param unused: Any
            @param title: String
            ${title}
            """,
                caller("nested.kte", "@`@template.components.card(@`x`, \"B\")`, \"A\"", "\"A\""));
    }
    
    private void assertUnusedParameterRemoval(String declaringSource, CallingTemplate... callingTemplates) {
        addTemplateRoot();
        PsiFile declaringTemplate = myFixture.addFileToProject("components/card.kte", declaringSource);
        List<PsiFile> callingFiles = java.util.Arrays.stream(callingTemplates)
                .map(callingTemplate -> myFixture.addFileToProject(callingTemplate.path(), callingTemplate.sourceBefore()))
                .toList();
        myFixture.configureFromExistingVirtualFile(declaringTemplate.getVirtualFile());
        myFixture.getEditor().getCaretModel().moveToOffset(declaringSource.indexOf("unused"));
        
        myFixture.launchAction(singleIntention("Remove unused @param"));
        
        for (int index = 0; index < callingTemplates.length; index++) {
            assertEquals(callingTemplates[index].path(),
                    callingTemplates[index].sourceAfter(), callingFiles.get(index).getText());
        }
    }
    
    private record CallingTemplate(String path, String sourceBefore, String sourceAfter) {
    }
    
    private CallingTemplate caller(String path, String argumentsBefore, String argumentsAfter) {
        return new CallingTemplate(path,
                "@template.components.card(" + argumentsBefore + ")\n",
                "@template.components.card(" + argumentsAfter + ")\n");
    }
    
    private TextRange rangeOf(String searchedText) {
        int startOffset = myFixture.getFile().getText().indexOf(searchedText);
        return TextRange.from(startOffset, searchedText.length());
    }
}
