package org.jusecase.jte.intellij.language.kotlin;

import com.intellij.openapi.components.Service;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.module.ModuleUtilCore;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ModuleRootManager;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.GlobalSearchScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.jps.model.java.JavaSourceRootType;
import org.jetbrains.kotlin.analysis.api.AnalyzeKt;
import org.jetbrains.kotlin.analysis.api.KaSession;
import org.jetbrains.kotlin.analysis.api.projectStructure.DanglingFilesKt;
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule;
import org.jetbrains.kotlin.idea.base.projectStructure.ApiKt;
import org.jetbrains.kotlin.psi.KtCodeFragment;
import org.jetbrains.kotlin.psi.KtFile;
import org.jetbrains.kotlin.psi.KtPsiFactory;

import java.util.List;
import java.util.function.Consumer;

/** Provides the same source module for template analysis and Kotlin completion. */
@Service(Service.Level.PROJECT)
public final class KteKotlinAnalysisContextService {
    private final Project project;

    public KteKotlinAnalysisContextService(@NotNull Project project) {
        this.project = project;
    }

    @NotNull
    public static KteKotlinAnalysisContextService getInstance(@NotNull Project project) {
        return project.getService(KteKotlinAnalysisContextService.class);
    }

    // Build 261 lacks org.jetbrains.kotlin.analysis.api.session.AnalyzeKt.
    public static void analyze(@NotNull KtFile file, @NotNull Consumer<KaSession> action) {
        AnalyzeKt.analyze(file, session -> {
            action.accept(session);
            return null;
        });
    }

    @NotNull
    KtFile createProjectionFile(@NotNull PsiFile template, @NotNull KteKotlinProjection projection) {
        PsiElement context = findAnalysisContext(template);
        KtFile file = KtPsiFactory.Companion.contextual(context, false, false)
                .createFile(projection.getFileName(), projection.getText());
        DanglingFilesKt.setContextModule(file, contextModule(context));
        return file;
    }

    public void configureCompletionFragment(@NotNull PsiFile template, @NotNull KtCodeFragment original) {
        // K2 derives the copy's context from the original. Setting both independently
        // puts implicit receivers and their calls in different analysis sessions.
        DanglingFilesKt.setRefinedContextModule(original, contextModule(findAnalysisContext(template)));
    }

    @NotNull
    private KaModule contextModule(@NotNull PsiElement context) {
        Module module = ModuleUtilCore.findModuleForPsiElement(context);
        KaModule source = module == null ? null :
                ApiKt.toKaSourceModuleWithElementSourceModuleKindOrProduction(module, context);
        return source != null ? source : ApiKt.getKaModule(context, project, null);
    }

    @NotNull
    public GlobalSearchScope resolveSearchScope(@NotNull PsiFile templateFile) {
        VirtualFile virtualFile = templateFile.getVirtualFile();
        if (virtualFile != null) {
            Module module = ProjectRootManager.getInstance(project)
                    .getFileIndex()
                    .getModuleForFile(virtualFile);
            if (module != null) {
                return GlobalSearchScope.moduleWithDependenciesAndLibrariesScope(module);
            }
        }

        return GlobalSearchScope.allScope(project);
    }

    @Nullable
    private VirtualFile findModuleSourceRoot(@NotNull PsiFile templateFile) {
        VirtualFile templateVirtualFile = templateFile.getVirtualFile();
        if (templateVirtualFile == null) {
            return null;
        }

        Module module = ProjectRootManager.getInstance(project).getFileIndex().getModuleForFile(templateVirtualFile);
        if (module == null) {
            return null;
        }

        List<VirtualFile> sourceRoots = ModuleRootManager.getInstance(module).getSourceRoots(JavaSourceRootType.SOURCE);
        if (sourceRoots.isEmpty()) {
            return null;
        }

        return sourceRoots.stream()
                .filter(sourceRoot -> sourceRoot.getPath().endsWith("/kotlin"))
                .findFirst()
                .or(() -> sourceRoots.stream()
                        .filter(sourceRoot -> sourceRoot.getPath().endsWith("/java"))
                        .findFirst())
                .or(() -> sourceRoots.stream()
                        .filter(sourceRoot -> !VfsUtilCore.isAncestor(sourceRoot, templateVirtualFile, false))
                        .findFirst())
                .orElse(sourceRoots.getFirst());
    }

    @NotNull
    private PsiElement findAnalysisContext(@NotNull PsiFile templateFile) {
        VirtualFile sourceRoot = findModuleSourceRoot(templateFile);
        if (sourceRoot == null) {
            return templateFile;
        }

        PsiDirectory sourceDirectory = PsiManager.getInstance(project).findDirectory(sourceRoot);
        return sourceDirectory == null ? templateFile : sourceDirectory;
    }
}
