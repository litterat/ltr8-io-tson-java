# Backlog — ltr8-regex

Outstanding work on the I-Regexp engine and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

Both sections are what stands between the module and its first release as a library of its own: the rulings its
owner has to make, then the work, in the order it is best done.

## Rulings needed before the first release

Each is a choice the first release fixes. A ruling takes its entry out, and what it asks for joins the work below.

- [ ] **The first release's version, coordinates and home.** The version here is the TSON revision's
  (`0.40.0-SNAPSHOT`), which says nothing about this library. To settle: its own version; whether the artifact
  and the module take the package's name, which is `io.ltr8.iregex` while they are `io.ltr8:ltr8-regex` and
  `io.ltr8.regex` (javac lints the digit ending `ltr8`); the repository's name and organisation; and where it
  publishes (Maven Central asks for signed artifacts and a POM naming scm and developers).

## Work before the first release, in order

- [ ] **`matches` allocates in proportion to the program, not the input.** Each call allocates four `int` arrays as
  long as the compiled program (the seen marks, both thread lists and the closure stack), 3.2 MB for a pattern at
  the limit of 200,000 instructions, even to test an empty string. Either size the lists lazily, growing them with
  the threads a match actually reaches, or keep scratch arrays per thread for reuse, which an immutable, shared
  `IRegex` has to do without making a call depend on the last.

- [ ] **Build for Java 21.** The source compiles unchanged with `javac --release 21`, main and tests, and the build
  here compiles every module for 25. The module's tests pass on a Java 21 runtime when its toolchain is set to 21
  from outside the build; what is left is a build that compiles it for 21 itself.
- [ ] **Stand the module up in its own repository.** A build of its own (the Gradle wrapper, `java-library`,
  `maven-publish` carrying what the chosen repository asks for, compiled for Java 21) and CI on Java 21 and 25. The
  TSON implementation then takes it as a published dependency: `tson-atom` and `tson-schema` use it,
  `tson-compiler` declares it and uses no symbol of it, and that repository's `settings.gradle.kts`, `CLAUDE.md`
  ("no external runtime dependencies", the module table) and `design/modules.md` change with the move.
