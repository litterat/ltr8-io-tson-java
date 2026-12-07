# Backlog — ltr8-unicode

Outstanding work on the Unicode module and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

- [ ] **No carried table can be re-derived or checked from the source tree.** `Xid`'s two exclusion lists,
  `NfkcCasefold`'s `DEFAULT_IGNORABLE`, `IdentifierStatus`'s `ALLOWED`, `Confusables`' `TABLE` and `JoiningControls`'
  seven range tables were derived from the Unicode 16.0 files offline, by a process the repository does not hold.
  The Javadoc says each was "verified against" its file, but no test reads a UCD file: `IdentifierStatusTest`,
  `ConfusablesTest` and `NfkcCasefoldTest` are spot checks, and only `IdnaPropertyTest` compares every code point,
  against IANA's Unicode 12.0 table. Each table matches its 16.0 file today over every code point (checked by a
  scratch program reading `DerivedCoreProperties.txt`, `PropList.txt`, `DerivedNormalizationProps.txt`,
  `IdentifierStatus.txt`, `confusables.txt`, `ArabicShaping.txt`, `DerivedCombiningClass.txt` and
  `IndicSyllabicCategory.txt`), so moving a version means rewriting them by hand. Add a generator that writes each
  table from the pinned files, and a test that compares every table, and `Xid` and `NfkcCasefold` over all
  1,112,064 code points, with the files.
- [ ] **Nothing checks or reports that the JDK's Unicode version is the tables'.** `Xid.UNICODE_VERSION` is the
  constant `"16.0"` whatever JDK runs. On JDK 26 (Unicode 17.0), `Xid.isStart` admits 4,647 code points 16.0's
  `XID_Start` does not, and `NfkcCasefold` differs from 16.0 at 29, while `IdentifierStatus`, `Confusables` and
  `JoiningControls` answer 16.0; on JDK 23 (Unicode 15.1), `Xid.isStart` refuses 4,302 that 16.0 admits. The
  module's 62 tests pass on JDK 23, 24 and 26 alike. Detect the JDK's Unicode version (a probe of a code point each
  version first assigns), and fail, or report the version actually answered, when it is not the tables'; which of the
  two is a ruling.
- [ ] **`Xid.isIdStart` and `Xid.isIdContinue` admit U+2E2F VERTICAL TILDE.** It is Pattern_Syntax, so it is in
  neither `ID_Start` nor `ID_Continue` (16.0, and 15.1 and 17.0 alike); the JDK documents its own Start as
  `ID_Start + U+2E2F`, kept for compatibility, and both methods return the JDK's answer while their Javadoc says
  "exactly". `IdentifierProfile.Base.ID` inherits it. `NOT_XID_START`'s Javadoc calls it `ID_Start \ XID_Start`
  with 24 members; that set has 23, and the list is the JDK's Start set less `XID_Start`. Subtract U+2E2F from both,
  with a test.
- [ ] **`RestrictionLevel` resolves scripts by Script, not Script_Extensions.** UTS #39 §5.1's resolved script set
  intersects each character's Script_Extensions, which the JDK does not expose; this reads `UnicodeScript.of` and
  skips Common, Inherited and Unknown. So `"a\u064B"` (Latin and ARABIC FATHATAN, Script Inherited, extensions Arab
  and Syrc) is single-script here and is not under §5.1, and `"\u0780\u0660"` (Thaana and ARABIC-INDIC DIGIT ZERO,
  extensions Arab, Thaa and Yezi) is refused here and is single-script under §5.1. `JoiningControls`' script check
  over a matched span has the same shape. Carry Script_Extensions as a table and compute §5.1's resolved set, with
  tests on both cases.
- [ ] **`Normalization`'s Javadoc promises an identity it does not keep.** It says `apply` and `holds` "return the
  input itself" when the text is in the form; `NFKC_CASEFOLD.apply` returns a new `String` for text beyond ASCII
  already folded (`NfkcCasefold.apply` always ends in `Normalizer.normalize`). `NFC.holds` calls
  `Normalizer.isNormalized` on every text, skipping `Nfc`'s allocation-free path. Return the input when the result
  equals it, route `NFC.holds` through the fast path, and pin both with `assertSame`.
- [ ] **Invalid input is answered, thrown or ignored, case by case, awaiting a ruling.** `JoiningControls.permitted`
  returns true for an index not at a joiner, where `IdnaProperty.contextual` returns false for a code point with no
  rule; `BidiRule.violation("")` throws `StringIndexOutOfBoundsException`; `IdnaProperty.of(-1)` is `DISALLOWED` and
  `IdnaProperty.of(0x110000)` is `UNASSIGNED`. Rule on one behaviour for a code point outside 0..10FFFF, an empty
  string and a broken precondition, and apply it to every public method, with tests.
- [ ] **The derived data carries no notice of its source's terms, awaiting a ruling.** The tables named in the first
  entry are data from the Unicode Character Database and UTS #39's data files, published under the Unicode License
  V3, which asks that its copyright and permission notice accompany copies of the data or appear in associated
  documentation. `src/test/resources/io/ltr8/unicode/idna-tables-12.0.0-properties.csv` is IANA registry data,
  dedicated CC0, which asks nothing. Decide where the Unicode notice goes, and add it.
- [ ] **The Javadoc speaks in one consumer's terms.** `Confusables.skeleton` explains its scan by "the schemaless
  tree path", `IdentifierProfile.invisible` keeps U+0020 as "how a name type holds words", `Normalization.NONE` is
  "the value", `ASCII_CASEFOLD` says the value "still compares in NFC, as every text value does", and
  `ConfusableNames.Collision.describe` tells the reader "one of them must be renamed", a policy. A reader who has
  never seen the format these describe cannot follow them. Restate each in this module's own terms.
- [ ] **Two tests say their sources hold no character beyond ASCII, and both do.** `IdnaPropertyTest`'s class
  comment and `BidiRuleTest`'s say every such character is an escape; both hold literal non-ASCII text, and
  `IdnaPropertyTest` holds literal U+200C and U+200D, which no reviewer can see. Write them as escapes.
