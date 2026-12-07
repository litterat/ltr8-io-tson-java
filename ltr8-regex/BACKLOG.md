# Backlog — ltr8-regex

Outstanding work on the I-Regexp engine and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

- [ ] **`isDisjointFrom` is exponential in the worst case.** `RegexDisjointness` explores pairs of epsilon-closed
  state *sets*, a subset construction of both automata, so a pair whose languages are decided by a character far from
  the end costs 2^n configurations: `(a|b)*a(a|b){n}` against `(a|b)*b(a|b){n}` takes 64 ms at n = 12, 238 ms at 14
  and 1.2 s at 16. Emptiness of an intersection needs only reachability over pairs of single states, which is
  polynomial (states of one × states of the other × the elementary intervals). Explore state pairs instead, keeping
  the elementary-interval step, with a test that the pair above at n = 24 answers within a second.
- [ ] **The expansion limit is met at the first match, and `isDisjointFrom` has none.** A bounded quantifier is
  compiled by copying its atom, and `NfaProgram.Builder` refuses past 200,000 instructions, so `a{0,1000000}` and
  `(a{1000}){1000}` parse and then throw `IRegexSyntaxException` from `matches`, at position 0, which no caller of a
  match expects. `SymbolicNfa` copies the same way with no limit: `(a{1000}){1000}` against `b` builds a million
  states and answers. Judge the expanded size once, at `parse`, from the tree (a repeat multiplies its atom's size),
  refusing there with the position of the quantifier that crosses the limit, so that neither later call can fail;
  with tests at the limit and one past it, for both calls.
- [ ] **A lone surrogate in the input is matched as a character.** RFC 9485 matches sequences of Unicode scalar
  values, and a Java `String` may hold an unpaired surrogate. `matches` takes it as one code point of category `C`,
  so `.`, `\p{C}` and `[^a]` match `"\uD800"`, and `CodePointSet` spans `[0, 0x10FFFF]` with the surrogates in, so
  `\p{C}` and `[^\p{Cc}\p{Cf}\p{Cn}\p{Co}]` are reported not disjoint though no Unicode string matches both. Rule on
  it, refusing such input or never matching it, and make the matcher and the disjointness agree, with a test for each.
- [ ] **Much of the matcher and the parser is reached by no test of this module.** The module's tests (15 cases)
  cover 88% of lines and 78% of branches (JaCoCo); the rest is exercised, if at all, by the tests of the modules that
  use it, which stay behind when this one leaves. Untested here:
  - a class holding a single character or a category, `[a_]` or `[\p{L}_]`, matched (`NfaProgram.memberPredicate`);
  - the escapes `\n`, `\r`, `\t`, and any escape inside a class, `[\]\-\\]` (`IRegexParser.singleCharEsc`, `ccChar`);
  - 32 of the 36 categories: only `Lu`, `Ll`, `Nd` and the group `L` are ever evaluated (`UnicodeCategories`);
  - the refusals of an out-of-order class range (`[z-a]`), a quantity above `Integer.MAX_VALUE`, and the expansion
    limit;
  - a second `matches` on one `IRegex` reusing its compiled program, and `pattern()`, `toString()` and
    `IRegexSyntaxException.pattern()`.

  Add a test for each, and one per category against a code point stable across Unicode versions.
- [ ] **Much of `isDisjointFrom` is reached by no test.** `IRegexDisjointnessTest` never puts a bounded repeat with
  `max > min` (`a{2,4}`, `a?`), a group, the empty pattern or an empty branch, a negated class, a `\P{..}`, or a class
  holding a single character or a category through it (`SymbolicNfa.optional`, `chain` of nothing, `charClassSet`,
  `memberSet`), and no case revisits a configuration, so the search's termination over a cycle that ends disjoint
  (`(ab)+` against `(ab)*a`) is unshown. Add cases for each.
- [ ] **No test holds `matches` and `isDisjointFrom` to one language.** They are two constructions over the same
  tree (`NfaProgram` with predicates, `SymbolicNfa` with interval sets), and nothing checks they agree. Add a test
  over a corpus of pattern pairs: where two patterns are not disjoint, a witness string both match; where they are,
  none of a set of generated strings matches both.
- [ ] **`CodePointSet.intersection` is never called.** The disjointness step tests membership per representative
  code point and needs no intersection. Remove it, or use it, with a test.
- [ ] **The Javadoc states conformance in another specification's terms.** `package-info.java` presents itself as
  the conformance statement "[TSON-SCHEMA] §9 requires" and discusses "[TSON-SCHEMA] §5.4"; `IRegex` repeats both;
  `RegexNode` names "the choice-disjointness and constrained-decoding backends"; `RegexDisjointness` names "the
  resolver's §5.4 disjointness derivation"; `UnicodeCategories` and `package-info` compare with "the lexer" and "the
  rest of this library" for XID and NFC; `IRegexSyntaxException` cites "the rest of the read/parse stack"; and
  `IRegexDisjointnessTest` calls the method the building block for §5.4 choice disjointness, which `package-info`
  denies. State conformance against RFC 9485 alone. Two sentences are also untrue: `IRegexSyntaxException` lists "an
  anchor used as an assertion" among the refusals, though `^` and `$` are literals, and `IRegex.parse` says it returns
  the AST, though it returns an `IRegex`. `build.gradle.kts`'s comment says "a matcher follows" and names its
  dependants.
