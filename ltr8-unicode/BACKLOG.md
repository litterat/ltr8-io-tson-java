# Backlog — ltr8-unicode

Outstanding work on the Unicode module and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

## Before the module moves to its own repository

What a caller can see is settled while the callers build with it: a changed signature is one pull request here, and a
release there with a version change here once the module is a dependency. In order, since each answer shapes the
entries after it.

A check is written for the text that passes. The valid path allocates nothing and does the least work; a refusal may
allocate and be slow. The rule for invalid input is about refusals and keeps to it: `Optional.empty()` stays the answer
for valid text, a `Violation` is built only on a refusal, and a test added for invalid input costs valid input no
allocation.

Two rules make the library one a caller can find their way around. `Unicode` is the way in: every capability is
reached from it, a static method where the JDK answers or the value made holds no version, an instance method where
the version's tables are read; no other type takes a `Unicode` or has a public constructor or `of`. And a type is one
question a caller asks, named for the question and not for the section of a standard that answers it.

- [ ] **`RestrictionLevel` resolves scripts by Script, not Script_Extensions.** UTS #39 §5.1's resolved script set
  intersects each character's Script_Extensions, which the JDK does not expose; this reads `UnicodeScript.of` and
  skips Common, Inherited and Unknown. So `"a\u064B"` (Latin and ARABIC FATHATAN, Script Inherited, extensions Arab
  and Syrc) is single-script here and is not under §5.1, and `"\u0780\u0660"` (Thaana and ARABIC-INDIC DIGIT ZERO,
  extensions Arab, Thaa and Yezi) is refused here and is single-script under §5.1. `Unicode.joinerPermitted`'s
  script check over a matched span has the same shape. Carry Script_Extensions as a table and compute §5.1's resolved
  set, with tests on both cases. Script_Extensions changes for characters that already existed in each of 15.1, 16.0,
  17.0 and 18.0, so it is a table per version, as UTS #39's two are, and a `Unicode` answers from it. `TokenPolicy`
  (`tson-base`) judges by a `RestrictionLevel` and holds no `Unicode`, where `IdentifierPolicy` holds the one its
  names are judged by; decide then whether `ProcessorPolicy` holds the one both read. It comes before the move
  because it decides signatures: `scriptsOf` returns the union of Script values as a `Set<UnicodeScript>`, which a
  resolved script set is not, and returns the mutable `EnumSet` it built; `admits` has only its range form, `(text,
  from, to, alsoAdmitted)`, and wants one over a whole string.
- [ ] **Invalid input is answered, thrown or ignored, case by case.** `Unicode.joinerPermitted` returns true for an
  index not at a joiner, where `Idna.permitted` returns false for a code point with no rule; `Idna.bidiViolation("")`
  throws `StringIndexOutOfBoundsException`; `Idna.property(-1)` is `DISALLOWED` and `Idna.property(0x110000)` is
  `UNASSIGNED`. One rule for every public method, with a test for each case: input that is data never throws, and
  where a rule cannot hold the answer is the refusing one; a caller's error throws at once.
  - `null` is a `NullPointerException` at entry.
  - An `int` outside 0..10FFFF is no code point: a predicate answers false and `Idna.property` answers `DISALLOWED`,
    where `UNASSIGNED` says a later version may assign it.
  - An empty string has an answer, and a violation where the rule cannot hold on it: `Idna.bidiViolation("")` returns
    one, under `BIDI_RULE_1` with no index or a `Violation.Rule` of its own.
  - An index out of bounds is an `IndexOutOfBoundsException`.
  - An index in bounds that is not at a character the rule is about answers false, so `Unicode.joinerPermitted` is
    false off a joiner.
  - Text not in the form a method requires (NFC, for `Unicode.joinerPermitted` and `Idna.permitted`) stays a stated
    precondition, which a check on each call would undo: the answer is unspecified and is never an exception.
- [ ] **Properties the library carries are closed to its callers, awaiting a ruling.**
  `NfkcCasefold.isDefaultIgnorable` (Default_Ignorable_Code_Point), `IdnaDerivation.isWhiteSpace` (White_Space) and
  six predicates of `JoiningControls` (Joining_Type left, right and transparent, virama, a combining class other than
  0, `Indic_Syllabic_Category=Vowel_Dependent`) are package-private, though `UcdTablesTest` holds each to its file.
  `java.lang.Character` has none of them, and the JDK's regular expressions only White_Space; a caller asking whether
  a character is invisible wants the first. Script_Extensions joins them with the `RestrictionLevel` entry, and
  `Pattern_White_Space`, which the JDK lacks too, is eleven characters carried privately by `Lexer` (`tson-compiler`).
  Rule on which become public; each that does is a static method of `Unicode`. No named code point is added beyond
  `Unicode.ZWNJ` and `Unicode.ZWJ`, which the library has rules about.

## The move

- [ ] **The module becomes the library `io.ltr8:ltr8-unicode`, as `ltr8-iregex` did.** Its history is carried into
  the new repository, and it is published before anything here changes. Two things differ from `ltr8-iregex`.
  `tson-base` takes it as `api` and `requires transitive`, so its types are in TSON's own public signatures and a
  consumer of TSON meets the library's version. `ltr8-net` depends on it, so `ltr8-net` takes the published
  artifact here and moves after it. The root `CLAUDE.md`'s hard constraint, its module table and
  `design/modules.md` then name a second library.
- [ ] **The library is tested on one Java, and five of its tests assume Unicode 16.0.** Once it is a repository of its
  own, compile for Java 21 and run the tests on Java 21 and on the latest Java, as `ltr8-iregex` does; here the build
  is Java 25's. Main and test sources compile with `--release 21` as they stand. On Java 21 (Unicode 15.0) five tests
  fail and on Java 26 (17.0) four. `UcdTablesTest`'s `XID_Start`, `XID_Continue` and NFKC_Casefold tests hold `Xid`
  and `NfkcCasefold`, which read the JDK, to the 16.0 files: hold each to the files of the version `Unicode.runtime()`
  finds, which needs `DerivedNormalizationProps.txt` and `PropList.txt` for 15.0, 15.1, 17.0 and 18.0.
  `UnicodeTest.theRuntimeIsTheJdksVersion` expects 16.0 on every Java. `UcdTablesTest.joiningTypesAreTheNewestFile`
  fails on Java 21 at U+1171E, `Mn` in 15.0 and `Mc` from 16.0: transparency reads the JDK's General_Category, so the
  test takes it from the detected version's `DerivedGeneralCategory.txt`. Java 23 (15.1) and the Java 28 early-access
  build (18.0) have not been run.

## Before a first release, on either side of the move

- [ ] **`Unicode.isXidContinue` and `isIdContinue` admit U+200C and U+200D on Java 21.** The two joiners are
  `ID_Continue` and `XID_Continue` from Unicode 15.1 (`DerivedCoreProperties.txt` lists `200C..200D` in 15.1 and not
  in 15.0), and `Xid` adds them whatever the JDK. So on a JDK of Unicode 15.0 the library answers 15.1's property
  while `Unicode.runtime()` reports 15.0, and no test catches it, `UcdTablesTest` comparing against 16.0. Add them
  only where the JDK's version is 15.1 or later; the `XID_Continue` test held to the detected version's file then
  covers it.
- [ ] **`Unicode.isIdStart` and `isIdContinue` admit U+2E2F VERTICAL TILDE.** It is Pattern_Syntax, so it is in
  neither `ID_Start` nor `ID_Continue` (16.0, and 15.1 and 17.0 alike); the JDK documents its own Start as
  `ID_Start + U+2E2F`, kept for compatibility, and both methods return the JDK's answer while `Xid`'s Javadoc says
  "exactly". `IdentifierProfile.Base.ID` inherits it. Subtract U+2E2F from both, with a test.
- [ ] **`Normalization`'s Javadoc promises an identity it does not keep.** It says `apply` and `holds` "return the
  input itself" when the text is in the form; `NFKC_CASEFOLD.apply` returns a new `String` for text beyond ASCII
  already folded (`NfkcCasefold.apply` always ends in `Normalizer.normalize`). `NFC.holds` calls
  `Normalizer.isNormalized` on every text, skipping `Nfc`'s allocation-free path. Return the input when the result
  equals it, route `NFC.holds` through the fast path, and pin both with `assertSame`.
- [ ] **The derived data carries no notice of its source's terms, awaiting a ruling.** The generated tables of
  `io.ltr8.unicode.data` are data from the Unicode Character Database and UTS #39's data files, published under the
  Unicode License V3, which asks that its copyright and permission notice accompany copies of the data or appear in
  associated documentation. The files they are written from, in
  `src/tables/resources/io/ltr8/unicode/ucd/`, have it beside them as `license.txt`; the published jar and its
  documentation do not. `src/test/resources/io/ltr8/unicode/idna-tables-12.0.0-properties.csv` is IANA registry
  data, dedicated CC0, which asks nothing. Decide where the Unicode notice goes, and add it.
- [ ] **The published Javadoc documents `io.ltr8.unicode.data`.** The package is not exported and is not API, and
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
- [ ] **Three tests say their sources hold no character beyond ASCII, and all three do.** The class comments of
  `IdnaDerivationTest`, `BidiRuleTest` and `PunycodeTest` say every such character is an escape; each holds literal
  non-ASCII text, and `IdnaDerivationTest` holds literal U+200C and U+200D, which no reviewer can see. Write them as
  escapes.
