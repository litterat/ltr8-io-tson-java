# Backlog — ltr8-unicode

Outstanding work on the Unicode module and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

## Before the module moves to its own repository

What a caller can see is settled while the callers build with it: a changed signature is one pull request here, and
a release there with a version change here once the module is a dependency. In order, since each answer shapes the
steps after it.

A check is written for the text that passes. The valid path allocates nothing and does the least work; a refusal
may allocate and be slow. Steps 4 and 9 are both about refusals and both keep to it: `Optional.empty()` stays the
answer for valid text, a violation and its message are built only on a refusal, and a test added for invalid input
costs valid input no allocation.

1. [ ] **The two UTS #39 tables answer Unicode 16.0 where they should follow the running JDK.** `confusables.txt` and
   `IdentifierStatus.txt` change for characters that already existed, so each is carried for every version from 15.0
   to 18.0, which Java 21 to 28 ship, and `Uts39Tables.VERSION` fixes the pair answered from at 16.0. Answer from the
   pair of the JDK's version unless the caller forces another. Forcing a version changes those two tables and nothing
   else: Script, General_Category and normalization stay the JDK's, and the Javadoc says so. `Confusables.skeleton`,
   `ConfusableNames`, `IdentifierStatus.isAllowed` and `IdentifierProfile.restrictedCharacter` are static or hold no
   version, so a forced one is an object configured once: `Unicode.runtime()` and `Unicode.ofVersion(UnicodeVersion)`,
   the second over an enum of the versions carried, each give a `Unicode` whose instance methods answer from that
   version's pair, and `ConfusableNames` and `restrictedCharacter` take it. `UcdTablesTest` holds `Xid`,
   `NfkcCasefold` and those public predicates to the 16.0 files, so until the tables follow the JDK it passes only on
   a JDK of Unicode 16.0, which this build's Java 25 is. The main sources compile for Java 21 (`javac --release 21`);
   the build compiles and tests on 25 alone.
2. [ ] **Nothing detects the JDK's Unicode version.** Today on JDK 26 (Unicode 17.0), `Xid.isStart` admits 4,647
   code points 16.0's `XID_Start` does not, and `NfkcCasefold` differs from 16.0 at 29, while `IdentifierStatus`
   and `Confusables` answer 16.0; on JDK 23 (Unicode 15.1), `Xid.isStart` refuses 4,302 that 16.0
   admits. `UcdTablesTest` would fail on either, and the build runs on Java 25 alone. The JDK has no public method
   that states its version, and one code point does not prove it: an update release may carry a character of a later
   version, as the updates of Java 8 and 11 took U+32FF, the Reiwa era sign of Unicode 12.1. The six JDKs installed
   here (Oracle 21, 25 and 26, Temurin 23 and 24, the OpenJDK 28 early-access build) each agree with exactly one
   version's `DerivedGeneralCategory.txt` and `Scripts.txt` at every code point, and differ from the nearest other
   version at 627 or more. So detect by General_Category over every code point, against a fingerprint of each
   carried version: an exact match is the version, and no match is the nearest version with a warning. A JDK newer
   than every table, as Java 28's early-access build (Unicode 18.0) is to a library at 17.0, answers from the newest
   tables and warns; the library has no logging dependency, and `System.Logger` needs none. A forced version wins
   over detection. The README's "Unicode version" section says how the version is found, what a JDK that matches
   none gets and how to force one, in the same change.
3. [ ] **One constant on one property's class stands for two versions.** `Xid.UNICODE_VERSION` is what four other
   classes' Javadoc cites, and step 1 leaves two facts where it is one: the JDK's Unicode version, which `HostName`
   (`ltr8-net`) quotes for an unassigned code point, and the version of the UTS #39 tables answered from, which
   `ProcessorPolicy` (`tson-base`) reports. They differ when a version is forced or the JDK is the newer, and neither
   is a constant or `Xid`'s. `Xid.ZWNJ` and `Xid.ZWJ` are public there too, read by `IdentifierProfile`,
   `IdnaProperty` and `JoiningControls` and by no caller outside. A `Unicode` states the version it answers from
   (`version()`), and the two joiners move, public still, to `JoiningControls`, the class that is about them.
4. [ ] **A violation is a sentence and nothing else.** `IdentifierProfile.check` and `restrictedCharacter` and
   `BidiRule.violation` return `Optional<String>`, and `incoherence` a `List<String>`. `check` refuses for seven
   reasons, and a caller tells them apart, or finds the code point and its index, only by reading a message the
   README says is not a format to parse. Return a value, `Violation(rule, index, codePoint, message)`: `rule` is an
   enum of the reasons a check refuses (`check`'s seven, `restrictedCharacter`'s one, RFC 5893's six conditions);
   `index` and `codePoint` are -1 where a refusal has no place, as an empty identifier or text not in its form has
   none; `message` is today's sentence, unchanged, and stated to be outside the contract. `incoherence` returns the
   same type. The five callers in main code (`IdentifierGrammar`, `IdentifierParser`, `IdentifierPolicy`,
   `IdentifierType`, `HostName`) read `message()`, and the tests in `tson`, `tson-atom`, `tson-base` and
   `tson-compiler` that hold its words stand as they are.
5. [ ] **A profile can be built and not read.** `IdentifierProfile` has no accessor for its bases, its four sets or
   its form, and no `toString`, so `IdentifierType` (`tson-schema`) keeps all seven as fields of its own and builds
   a profile on each `profile()` call. `of` takes seven positional arguments, four of them adjacent `String`s
   (`startAdd`, `continueAdd`, `medial`, `exclude`) that transpose without a compile error; the README's example
   labels them in a comment. `hashCode` reads four of the seven fields `equals` compares. Add the accessors and
   `toString`, a way to build that names each set, beside `of`, and a `hashCode` over what `equals` reads.
6. [ ] **Two public members hold one caller's rule.** `IdentifierProfile.separates(cp)` hard-codes `_` and defines
   the segments "a per-segment restriction level judges"; no Unicode standard states a segment, and the rule is
   `IdentifierPolicy`'s (`tson-base`), its one caller. `ConfusableNames.Collision.describe()` is a diagnostic's
   clause, ending "one of them must be renamed", called from `ArrayDiagnostics`, `MapDiagnostics`, `TsonSchemaLinker`
   and `SchemalessTreeReader`. Both break this module's "no policy". Move each to its callers.
7. [ ] **One operation has two names, and one kind of method has four.** NFC is `Nfc.of(text)` and
   `Normalization.NFC.apply(text)`; the fold is `NfkcCasefold.apply` and `isFolded`, and
   `Normalization.NFKC_CASEFOLD.apply` and `holds`. Whether a contextual character stands where its rule permits is
   `JoiningControls.permitted(text, index)` and `IdnaProperty.contextual(label, index)`. A refusal comes from
   `check`, `violation`, `restrictedCharacter` and `incoherence`. Choose one word for each and rename; `Nfc.of` alone
   has 29 calls in the main code of six modules here, so the rename is one for the IDE.
8. [ ] **`RestrictionLevel` resolves scripts by Script, not Script_Extensions.** UTS #39 §5.1's resolved script set
   intersects each character's Script_Extensions, which the JDK does not expose; this reads `UnicodeScript.of` and
   skips Common, Inherited and Unknown. So `"a\u064B"` (Latin and ARABIC FATHATAN, Script Inherited, extensions Arab
   and Syrc) is single-script here and is not under §5.1, and `"\u0780\u0660"` (Thaana and ARABIC-INDIC DIGIT ZERO,
   extensions Arab, Thaa and Yezi) is refused here and is single-script under §5.1. `JoiningControls`' script check
   over a matched span has the same shape. Carry Script_Extensions as a table and compute §5.1's resolved set, with
   tests on both cases. Script_Extensions changes for characters that already existed in each of 15.1, 16.0, 17.0
   and 18.0, so it is a table per version, as step 1's two are. It comes before the move because it decides
   signatures: `scriptsOf` returns the union of Script values as a `Set<UnicodeScript>`, which a resolved script set
   is not, and returns the mutable `EnumSet` it built; `admits` has only its range form,
   `(text, from, to, alsoAdmitted)`, and wants one over a whole string.
9. [ ] **Invalid input is answered, thrown or ignored, case by case.** `JoiningControls.permitted` returns true for
   an index not at a joiner, where `IdnaProperty.contextual` returns false for a code point with no rule;
   `BidiRule.violation("")` throws `StringIndexOutOfBoundsException`; `IdnaProperty.of(-1)` is `DISALLOWED` and
   `IdnaProperty.of(0x110000)` is `UNASSIGNED`. One rule for every public method, with a test for each case: input
   that is data never throws, and where a rule cannot hold the answer is the refusing one; a caller's error throws
   at once.
   - `null` is a `NullPointerException` at entry. `IdentifierProfile.of` checks its `Base`s and its form when it
     builds, where today the first check does.
   - An `int` outside 0..10FFFF is no code point: a predicate answers false and `IdnaProperty.of` answers
     `DISALLOWED`, where `UNASSIGNED` says a later version may assign it.
   - An empty string has an answer, and a violation where the rule cannot hold on it: `BidiRule.violation("")`
     returns one.
   - An index out of bounds is an `IndexOutOfBoundsException`.
   - An index in bounds that is not at a character the rule is about answers false, so `JoiningControls.permitted`
     is false off a joiner.
   - Text not in the form a method requires (NFC, for `permitted` and `contextual`) stays a stated precondition,
     which a check on each call would undo: the answer is unspecified and is never an exception.
10. [ ] **Properties the library carries are closed to its callers, awaiting a ruling.**
    `NfkcCasefold.isDefaultIgnorable` (Default_Ignorable_Code_Point), `IdnaProperty.isWhiteSpace` (White_Space) and
    six predicates of `JoiningControls` (Joining_Type left, right and transparent, virama, a combining class other
    than 0, `Indic_Syllabic_Category=Vowel_Dependent`) are package-private, though `UcdTablesTest` holds each to its
    file. `java.lang.Character` has none of them, and the JDK's regular expressions only White_Space; a caller asking
    whether a character is invisible wants the first. Script_Extensions joins them with step 8, and
    `Pattern_White_Space`, which the JDK lacks too, is eleven characters carried privately by `Lexer`
    (`tson-compiler`). Rule on which become public; each that does is a static method of `Unicode` (step 11). No named
    code point is added beyond the two joiners, which the library has rules about.
11. [ ] **Five public classes hold one or two static methods each.** `Xid`, `IdentifierStatus`, `Nfc`, `NfkcCasefold`
    and `Confusables` are a property or a mapping apiece, and a caller finds each by knowing its class. Put them
    behind one class, `Unicode`: a static method where the JDK answers and no version setting changes it
    (`isXidStart`, `isXidContinue`, `isIdStart`, `isIdContinue`, `nfc`, `nfkcCasefold`), an instance method where the
    version of step 1 does (`isIdentifierAllowed`, `skeleton`). The five classes leave the public API, which settles
    step 7's names for them. A type that carries a choice or state stays its own: `IdentifierProfile`,
    `Normalization`, `RestrictionLevel`, `IdnaProperty`, `ConfusableNames`, `JoiningControls`, `BidiRule`.

## The move

- [ ] **The module becomes the library `io.ltr8:ltr8-unicode`, as `ltr8-iregex` did.** Its history is carried into
  the new repository, and it is published before anything here changes. Two things differ from `ltr8-iregex`.
  `tson-base` takes it as `api` and `requires transitive`, so its types are in TSON's own public signatures and a
  consumer of TSON meets the library's version. `ltr8-net` depends on it, so `ltr8-net` takes the published
  artifact here and moves after it. The root `CLAUDE.md`'s hard constraint, its module table and
  `design/modules.md` then name a second library.

## Before a first release, on either side of the move

- [ ] **`Xid.isIdStart` and `Xid.isIdContinue` admit U+2E2F VERTICAL TILDE.** It is Pattern_Syntax, so it is in
  neither `ID_Start` nor `ID_Continue` (16.0, and 15.1 and 17.0 alike); the JDK documents its own Start as
  `ID_Start + U+2E2F`, kept for compatibility, and both methods return the JDK's answer while their Javadoc says
  "exactly". `IdentifierProfile.Base.ID` inherits it. `NOT_XID_START`'s Javadoc calls it `ID_Start \ XID_Start`;
  that set has 23 members where the list has 24, and the list is the JDK's Start set less `XID_Start`. Subtract
  U+2E2F from both, with a test.
- [ ] **`Normalization`'s Javadoc promises an identity it does not keep.** It says `apply` and `holds` "return the
  input itself" when the text is in the form; `NFKC_CASEFOLD.apply` returns a new `String` for text beyond ASCII
  already folded (`NfkcCasefold.apply` always ends in `Normalizer.normalize`). `NFC.holds` calls
  `Normalizer.isNormalized` on every text, skipping `Nfc`'s allocation-free path. Return the input when the result
  equals it, route `NFC.holds` through the fast path, and pin both with `assertSame`.
- [ ] **The derived data carries no notice of its source's terms, awaiting a ruling.** The carried tables (`Xid`'s
  two exclusion lists, `NfkcCasefold`'s `DEFAULT_IGNORABLE`, each version's `Allowed` and `Confusables`
  holders and `JoiningControls`' seven range tables) are data from the Unicode Character Database and UTS #39's data files,
  published under the Unicode License V3, which asks that its copyright and permission notice accompany copies of
  the data or appear in associated documentation. The files they are written from, in
  `src/tables/resources/io/ltr8/unicode/ucd/`, have it beside them as `license.txt`; the published jar and its
  documentation do not. `src/test/resources/io/ltr8/unicode/idna-tables-12.0.0-properties.csv` is IANA registry
  data, dedicated CC0, which asks nothing. Decide where the Unicode notice goes, and add it.
- [ ] **The Javadoc speaks in one consumer's terms.** `Confusables.skeleton` explains its scan by "the schemaless
  tree path", `IdentifierProfile.invisible` keeps U+0020 as "how a name type holds words", `Normalization.NONE` is
  "the value", and `ASCII_CASEFOLD` says the value "still compares in NFC, as every text value does". A reader who
  has never seen the format these describe cannot follow them. Restate each in this module's own terms.

## At any time

- [ ] **Two tests say their sources hold no character beyond ASCII, and both do.** `IdnaPropertyTest`'s class
  comment and `BidiRuleTest`'s say every such character is an escape; both hold literal non-ASCII text, and
  `IdnaPropertyTest` holds literal U+200C and U+200D, which no reviewer can see. Write them as escapes.
