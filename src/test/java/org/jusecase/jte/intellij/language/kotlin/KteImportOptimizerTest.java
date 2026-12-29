package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.codeInsight.actions.OptimizeImportsProcessor;

import org.jusecase.jte.intellij.language.KtePluginFixtureSupport;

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
    
    public void testOptimizeImportsSortsImportsWhenAllAreUsed() {
        myFixture.addFileToProject("src/com/example/Alpha.kt", "package com.example\nclass Alpha");
        myFixture.addFileToProject("src/com/example/Beta.kt", "package com.example\nclass Beta");
        
        myFixture.configureByText("imports.kte", """
        @import com.example.Beta
        @import com.example.Alpha
        @param alpha: Alpha
        @param beta: Beta
        ${alpha} ${beta}
        """);
        
        new OptimizeImportsProcessor(getProject(), myFixture.getFile()).run();
        
        assertEquals("""
        @import com.example.Alpha
        @import com.example.Beta
        @param alpha: Alpha
        @param beta: Beta
        ${alpha} ${beta}
        """,
                myFixture.getFile().getText()
        );
    }
    
}