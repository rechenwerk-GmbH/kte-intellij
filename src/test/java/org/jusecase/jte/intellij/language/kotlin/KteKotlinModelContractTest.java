package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.codeInsight.lookup.LookupElement;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.util.TextRange;
import org.jetbrains.kotlin.psi.KtNamedFunction;
import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

import java.util.Set;

/** The full Kotlin model and completion fragment must agree about source declarations. */
public class KteKotlinModelContractTest extends KtePluginFixtureSupport {
    public void testImplicitReceiverExtensionResolvesAfterCompletion() {
        var helpers = myFixture.addFileToProject("src/com/example/Helpers.kt", """
                package com.example
                class Page
                fun Page.caption() = "Page"
                fun String.caption() = this
                """);
        String source = """
                @import com.example.caption
                @param page: com.example.Page
                ${page.run { cap<caret> }}
                """;
        myFixture.configureByText("page.kte", source);

        chooseCompletion("caption");

        myFixture.checkResult(source.replace("cap<caret>", "caption()<caret>"));
        assertNoErrorAt("caption()");
        myFixture.getEditor().getCaretModel().moveToOffset(topLevelFileText().indexOf("caption()") + 1);
        var target = resolveReferenceAtCaret();
        assertTrue(target instanceof KtNamedFunction);
        assertSame(helpers, target.getContainingFile());
        assertEquals("Page", ((KtNamedFunction) target).getReceiverTypeReference().getText());
    }

    public void testImportedAliasAndPreviousLocalWorkInBothModels() {
        addProfileClassWithKotlinProperties();
        String source = """
                @import com.example.Profile as Person
                @param profile: Person
                !{val selected = profile}
                ${selected.displayName}
                ${selected.dis<caret>}
                """;
        myFixture.configureByText("alias-local.kte", source);

        assertNoErrorAt("selected.displayName");
        assertCompletionContains("displayName");
    }

    public void testNestedImportedTypeWorksInBothModels() {
        myFixture.addFileToProject("src/com/example/Outer.kt", """
                package com.example
                class Outer { data class Inner(val label: String) }
                """);
        myFixture.configureByText("nested-type.kte", """
                @import com.example.Outer
                @param item: Outer.Inner
                ${item.label}
                ${item.la<caret>}
                """);

        assertNoErrorAt("item.label");
        assertCompletionContains("label");
    }

    public void testNestedLoopUsesInnerBindingInsideContent() {
        addProfileClass();
        addTemplateRoot();
        addActualJteRuntimeToModule();
        myFixture.addFileToProject("layout.kte", "@param content: gg.jte.Content\n");
        myFixture.configureByText("loop.kte", """
                @import com.example.Profile
                @param item: String
                @param groups: List<List<Profile>>
                @template.layout(content = @`
                    @for(group in groups)
                        @for(item in group)
                            ${item.displayName}
                            ${item.dis<caret>}
                        @endfor
                    @endfor
                `)
                """);

        assertNoErrorAt("item.displayName");
        assertCompletionContains("displayName");
    }

    public void testShadowedTemplateParameterDoesNotContributeMemberSuggestions() {
        addProfileClass();
        myFixture.addFileToProject("src/com/example/Row.kt", "package com.example\nclass Row(val label: String)\n");
        myFixture.configureByText("shadow.kte", """
                @import com.example.Profile
                @param item: Profile
                @param values: List<com.example.Row>
                @for(item in values)
                    ${item.label}
                    ${item.<caret>}
                @endfor
                """);

        assertNoErrorAt("item.label");
        var names = completeBasicLookupStrings();
        assertTrue(names.toString(), names.contains("label"));
        assertFalse(names.toString(), names.contains("displayName"));
    }

    public void testCompletionInsideKotlinCallInsertsOnlyTheArgument() {
        addProfileClass();
        String source = """
                @import com.example.Profile
                @param post: Profile
                ${listOf(po<caret>)}
                """;
        myFixture.configureByText("argument.kte", source);

        chooseCompletion("post");

        assertEquals(source.replace("po<caret>", "post"), topLevelFileText());
    }

    public void testLambdaReceiverInsideContent() {
        addProfileClass();
        addTemplateRoot();
        addActualJteRuntimeToModule();
        myFixture.addFileToProject("layout.kte", "@param content: gg.jte.Content?\n");
        myFixture.configureByText("navigation.kte", """
                @import com.example.Profile
                @param selected: Profile?
                @template.layout(content = selected?.let { person -> @`
                    ${person.displayName}
                    ${person.dis<caret>}
                ` })
                """);

        assertNoErrorAt("person.displayName");
        String source = myFixture.getFile().getText();
        chooseCompletion("displayName");
        assertEquals(source.replace("person.dis}", "person.displayName}"), topLevelFileText());
    }

    private void assertNoErrorAt(String text) {
        String source = myFixture.getFile().getText();
        int start = source.indexOf(text);
        assertTrue(start >= 0);
        TextRange range = TextRange.from(start, text.length());
        KteKotlinFileAnalysis.Result result = new KteKotlinFileAnalysis().collect(myFixture.getFile());
        assertFalse(result.diagnostics().toString(), result.diagnostics().stream().anyMatch(diagnostic ->
                diagnostic.severity() == HighlightSeverity.ERROR && diagnostic.range().intersects(range)));
    }

    private void assertCompletionContains(String name) {
        LookupElement[] elements = myFixture.completeBasic();
        if (elements == null) {
            String completed = myFixture.getFile().getText();
            assertTrue(completed, completed.indexOf(name) != completed.lastIndexOf(name));
            return;
        }
        Set<String> names = lookupStrings(elements);
        assertTrue(names.toString(), names.contains(name));
    }
}
