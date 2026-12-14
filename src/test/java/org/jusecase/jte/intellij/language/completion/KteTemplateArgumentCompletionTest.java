package org.jusecase.jte.intellij.language.completion;

import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

import java.util.Set;

public class KteTemplateArgumentCompletionTest extends KtePluginFixtureSupport {
    public void testCompletesPropertiesInTemplateArgument() {
        addProfileJavaClass();

        myFixture.configureByText("profile.kte", """
                @import com.example.Profile
                @param profile: Profile
                @template.components.card(profile, profile.<caret>)
                """);

        Set<String> lookupStrings = completeBasicLookupStrings();

        assertTrue(lookupStrings.contains("displayName"));
        assertTrue(lookupStrings.contains("email"));
        assertTrue(lookupStrings.contains("tags"));
    }

    public void testInsertsLoopMemberInSecondArgumentWithoutTouchingOtherValues() {
        addProfileClass();
        String source = """
                @import com.example.Profile
                @param profiles: List<Profile>
                @for(item in profiles)
                    @template.card(listOf(1, 2), item.dis<caret>, "a,b")
                @endfor
                """;
        myFixture.configureByText("profile.kte", source);

        chooseCompletion("displayName");

        assertEquals(source.replace("dis<caret>", "displayName"), topLevelFileText());
    }

    public void testCompletesVariablesInTemplateArgument() {
        addProfileJavaClass();

        myFixture.configureByText("profile.kte", """
                @import com.example.Profile
                @param profile: Profile
                @param project: String
                @template.components.card(pr<caret>, profile.email)
                """);

        Set<String> lookupStrings = completeBasicLookupStrings();

        assertTrue(lookupStrings.contains("profile"));
        assertTrue(lookupStrings.contains("project"));
    }

    public void testCompletesEnumEntriesForImportedEnumClass() {
        addSupportHelpers();

        myFixture.configureByText("form.kte", """
                @import com.example.HiddenHttpMethod
                @template.form.hidden_http_method(method = HiddenHttpMethod.<caret>)
                """);

        Set<String> lookupStrings = completeBasicLookupStrings();

        assertTrue(lookupStrings.contains("PUT"));
        assertTrue(lookupStrings.contains("DELETE"));
    }
}
