# KTE for IntelliJ IDEA

Edit Kotlin [jte](https://jte.gg/) templates (`.kte`) with Kotlin completion,
navigation and diagnostics in IntelliJ IDEA.

This repository contains the standalone KTE plugin split from
[casid/jte-intellij](https://github.com/casid/jte-intellij). Java `.jte`
templates remain supported by the original jte plugin.

## Installation

Install [KTE from JetBrains Marketplace](https://plugins.jetbrains.com/plugin/32254-kte)
in IntelliJ IDEA 2026.1 or newer with the bundled Kotlin plugin enabled.

## Editing templates

- Use Quick Documentation and Find Usages on the name in an `@param`
  declaration. Rename respects loop and lambda parameters that shadow it.
- Complete Kotlin members and imported extensions inside expressions, loops
  and content blocks. Complete named arguments when calling another template.
- Use **Add @import** on an unresolved parameter type to choose an accessible
  class. Unused explicit imports get a warning and a removal action.
- Navigate to child templates and check calls for missing or duplicate
  arguments. Formatting, folding, brace matching and live templates are included.

## How Kotlin analysis works

KTE builds an in-memory Kotlin view of the whole template. This lets Kotlin
follow names across directives, including a loop or lambda inside content
passed to another template. KTE maps syntax, type, nullability and reference
errors back to the corresponding template text. Completion uses a scoped
Kotlin fragment at the caret. Edits stay in the `.kte` file.

### Current limitations

- Add an extension's `@import` before completing a call that needs it.
  KTE skips star imports when reporting unused imports.
- Semantic highlighting distinguishes parameters, locals and member accesses.
  Colors depend on the IDE scheme and some expressions still look alike.
- Complex expressions around inline content can produce different smart casts
  in completion and diagnostics.

The in-memory model uses JTE's common output and content interfaces. JTE HTML
mode generates narrower HTML interfaces, so mode-specific Kotlin may receive
different diagnostics. See [the model notes](docs/KTE_KOTLIN_MODEL.md) for the
architecture, verification commands and manual editor checks.
