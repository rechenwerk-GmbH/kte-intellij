package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.codeInsight.actions.OptimizeImportsProcessor;

import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

/**
 * @author Jôph E.F. Yamba
 * @since 28/12/2026
 **/
public class KteImportOptimizerTest extends KtePluginFixtureSupport {
    
    public void testOptimizeImportsRemovesUnusedImports() {
        myFixture.addFileToProject("src/com/example/First.kt", "package com.example\nclass First");
        myFixture.addFileToProject("src/com/example/Used.kt", "package com.example\nclass Used");
        myFixture.addFileToProject("src/com/example/Last.kt", "package com.example\nclass Last");
        
        myFixture.configureByText("imports.kte", """
            @import com.example.First
            @import com.example.Used
            @import com.example.Last
            @param value: Used
            ${value}
            """);
        
        new OptimizeImportsProcessor(getProject(), myFixture.getFile()).run();
        
        assertEquals("""
            @import com.example.Used
            @param value: Used
            ${value}
            """,
            myFixture.getFile().getText()
        );
    }
    
}