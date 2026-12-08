# Backlog — ltr8-unicode

Outstanding work on the Unicode module and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

## The move

- [ ] **The module becomes the library `io.ltr8:ltr8-unicode`, as `ltr8-iregex` did.** Its history is carried into
  the new repository, and it is published before anything here changes. Two things differ from `ltr8-iregex`.
  `tson-base` takes it as `api` and `requires transitive`, so its types are in TSON's own public signatures and a
  consumer of TSON meets the library's version. `ltr8-net` depends on it, so `ltr8-net` takes the published
  artifact here and moves after it. The root `CLAUDE.md`'s hard constraint, its module table and
  `design/modules.md` then name a second library.
- [ ] **The library is tested on one Java, and four of its tests assume Java 25.** Once it is a repository of its own,
  compile for Java 21 and run the tests on Java 21 and on the latest Java, as `ltr8-iregex` does; here the build is
  Java 25's. Main sources compile with `--release 21`; test sources do not, `UnicodeTest` naming
  `UnicodeScript.TULU_TIGALARI`, a constant of Java 24. `UnicodeTest.theRuntimeIsTheJdksVersion` expects 16.0 on every
  Java, and `UnicodeTest.aScriptTheJdkCannotNameIsDropped` fails on the Java 28 early-access build, which names
  Proto-Cuneiform. With `UnicodeTest` left out, Java 21 fails one test,
  `RestrictionLevelTest.aForcedVersionJudgesByItsOwnScriptExtensions`, which needs a JDK whose Script knows
  Tulu-Tigalari, Java 24 or later. Java 23 and 26 passed every test before `RestrictionLevelTest` existed and have not
  run since. Not yet checked: Javadoc under JDK 21. The runs used a Gradle init script and edited no build file:
  `options.release = 21` on `ltr8-unicode`'s compile tasks, and each test task's `javaLauncher` set to the JDK under
  test.

## Before a first release, on either side of the move

- [ ] **A Start set emptied by `exclude` still builds.** `Builder.incoherence()` reports an empty Start set only for
  base `NONE` with nothing added, so `startBase(NONE).startAdd("a").exclude("a")` builds a profile that admits no
  identifier, and so does a base whose every member is excluded where that can be decided. Report the first as
  `EMPTY_START_SET`: the additions less the exclusions are empty.
- [ ] **`Unicode.isIdStart` and `isIdContinue` admit U+2E2F VERTICAL TILDE.** It is Pattern_Syntax, so it is in
  neither `ID_Start` nor `ID_Continue` (16.0, and 15.1 and 17.0 alike); the JDK documents its own Start as
  `ID_Start + U+2E2F`, kept for compatibility, and both methods return the JDK's answer while `Xid`'s Javadoc says
  "exactly". `IdentifierProfile.Base.ID` inherits it. Subtract U+2E2F from both, with a test.
- [ ] **`Normalization`'s Javadoc promises an identity it does not keep.** It says `apply` and `isNormalized` "return the
  input itself" when the text is in the form; `NFKC_CASEFOLD.apply` returns a new `String` for text beyond ASCII
  already folded (`NfkcCasefold.apply` always ends in `Normalizer.normalize`). `NFC.isNormalized` calls
  `Normalizer.isNormalized` on every text, skipping `Nfc`'s allocation-free path. Return the input when the result
  equals it, route `NFC.isNormalized` through the fast path, and pin both with `assertSame`.
- [ ] **The derived data carries no notice of its source's terms, awaiting a ruling.** The generated tables of
  `io.ltr8.unicode.identifier.data` are data from the Unicode Character Database and UTS #39's data files, published
  under the Unicode License V3, which asks that its copyright and permission notice accompany copies of the data or
  appear in associated documentation. The files they are written from, in
  `src/tables/resources/io/ltr8/unicode/identifier/ucd/`, have it beside them as `license.txt`; the published jar and
  its documentation do not. Decide where the Unicode notice goes, and add it.
- [ ] **The published Javadoc documents `io.ltr8.unicode.identifier.data`.** The package is not exported and is not API, and
  the javadoc task is given every source file, so its public lookups appear beside the API's. Leave the package out
  of the published Javadoc.
- [ ] **The Javadoc speaks in one consumer's terms.** `IdentifierProfile.invisible` keeps U+0020 as "how a name
  type holds words", `Normalization.NONE` is "the value", and `ASCII_CASEFOLD` says the value "still compares in
  NFC, as every text value does". A reader who has never seen the format these describe cannot follow them. Restate
  each in this module's own terms.

## At any time

- [ ] **A forced version does not reach General_Category.** `ltr8-iregex` takes a function from a code point to its
  `Character.getType` constant (`IRegex.parse(String, IntUnaryOperator)`), so that a caller can judge `\p{..}` by one
  Unicode version on every Java, and carries no table. This library carries `DerivedGeneralCategory.txt` for every
  version, to detect the JDK's, and offers no lookup. Generate a table per version, about 4,100 runs each, which
  `UcdTablesTest` holds to its file, and add `Unicode.generalCategories()`, an instance method returning the one
  `IntUnaryOperator` of its `Unicode`, since `IRegex` compares sources by `equals`. A forced version then changes UTS
  #39's two tables and this lookup, and the library's own algorithms still read the JDK, which `CLAUDE.md` and
  `Unicode`'s Javadoc must say. It pays off when TSON's five `IRegex.parse` calls (`TextParser`, `EmailParser`,
  `UriParser`, `RegexParser`, `TextType`) pass it, and those hold no `Unicode` today.
- [ ] **Four tests say their sources hold no character beyond ASCII, and all four do.** The class comments of this
  module's `InvalidInputTest` and of `ltr8-net`'s `IdnaDerivationTest`, `BidiRuleTest` and `PunycodeTest`
  (`ltr8-net/src/test/java/io/ltr8/net/`, which has no backlog of its own) say every such character is an escape;
  each holds literal non-ASCII text, and `InvalidInputTest` and `IdnaDerivationTest` hold literal U+200C and U+200D,
  which no reviewer can see. Write them as escapes.
- [ ] **A tokenizer has no call for where an identifier ends.** `IdentifierProfile` exposes `isStart`, `isContinue`
  and `isMedial`, and a scanner writes the loop over them. Add `int identifierEnd(String text, int from)`: the end of
  the longest identifier at `from`, or `from` where there is none.
- [ ] **`Normalization` is not a `UnaryOperator<String>`.** `apply(String)` has the signature already; implementing
  the interface lets a form stand wherever a function over text is wanted, as in `stream.map(NFKC_CASEFOLD)`.
- [ ] **A `ConfusableScope` cannot be asked without being added to.** Add a lookup that answers the earlier look-alike
  of a candidate name and leaves the scope as it was, and `size()`.
- [ ] **`Unicode` has no `latest()` and no `nfkc`.** A caller wanting the same answer on every Java names a
  `UnicodeVersion` constant and edits it at each release; `Unicode.latest()` is the newest version carried.
  `Unicode.nfc` and `nfkcCasefold` have no `nfkc` beside them.
