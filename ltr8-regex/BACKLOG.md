# Backlog — ltr8-regex

Outstanding work on the I-Regexp engine and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

Both sections are what stands between the module and its first release as a library of its own: the rulings its
owner has to make, then the work, in the order it is best done.

## Rulings needed before the first release

Each is a choice the first release fixes. A ruling takes its entry out, and what it asks for joins the work below.

- [ ] **The RFC's grammar quoted in `IRegexParser`.** Its Javadoc quotes RFC 9485 §3's ABNF productions (`i-regexp`,
  `branch`, `piece`, `atom`, `charClassExpr`, `range-quantifier`). The IETF Trust licenses ABNF definitions as Code
  Components under the Revised BSD License, which asks for its copyright notice. Carry the notice, or cite the
  sections and quote nothing.
- [ ] **The first release's version, coordinates and home.** The version here is the TSON revision's
  (`0.40.0-SNAPSHOT`), which says nothing about this library. To settle: its own version, that the coordinates stay
  `io.ltr8:ltr8-regex` and the module `io.ltr8.regex` (javac lints the digit ending `ltr8`), the repository's name and
  organisation, and where it publishes (Maven Central asks for signed artifacts and a POM naming scm and developers).

## Work before the first release, in order

- [ ] **Build for Java 21.** The source compiles unchanged with `javac --release 21`, main and tests, and the build
  here compiles every module for 25. The module's tests pass on a Java 21 runtime when its toolchain is set to 21
  from outside the build; what is left is a build that compiles it for 21 itself.
- [ ] **A little of the matcher is reached by no test of this module.** The module's tests cover 99% of lines and
  96% of branches (JaCoCo). Apart from invariant checks no input reaches, untested here: the growth of the closure
  stack past the program's size (`NfaProgram.IntBag.add`), which needs a pattern whose epsilon closure revisits
  enough instructions. Add a test that reaches it, or show that it cannot be reached and size the stack to fit.
- [ ] **The Javadoc states conformance in another specification's terms.** `package-info.java` presents itself as
  the conformance statement "[TSON-SCHEMA] §9 requires", compares with "the lexer" for XID, and says an engine reads
  patterns "out of untrusted schemas". State conformance against RFC 9485 alone. `build.gradle.kts`'s comment says
  "a matcher follows" and names its dependants.
- [ ] **Stand the module up in its own repository.** A build of its own (the Gradle wrapper, `java-library`,
  `maven-publish` carrying what the chosen repository asks for, compiled for Java 21) and CI on Java 21 and 25. The
  TSON implementation then takes it as a published dependency: `tson-atom` and `tson-schema` use it,
  `tson-compiler` declares it and uses no symbol of it, and that repository's `settings.gradle.kts`, `CLAUDE.md`
  ("no external runtime dependencies", the module table) and `design/modules.md` change with the move.
