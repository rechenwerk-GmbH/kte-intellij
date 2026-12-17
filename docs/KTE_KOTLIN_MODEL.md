# KTE Kotlin model

## Ownership

The `.kte` PSI and document own edits. Kotlin PSI is an analysis view and is never written to disk.

| Concern | Owner |
| --- | --- |
| Template syntax, paths, missing and duplicate arguments | KTE PSI and KTE annotators |
| Kotlin diagnostics, semantic colors, reference resolution | Cached whole-template Kotlin projection |
| Native Kotlin completion at the caret | Completion-scoped injected Kotlin fragment |
| `.kte` source edits and intentions | KTE PSI/document handlers |

`KteTemplateSourceFacts` supplies imports and parameter declarations to the whole-template builder and completion context. The two Kotlin representations intentionally differ in size: the whole file preserves scopes across directives, while the injected fragment gives IntelliJ's completion pipeline a Kotlin file at the caret. They must agree on imports, parameters, and visible locals.

`KteTemplateSignatureService` caches only declarations from the template file. Hover documentation displays the declared type text; contract checks, references, and completion do not create separate Kotlin type probes while reading a signature.

## Projection rules

- A source mapping covers only text copied exactly from `.kte` to the in-memory Kotlin file. Generated names, wrapper code, and synthetic child-template stubs have no source mapping.
- A Kotlin diagnostic appears in `.kte` only when its complete range fits one mapped span. Diagnostics spanning generated and source text are dropped.
- For navigation and rename, use `findReferenceAt` and `resolve` on the Kotlin projection. Let Kotlin select the overload. Map a declaration inside the projection back to its source name offset. A loop or lambda parameter can have the same spelling as an `@param`. A name match alone can change unrelated code during rename.
- Kotlin represents primary constructor properties as parameters with `val` or `var`. Color references to those properties as fields, including nested accesses such as `post.author.name`.
- KTE owns missing and duplicate template-call arguments. Kotlin owns ordinary Kotlin call errors, mapped argument expression errors, and unsupported template-call names or excess positional arguments. Suppress Kotlin argument diagnostics only when they belong to a generated template call.
- Kotlin's import analyzer checks the whole projection, including aliases and implicit operator calls. KTE maps unused explicit imports back to their source directives. Star imports and imports with errors are skipped. If Kotlin cannot analyze imports, KTE offers no removal. Any edit to the template invalidates the previous removal action.
- The cached model depends on its `.kte` PSI, referenced child templates, project roots, and VFS structure. Kotlin analysis symbols and types are used only inside an Analysis API session; they are not cached in the model.
- An unexpected whole-template diagnostic analysis failure produces a visible editor warning. Check the IDE log for the underlying exception.

## Completion scope

`KteKotlinFragmentContext` walks the enclosing KTE blocks in source order. Each block contributes only preceding statements. A loop's binding belongs to its body and ends before `@else`. Sibling content arguments have separate scopes. When inline content immediately follows a Kotlin lambda opening ending in `{` or `->`, the fragment includes the opening so Kotlin can infer the parameter type. This covers direct forms such as `selected?.let { person ->`. More complex surrounding expressions and smart casts can still differ from whole-template analysis.

The lexer can group multiple positional arguments in one Kotlin span. Use `KteTemplateCallArguments` to give completion an individual expression range. Let Kotlin suggest instance members for the receiver in scope. Looking up the receiver name in the template signature can suggest properties from a shadowed parameter.

K2 expects the completion position to belong to a copy. IntelliJ can pass the original injected `KtCodeFragment` as both the position file and the original file. In this case `KteInjectedKotlinCompletionContributor` gives Kotlin the corresponding element in a transient fragment copy. Template imports go into the copy’s import metadata so K2 resolves real extensions, including aliases. KTE owns changes to the template’s import block.

K2 can suggest extensions that require a new import. Until KTE can apply the import and the receiver edit together, `KteCompletionLookupPolicy` checks extension functions and properties against the fragment’s Kotlin import scope. It resolves each suggested name once per request and checks the declaration’s qualified name, so aliases and same-named extensions from different packages remain distinct. Ordinary members pass through immediately. KTE leaves receiver matching to K2 and skips extensions in its supplemental suggestions.

IntelliJ can close the completion session before calling the insertion handler. If Kotlin receives the host file, it skips function call insertion. `KteKotlinFunctionInsertion` temporarily enables injection for that file, maps the editor and offsets into the fragment, and delegates to Kotlin. Only members and extensions already in scope use this path. Callable references such as `page::title` bypass KTE’s call and import edits.

Build 263 can leave the caret before newly inserted parentheses or a trailing lambda. The workaround moves the caret only when Kotlin left it at the original insertion point and added a recognized pair of delimiters. Check `KteNativeKotlinCompletionFunctionTest` on each supported IDE before removing the workaround. Plugin Verifier checks API compatibility, while these tests check the resulting text and caret position.

For changes to these rules, test both analysis and actual completion in `KteKotlinModelContractTest`. For edits, apply the lookup and compare the complete host document, including surrounding arguments and inline content delimiters.

## JTE mode boundary

The projection uses `gg.jte.TemplateOutput` and `gg.jte.Content`, the common JTE runtime interfaces. JTE's Plain mode generates those types. HTML mode generates `gg.jte.html.HtmlTemplateOutput` and `gg.jte.html.HtmlContent`. Most template expressions use common members, but mode-specific uses and content parameter types can produce different diagnostics. The plugin does not currently read a project's JTE content-mode configuration. Decide how to detect that configuration before claiming exact HTML-mode parity.

The fixture's actual-runtime check validates the common JTE interfaces used by the projection. It does not compare generated HTML and Plain Kotlin; mode-specific parity still needs a project-level check.

## Platform API boundary

`KteKotlinAnalysisContextService` selects the source module for both Kotlin representations. The contextual Kotlin PSI factory supplies the analysis context for the projection. KTE assigns the module to the projection with `setContextModule` and to the original completion fragment with `setRefinedContextModule`. K2 derives the completion copy's context from the original. Setting the copy's module independently can break implicit receivers such as `page.run { caption() }`. The model contract test checks insertion and navigation to the correct extension overload.

Diagnostics and extension completion open Kotlin analysis sessions through `KteKotlinAnalysisContextService.analyze`. Build 263 deprecates the underlying `AnalyzeKt.analyze` call. When dropping support for build 261, switch this call to `org.jetbrains.kotlin.analysis.api.session.AnalyzeKt`, available from build 262.

IntelliJ's injection registrar calls `KteFileViewProvider.getContentElementType` to apply the template data element type to injected files. The platform default returns `null`. Keep the override while this hook is experimental.

## Verification

Run these before changing projection or module setup:

```bash
./gradlew check verifyPlugin --no-daemon
```

The IDE fixture uses a 4 GiB test JVM heap. At 2 GiB, repeated K2 completion tests caused sustained garbage collection and hit IntelliJ's 100-second completion timeout.

In a real JTE Kotlin project, smoke-test these editor actions in both HTML and Plain configurations:

1. Change a template `@param` and a referenced child template's signature; diagnostics and navigation should refresh.
2. Change a Kotlin class used by a template without editing the template; diagnostics and member resolution should refresh.
3. Try a non-Boolean `@if`, an unsafe nullable access, a wrong child-template value type, an unknown named argument, and an excess positional argument. Errors should land on `.kte` text.
4. Complete a member inside an output expression and a loop, then apply the completion. The edit should affect only `.kte` source.
5. Navigate from a later expression to a parameter and an earlier local declaration; inspect Quick Documentation. Run Find Usages and rename on a template parameter.
6. Check a valid import, an unused explicit import, and its removal intention.

These manual checks complement the fixture tests. The fixture's actual-runtime check validates API signatures and Kotlin syntax, but does not compile the synthetic projection as a full JTE application.
