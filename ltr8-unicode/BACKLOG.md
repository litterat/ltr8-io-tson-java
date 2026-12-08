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
- [ ] **The library is tested on one Java, and five of its tests assume Unicode 16.0.** Once it is a repository of its
  own, compile for Java 21 and run the tests on Java 21 and on the latest Java, as `ltr8-iregex` does; here the build
  is Java 25's. Main and test sources compile with `--release 21` as they stand. On Java 21 (Unicode 15.0) five tests
  fail and on Java 26 (17.0) four. `UcdTablesTest`'s `XID_Start`, `XID_Continue` and NFKC_Casefold tests hold `Xid`
  and `NfkcCasefold`, which read the JDK, to the 16.0 files: hold each to the newest file at the code points the JDK
  assigns. From 15.0 to 18.0 the three change for an existing character only in 15.1, where `ID_Continue` and
  `XID_Continue` gain U+200C, U+200D, U+30FB and U+FF65, so a JDK of 15.0 is held to 15.0's file at those four.
  `UnicodeTest.theRuntimeIsTheJdksVersion` expects 16.0 on every Java. `UcdTablesTest.joiningTypesAreTheNewestFile`
  fails on Java 21 at U+1171E, `Mn` in 15.0 and `Mc` from 16.0: transparency reads the JDK's General_Category, so the
  test takes it from the detected version's `DerivedGeneralCategory.txt`. Not yet checked: `NfkcCasefold` on Java 21
  and 26 once its test reads the newest file; Javadoc under JDK 21; and any test on Java 23 (15.1) or the Java 28
  early-access build (18.0). The run that found this used a Gradle init script and edited no build file:
  `options.release = 21` on the compile tasks of `ltr8-unicode` and `ltr8-net`, and each test task's `javaLauncher`
  set to the JDK under test.

## Before a first release, on either side of the move

- [ ] **`Unicode.isXidContinue` and `isIdContinue` admit U+200C and U+200D on Java 21.** The two joiners are
  `ID_Continue` and `XID_Continue` from Unicode 15.1 (`DerivedCoreProperties.txt` lists `200C..200D` in 15.1 and not
  in 15.0), and `Xid` adds them whatever the JDK. So on a JDK of Unicode 15.0 the library answers 15.1's property
  while `Unicode.runtime()` reports 15.0, and no test catches it, `UcdTablesTest` comparing against 16.0. Add them to
  the two properties only where the JDK's version is 15.1 or later, which the `XID_Continue` test held to the detected
  version's file then covers. `IdentifierProfile` keeps admitting a joiner in §3.1.1.1's contexts on every version, as
  UAX #31's R1a allowed before 15.1, so that a name valid on Java 22 is valid on Java 21; a test holds that on both.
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

- [ ] **A data file is carried for a version only where a newer one says otherwise.** A file is kept at the newest
  version unless what is read from it changes for a character that already existed. `PropList.txt` and
  `DerivedNormalizationProps.txt` are carried at 16.0 and not 18.0: White_Space and Pattern_White_Space are identical
  from 15.0 to 18.0 and NFKC_Casefold changes only at new code points, so each becomes 18.0's, its test reading it at
  the code points the JDK assigns. 16.0's `ArabicShaping.txt`, `DerivedCombiningClass.txt` and
  `IndicSyllabicCategory.txt` are read by nothing and go. `DerivedCoreProperties.txt` is kept for 15.0 and 18.0 and
  dropped for 15.1, 16.0 and 17.0, which differ from 18.0 only at new code points. That is 5 MB of the 13 MB carried.
  `DerivedGeneralCategory.txt`, `IdentifierStatus.txt`, `confusables.txt` and `ScriptExtensions.txt` stay per version:
  the first is how a version is detected, and the rest change for existing characters. The rule then joins
  `ltr8-unicode/CLAUDE.md`'s invariants.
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
