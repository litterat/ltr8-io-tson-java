# Backlog — ltr8-regex

Outstanding work on the I-Regexp engine and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

Both sections are what stands between the module and its first release as a library of its own: the rulings its
owner has to make, then the work, in the order it is best done.

## Rulings needed before the first release

Each is a choice the first release fixes. A ruling takes its entry out, and what it asks for joins the work below.

- [ ] **Whether the syntax tree is exported.** `RegexNode` with its nine records, `RegexCategory` and `IRegex.ast()`
  are public, and no code outside the module names any of them. Exported, they fix the grammar's internal shape
  (`Group` as a node, `OptionalInt`, `int` code points); their constructors check nothing (`Repeat` with `min > max`,
  `ClassRange` with `low > high`), and a tree built by hand cannot be compiled, `IRegex`'s constructor being private.
  Recommended: not exported in the first release, since exporting later breaks no caller and withdrawing does.
- [ ] **Whether `\p{..}` follows the running JDK's Unicode version or one this module pins.**
  `UnicodeCategories.matches` asks `Character.getType`, so a pattern's answer moves with the JDK: Unicode 15.0 on
  Java 21, 16.0 on 25, 17.0 on 26, where `\p{Lu}` matches U+16EA0 on 26 and not on 25. A general-category table
  generated from one UCD version, with that version exposed as a constant, gives one answer on every JDK and in every
  port, for the cost of the table, its generator and a regeneration at each Unicode release. `ltr8-unicode` faces the
  same choice for the properties it takes from the JDK, and the two are best ruled together.
- [ ] **What a lone surrogate in the input is.** RFC 9485 matches sequences of Unicode scalar values, and a Java
  `String` may hold an unpaired surrogate. `matches` takes it as one code point of category `C`, so `.`, `\p{C}` and
  `[^a]` match `"\uD800"`. Recommended: an input holding one matches no pattern, which is total and needs no new
  exception. With a test.
- [ ] **What `IRegexSyntaxException.position()` counts and points at.** It counts code points, and points
  inconsistently: `\d` reports 1 (the `d`, not the backslash), `[z-a]` 4 (past the `a`), `a{2,1}` 5 (the `}`) and
  `\p{IsGreek}` 11 (past the end). Recommended: the code-point index of the first code point of the refused
  construct, stated in the Javadoc.
- [ ] **The expansion limit: its value, who sets it, and what crossing it throws.** `NfaProgram.Builder` refuses past
  200,000 instructions, a private constant, with an `IRegexSyntaxException` though the pattern's syntax is sound.
  RFC 9485 §8 lets an implementation limit range quantifiers. Recommended: one fixed, documented limit and the one
  exception type in the first release; an overload of `parse` taking a limit is an addition that can follow.
- [ ] **The names.** `IRegex` reads as an interface's name to a Java or C# reader, and the RFC's own word is
  "I-Regexp"; five files of the TSON implementation name the class. Recommended: keep `IRegex` in Java and let each
  port take the name its language expects.
- [ ] **What makes two `IRegex` equal, and what `toString` returns.** Equality is identity, and `toString` returns
  `IRegex[<pattern>]`. Recommended: equal by pattern, so a parsed pattern is a cache key, and `toString` returning the
  pattern as `java.util.regex.Pattern`'s does.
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
  here compiles every module for 25. Compile this module for 21 and run its tests on a Java 21 runtime, which nothing
  has yet done.
- [ ] **The expansion limit is met at the first match, not at `parse`.** A bounded quantifier is compiled by copying
  its atom, on the first `matches`, so `a{0,1000000}` and `(a{1000}){1000}` parse and then throw
  `IRegexSyntaxException` from `matches`, at position 0, which no caller of a match expects. Judge the expanded size
  once, at `parse`, from the tree (a repeat multiplies its atom's size), refusing there with the position of the
  quantifier that crosses the limit, so that `matches` cannot fail; with tests at the limit and one past it.
- [ ] **The public API promises more than a first release should.** Apart from what the rulings above decide:
  - `matches(String)` takes `CharSequence`, a change that breaks compiled callers once made later;
  - `IRegexSyntaxException`'s constructor is public and nothing outside the module builds one, so it becomes
    package-private;
  - the exception offers its reason without the location: `getMessage()` appends ` (at position N in "…")`, so a
    caller that words its own message repeats the pattern;
  - `IRegex` states that it is immutable and safe to share between threads, which holds: its lazily compiled program
    is set by a benign race over a class whose every field is final.
- [ ] **Much of the matcher and the parser is reached by no test of this module.** The module's tests cover 87% of
  lines and 74% of branches (JaCoCo); the rest is exercised, if at all, by the tests of the modules that use it, which
  stay behind when this one leaves. Untested here:
  - a class holding a single character or a category, `[a_]` or `[\p{L}_]`, matched (`NfaProgram.memberPredicate`);
  - the escapes `\n`, `\r`, `\t`, and any escape inside a class, `[\]\-\\]` (`IRegexParser.singleCharEsc`, `ccChar`);
  - 32 of the 36 categories: only `Lu`, `Ll`, `Nd` and the group `L` are ever evaluated (`UnicodeCategories`);
  - the refusals of an out-of-order class range (`[z-a]`), a quantity above `Integer.MAX_VALUE`, and the expansion
    limit;
  - a second `matches` on one `IRegex` reusing its compiled program, and `pattern()`, `toString()` and
    `IRegexSyntaxException.pattern()`.

  Add a test for each, and one per category against a code point stable across Unicode versions.
- [ ] **The Javadoc states conformance in another specification's terms.** `package-info.java` presents itself as
  the conformance statement "[TSON-SCHEMA] §9 requires", and `IRegex` repeats it; `RegexNode` names "a
  constrained-decoding backend"; `UnicodeCategories` and
  `package-info` compare with "the lexer" and "the rest of this library" for XID and NFC; and
  `IRegexSyntaxException` cites "the rest of the read/parse stack". State conformance against RFC 9485 alone. Two
  sentences are also untrue: `IRegexSyntaxException` lists "an anchor used as an assertion" among the refusals, though
  `^` and `$` are literals, and `IRegex.parse` says it returns the AST, though it returns an `IRegex`.
  `build.gradle.kts`'s comment says "a matcher follows" and names its dependants.
- [ ] **Stand the module up in its own repository.** A build of its own (the Gradle wrapper, `java-library`,
  `maven-publish` carrying what the chosen repository asks for, compiled for Java 21) and CI on Java 21 and 25. The
  TSON implementation then takes it as a published dependency: `tson-atom` and `tson-schema` use it,
  `tson-compiler` declares it and uses no symbol of it, and that repository's `settings.gradle.kts`, `CLAUDE.md`
  ("no external runtime dependencies", the module table) and `design/modules.md` change with the move.
