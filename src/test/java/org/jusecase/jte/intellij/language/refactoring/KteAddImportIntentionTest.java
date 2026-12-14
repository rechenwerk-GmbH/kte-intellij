package org.jusecase.jte.intellij.language.refactoring;

import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.modcommand.ActionContext;
import com.intellij.modcommand.ModChooseAction;
import com.intellij.modcommand.ModCommand;
import com.intellij.modcommand.ModCommandAction;
import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

import java.util.List;

public class KteAddImportIntentionTest extends KtePluginFixtureSupport {
    public void testMissingKotlinTypeInNullableGenericParameter() {
        addProfileClass();
        myFixture.configureByText("item.kte", """
                @param posts: List<Pro<caret>file?>?
                ${posts?.size ?: 0}
                """);

        assertFalse(errorDescriptions().isEmpty());
        myFixture.launchAction(myFixture.findSingleIntention("Add @import 'com.example.Profile'"));

        assertEquals("""
                @import com.example.Profile
                @param posts: List<Profile?>?
                ${posts?.size ?: 0}
                """, topLevelFileText());
        assertEmpty(errorDescriptions());
        assertEmpty(importFixes());
    }

    public void testAddsJavaImportToExistingBlockWithoutChangingAliasOrBody() {
        addProfileJavaClass();
        myFixture.addFileToProject("src/org/example/Item.kt", "package org.example\nclass Item\n");
        myFixture.configureByText("item.kte", """
                @import org.example.Item as Row

                @param item: Row
                @param post: Pro<caret>file
                <p>Keep this content</p>
                """);

        myFixture.launchAction(myFixture.findSingleIntention("Add @import 'com.example.Profile'"));

        assertEquals("""
                @import com.example.Profile
                @import org.example.Item as Row

                @param item: Row
                @param post: Profile
                <p>Keep this content</p>
                """, topLevelFileText());
        assertEmpty(errorDescriptions());
    }

    public void testAmbiguousTypeOffersQualifiedChoicesAndAppliesChosenImport() {
        addProfileClass();
        myFixture.addFileToProject("src/other/Profile.kt", "package other\nclass Profile\n");
        myFixture.configureByText("item.kte", "@param post: Pro<caret>file\n");

        IntentionAction action = assertOneElement(importFixes());
        ActionContext context = ActionContext.from(myFixture.getEditor(), myFixture.getFile());
        ModCommand command = action.asModCommandAction().perform(context);
        assertTrue(command.toString(), command instanceof ModChooseAction);
        List<? extends ModCommandAction> choices = ((ModChooseAction) command).actions();
        assertEquals(List.of("com.example.Profile", "other.Profile"), choices.stream()
                .map(choice -> choice.getPresentation(context).name()).toList());
        assertEquals("@param post: Profile\n", topLevelFileText());

        myFixture.launchAction(choices.get(1).asIntention());

        assertEquals("@import other.Profile\n@param post: Profile\n", topLevelFileText());
        assertEmpty(errorDescriptions());
    }

    public void testNoMatchingClass() {
        myFixture.configureByText("item.kte", "@param post: NoSuch<caret>PostView\n");
        assertFalse(errorDescriptions().isEmpty());
        assertEmpty(importFixes());
    }

    public void testFixDisappearsWhenTheUnresolvedTypeHasChanged() {
        addProfileClass();
        myFixture.configureByText("item.kte", "@param post: Pro<caret>file\n");
        ModCommandAction fix = assertOneElement(importFixes()).asModCommandAction();
        myFixture.type('x');
        myFixture.doHighlighting();
        ActionContext context = ActionContext.from(myFixture.getEditor(), myFixture.getFile());
        assertNull(fix.getPresentation(context));
        assertTrue(fix.perform(context).isEmpty());
        assertEquals("@param post: Proxfile\n", topLevelFileText());
    }

    public void testCommentedImportCanBeRestoredWithoutChangingTheComment() {
        addProfileClass();
        myFixture.configureByText("item.kte", """
                <%-- @import com.example.Profile --%>
                @param post: Pro<caret>file
                ${post.displayName}
                """);

        myFixture.launchAction(myFixture.findSingleIntention("Add @import 'com.example.Profile'"));

        assertEquals("""
                @import com.example.Profile
                <%-- @import com.example.Profile --%>
                @param post: Profile
                ${post.displayName}
                """, topLevelFileText());
        assertEmpty(errorDescriptions());
    }

    public void testNoImportForAlreadyAliasedClassOrQualifiedName() {
        addProfileClass();
        myFixture.configureByText("alias.kte", "@import com.example.Profile as Person\n@param post: Pro<caret>file\n");
        assertFalse(errorDescriptions().isEmpty());
        assertEmpty(importFixes());
        myFixture.configureByText("qualified.kte", "@param post: other.Pro<caret>file\n");
        assertFalse(errorDescriptions().isEmpty());
        assertEmpty(importFixes());
    }

    public void testPrivateClassAndSameNamedFunctionAreNotTypeCandidates() {
        myFixture.addFileToProject("src/other/Missing.kt", "package other\nprivate class Missing\n");
        myFixture.addFileToProject("src/example/Missing.kt", "package example\nfun Missing() = 42\n");
        myFixture.configureByText("item.kte", "@param post: Mis<caret>sing\n");
        assertFalse(errorDescriptions().isEmpty());
        assertEmpty(importFixes());
    }

    public void testPublicNestedTypeInInaccessibleOuterClassIsNotOffered() {
        myFixture.addClass("package com.example; class Hidden { public static class Visible {} }");
        myFixture.configureByText("item.kte", "@param item: Vis<caret>ible\n");

        assertFalse(errorDescriptions().isEmpty());
        assertEmpty(importFixes());
    }

    public void testOnlyAccessibleNestedTypeIsOffered() {
        myFixture.addFileToProject("src/other/Types.kt", """
                package other
                private class Hidden { class Container { class CardRow } }
                class Public { class CardRow }
                """);
        myFixture.configureByText("item.kte", "@param item: Card<caret>Row\n");

        myFixture.launchAction(myFixture.findSingleIntention("Add @import 'other.Public.CardRow'"));

        assertEquals("@import other.Public.CardRow\n@param item: CardRow\n", topLevelFileText());
        assertEmpty(errorDescriptions());
    }

    public void testExistingAliasAndStarImportNeedNoFix() {
        addProfileClass();
        myFixture.configureByText("alias.kte", "@import com.example.Profile as Person\n@param post: Per<caret>son\n");
        assertEmpty(errorDescriptions());
        assertEmpty(importFixes());
        myFixture.configureByText("star.kte", "@import com.example.*\n@param post: Pro<caret>file\n");
        assertEmpty(errorDescriptions());
        assertEmpty(importFixes());
    }

    public void testNoTypeImportInDefaultValueOrExpression() {
        addProfileClass();
        myFixture.configureByText("default.kte", "@param post: String = Pro<caret>file\n");
        assertFalse(errorDescriptions().isEmpty());
        assertEmpty(importFixes());
        myFixture.configureByText("output.kte", "${Pro<caret>file}\n");
        assertFalse(errorDescriptions().isEmpty());
        assertEmpty(importFixes());
    }

    private List<IntentionAction> importFixes() {
        return myFixture.filterAvailableIntentions("Add @import");
    }
}
