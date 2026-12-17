package org.jusecase.jte.intellij.language.completion;

import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

import java.util.Arrays;

public class KteNativeKotlinCompletionFunctionTest extends KtePluginFixtureSupport {
    public void testNoArgMember() {
        assertCompletion("page.tit<caret>", "title", "page.title()<caret>");
    }

    public void testProperty() {
        assertCompletion("page.tit<caret>", "titleLabel", "page.titleLabel<caret>");
    }

    public void testMemberWithArgument() {
        assertCompletion("page.for<caret>", "format", "page.format(<caret>)");
    }

    public void testSafeCall() {
        assertCompletion("optional?.tit<caret>", "title", "optional?.title()<caret>");
    }

    public void testExistingParentheses() {
        assertCompletion("page.tit<caret>()", "title", "page.title()<caret>");
    }

    public void testChainedCall() {
        assertCompletion("page.tit<caret>.length", "title", "page.title()<caret>.length");
    }

    public void testArgumentsAlreadyFilled() {
        assertCompletion("page.for<caret>(\"Intro\")", "format", "page.format(<caret>\"Intro\")");
    }

    public void testShadowingLambdaParameter() {
        assertCompletion("listOf(1).map { page -> page.toLo<caret> }", "toLong",
                "listOf(1).map { page -> page.toLong()<caret> }");
    }

    public void testStandardLibraryExtension() {
        assertCompletion("page.titleLabel.isBl<caret>", "isBlank", "page.titleLabel.isBlank()<caret>");
    }

    public void testCallableReference() {
        assertCompletion("page::tit<caret>", "title", "page::title<caret>");
    }

    public void testCallableReferenceWithSameNamedTopLevelFunction() {
        myFixture.addFileToProject("src/com/example/Helper.kt", "package com.example\nfun title() = \"Other\"");
        assertCompletion("page::tit<caret>", "title", "page::title<caret>");
    }

    public void testImportedCallableReference() {
        myFixture.addFileToProject("src/com/example/Helper.kt", "package com.example\nfun title() = \"Other\"");
        assertCompletion("::tit<caret>", "title", "::title<caret>", "com.example.title");
    }

    public void testDefaultArgument() {
        assertCompletion("page.gre<caret>", "greet", "page.greet(<caret>)");
    }

    public void testTrailingLambda() {
        assertCompletion("page.ren<caret>", "render", "page.render { <caret> }");
    }

    public void testGenericMember() {
        assertCompletion("page.ech<caret>", "echo", "page.echo(<caret>)");
    }

    public void testImportedExtension() {
        assertCompletion("page.cap<caret>", "caption", "page.caption()<caret>");
    }

    public void testImportedExtensionWithImplicitReceiver() {
        assertCompletion("page.run { cap<caret> }", "caption", "page.run { caption()<caret> }");
    }

    public void testAliasedExtension() {
        assertCompletion("page.lab<caret>", "label", "page.label()<caret>", "com.example.caption as label");
    }

    public void testStarImportedExtension() {
        assertCompletion("page.cap<caret>", "caption", "page.caption()<caret>", "com.example.*");
    }

    public void testUnimportedExtensionDoesNotAutoCompleteToABareName() {
        addPage();
        assertNoSuggestion("@param page: com.example.Page\n${page.cap<caret>}", "caption");
    }

    public void testAliasedExtensionIsNotOfferedByItsOriginalName() {
        addPage();
        assertNoSuggestion("@import com.example.caption as label\n@param page: com.example.Page\n${page.cap<caret>}",
                "caption");
    }

    public void testUnimportedExtensionPropertyOnSafeCall() {
        addPage();
        myFixture.addFileToProject("src/com/example/Properties.kt", "package com.example\nval Page.subtitle get() = title()");
        assertNoSuggestion("@param page: com.example.Page?\n${page?.subt<caret>}", "subtitle");
    }

    public void testUnimportedExtensionDoesNotHideSameNamedMember() {
        myFixture.addFileToProject("src/com/example/Helper.kt", """
                package com.example
                fun Page.title(name: String) = name
                """);
        assertCompletion("page.tit<caret>", "title", "page.title()<caret>");
    }

    public void testImportDoesNotExposeOverloadsFromOtherPackages() {
        addPage();
        myFixture.addFileToProject("src/other/Helper.kt", """
                package other
                import com.example.Page
                fun Page.caption(prefix: String) = prefix + title()
                """);
        myFixture.configureByText("page.kte", """
                @import com.example.caption
                @param page: com.example.Page
                ${page.ca<caret>}
                """);
        var items = myFixture.completeBasic();
        if (items == null) {
            myFixture.checkResult("@import com.example.caption\n@param page: com.example.Page\n${page.caption()<caret>}\n");
        } else {
            var item = assertOneElement(Arrays.stream(items)
                    .filter(candidate -> "caption".equals(candidate.getLookupString())).toList());
            assertEquals("Page.kt", item.getPsiElement().getContainingFile().getName());
        }
    }

    public void testImportedExtensionProperty() {
        myFixture.addFileToProject("src/com/example/Properties.kt", "package com.example\nval Page.subtitle get() = title()");
        assertCompletion("page.subt<caret>", "subtitle", "page.subtitle<caret>", "com.example.subtitle");
    }

    public void testUnimportedExtensionCallableReference() {
        addPage();
        assertNoSuggestion("@param page: com.example.Page\n${page::cap<caret>}", "caption");
    }

    public void testImportedExtensionCallableReference() {
        assertCompletion("page::cap<caret>", "caption", "page::caption<caret>");
    }

    public void testExtensionIsNotAStandaloneAutoImport() {
        addPage();
        assertNoSuggestion("@param page: com.example.Page\n${cap<caret>}", "caption");
    }

    public void testAliasedExtensionIsNotAStandaloneFunction() {
        addPage();
        assertNoSuggestion("@import com.example.caption as label\n@param page: com.example.Page\n${lab<caret>}", "label");
    }

    public void testUnimportedLibraryExtension() {
        addPage();
        assertNoSuggestion("@param value: Double\n${value.po<caret>}", "pow");
    }

    public void testImportedLibraryExtensionNeedsAReceiver() {
        addPage();
        assertNoSuggestion("@import kotlin.math.pow\n@param value: Double\n${po<caret>}", "pow");
    }

    public void testImportedLibraryExtension() {
        assertCompletion("1.0.po<caret>", "pow", "1.0.pow(<caret>)", "kotlin.math.pow");
    }

    public void testCompletingWithOpeningParenthesis() {
        addPage();
        myFixture.configureByText("page.kte", "@param page: com.example.Page\n${page.tit<caret>}");
        var items = myFixture.completeBasic();
        assertNotNull(items);
        myFixture.getLookup().setCurrentItem(Arrays.stream(items)
                .filter(item -> "title".equals(item.getLookupString())).findFirst().orElseThrow());
        myFixture.type('(');
        myFixture.checkResult("@param page: com.example.Page\n${page.title(<caret>)}");
    }

    public void testMemberInsideTemplateArgument() {
        addPage();
        String source = """
                @param page: com.example.Page
                @template.card(listOf(1, 2), page.for<caret>, "a,b")
                """;
        myFixture.configureByText("page.kte", source);
        chooseCompletion("format");
        myFixture.checkResult(source.replace("for<caret>", "format(<caret>)"));
    }

    private void assertNoSuggestion(String source, String name) {
        myFixture.configureByText("page.kte", source);
        var items = myFixture.completeBasic();
        myFixture.checkResult(source);
        if (items != null) {
            assertDoesNotContainLookup(lookupStrings(items), name);
        }
    }

    private void assertCompletion(String expression, String lookup, String expected) {
        assertCompletion(expression, lookup, expected, "com.example.caption");
    }

    private void assertCompletion(String expression, String lookup, String expected, String imported) {
        addPage();
        String template = """
                @import %s
                @param page: com.example.Page
                @param optional: com.example.Page?
                ${%s}
                """;
        myFixture.configureByText("page.kte", template.formatted(imported, expression));

        chooseCompletion(lookup);

        myFixture.checkResult(template.formatted(imported, expected));
    }

    private void addPage() {
        myFixture.addFileToProject("src/com/example/Page.kt", """
                package com.example
                class Page {
                    val titleLabel = "Title"
                    fun title() = "Welcome"
                    fun format(prefix: String) = prefix + title()
                    fun greet(name: String = "World") = "Hello $name"
                    fun render(block: () -> String) = block()
                    fun <T> echo(value: T) = value
                }
                fun Page.caption() = title()
                """);
        addJteRuntimeStubs();
    }
}
