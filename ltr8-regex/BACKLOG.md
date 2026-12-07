# Backlog — ltr8-regex

Outstanding work on the I-Regexp engine and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

Both sections are what stands between the module and its first release as a library of its own: the rulings its
owner has to make, then the work, in the order it is best done.

## Rulings needed before the first release

Each is a choice the first release fixes. A ruling takes its entry out, and what it asks for joins the work below.

- [ ] **The first release's version, coordinates and home.** The version here is the TSON revision's
  (`0.40.0-SNAPSHOT`), which says nothing about this library. To settle: its own version; whether the artifact
  takes the name of the module and the package, which are `io.ltr8.iregex` (javac lints the digit ending `ltr8`)
  while the artifact is `io.ltr8:ltr8-regex`; the repository's name and organisation; and where it publishes (Maven
  Central asks for signed artifacts and a POM naming scm and developers).

## Work before the first release, in order

- [ ] **A large program's `matches` allocates in proportion to the program, not the input.** A program of more than
  256 stopping instructions or 1,024 in all is matched by thread lists, and each call allocates one `int` array of
  four times its length, 3.2 MB at the limit of 200,000 instructions, even for an input that fails at its first
  character. Growing the arrays with the instructions a match reaches was measured: it cuts that call to 416 bytes
  but makes the worst case three times slower (0.48 to 1.5 seconds per 1,000 characters at the limit), the step loop
  no longer holding its arrays fixed. What is wanted is a lazy scheme that keeps them fixed, or a ruling that the
  allocation stands. Scratch kept per thread was measured too, and costs a busy flag (a category source may match
  from within a match), a way round virtual threads and a cap on what a thread keeps.

- [ ] **Build for Java 21.** The source compiles unchanged with `javac --release 21`, main and tests, and the build
  here compiles every module for 25. The module's tests pass on a Java 21 runtime when its toolchain is set to 21
  from outside the build; what is left is a build that compiles it for 21 itself.
- [ ] **Stand the module up in its own repository.** A build of its own (the Gradle wrapper, `java-library`,
  `maven-publish` carrying what the chosen repository asks for, compiled for Java 21) and CI on Java 21 and 25. The
  TSON implementation then takes it as a published dependency: `tson-atom` and `tson-schema` use it,
  `tson-compiler` declares it and uses no symbol of it, and that repository's `settings.gradle.kts`, `CLAUDE.md`
  ("no external runtime dependencies", the module table) and `design/modules.md` change with the move.
