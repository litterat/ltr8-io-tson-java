# Backlog — ltr8-unicode

Outstanding work on the Unicode module and nothing else: every entry is something someone could pick up. An item
that ships comes out entirely, and a won't-do is not an entry.

## Before the module moves to its own repository

What a caller can see is settled while the callers build with it: a changed signature is one pull request here, and
a release there with a version change here once the module is a dependency. In order, since each answer shapes the
steps after it.

A check is written for the text that passes. The valid path allocates nothing and does the least work; a refusal
may allocate and be slow. Steps 2 and 7 are both about refusals and both keep to it: `Optional.empty()` stays the
answer for valid text, a violation and its message are built only on a refusal, and a test added for invalid input
costs valid input no allocation.

Two rules make the library one a caller can find their way around, and steps 3 and 9 finish applying them.
`Unicode` is the way in: every capability is reached from it, a static method where the JDK answers or the value
made holds no version, an instance method where the version's tables are read; no other type takes a `Unicode` or
has a public constructor or `of`. And a type is one question a caller asks, named for the question and not for the
section of a standard that answers it.

1. [ ] **The build compiles for and tests on Java 25 alone.** The main sources compile for Java 21 (`javac --release
   21`), and `Unicode.runtime()` finds 15.0, 15.1, 16.0, 17.0 and 18.0 on the Java 21, 23, 25, 26 and 28 early-access
   builds, but no build runs either. `UcdTablesTest` holds `Xid` and `NfkcCasefold`, which read the JDK, to the 16.0
   files, so it passes only on a JDK of Unicode 16.0: on JDK 26 `Xid.isStart` admits 4,647 code points 16.0's
   `XID_Start` does not, and on JDK 23 it refuses 4,302 that 16.0 admits. Hold each to the files of the version
   `Unicode.runtime()` finds, which needs `DerivedNormalizationProps.txt` and `PropList.txt` for every carried
   version, compile for 21, and run the tests on Java 21 and on the latest Java, as `ltr8-iregex` does.
2. [ ] **A violation is a sentence and nothing else.** `IdentifierProfile.check`, `Unicode.restrictedCharacter`
   and `BidiRule.violation` return `Optional<String>`, and `incoherence` a `List<String>`. `check` refuses for seven
   reasons, and a caller tells them apart, or finds the code point and its index, only by reading a message the
   README says is not a format to parse. Return a value, `Violation(rule, index, codePoint, message)`: `rule` is an
   enum of the reasons a check refuses (`check`'s seven, `restrictedCharacter`'s one, RFC 5893's six conditions);
   `index` and `codePoint` are -1 where a refusal has no place, as an empty identifier or text not in its form has
   none; `message` is today's sentence, unchanged, and stated to be outside the contract. `incoherence` returns the
   same type. The five callers in main code (`IdentifierGrammar`, `IdentifierParser`, `IdentifierPolicy`,
   `IdentifierType`, `HostName`) read `message()`, and the tests in `tson`, `tson-atom`, `tson-base` and
   `tson-compiler` that hold its words stand as they are.
3. [ ] **A profile can be built and not read.** `IdentifierProfile` has no accessor for its bases, its four sets or
   its form, and no `toString`, so `IdentifierType` (`tson-schema`) keeps all seven as fields of its own and builds a
   profile on each `profile()` call. `of` takes seven positional arguments, four of them adjacent `String`s
   (`startAdd`, `continueAdd`, `medial`, `exclude`) that transpose without a compile error; the README's example
   labels them in a comment. `hashCode` reads four of the seven fields `equals` compares. Add the accessors and
   `toString`, a `hashCode` over what `equals` reads, and `Unicode.identifierProfile()`, static since a profile holds
   no version, returning a builder that names each set, in place of `of`.
4. [ ] **Two public members hold one caller's rule.** `IdentifierProfile.separates(cp)` hard-codes `_` and defines
   the segments "a per-segment restriction level judges"; no Unicode standard states a segment, and the rule is
   `IdentifierPolicy`'s (`tson-base`), its one caller. `ConfusableScope.Collision.describe()` is a diagnostic's
   clause, ending "one of them must be renamed", called from `ArrayDiagnostics`, `MapDiagnostics`, `TsonSchemaLinker`
   and `SchemalessTreeReader`. Both break this module's "no policy". Move each to its callers.
5. [ ] **One kind of method has two names, and another four.** Whether a contextual character stands where its rule
   permits is `JoiningControls.permitted(text, index)` and `IdnaProperty.contextual(label, index)`. A refusal comes
   from `check`, `violation`, `restrictedCharacter` and `incoherence`. Choose one word for each and rename.
6. [ ] **`RestrictionLevel` resolves scripts by Script, not Script_Extensions.** UTS #39 §5.1's resolved script set
   intersects each character's Script_Extensions, which the JDK does not expose; this reads `UnicodeScript.of` and
   skips Common, Inherited and Unknown. So `"a\u064B"` (Latin and ARABIC FATHATAN, Script Inherited, extensions Arab
   and Syrc) is single-script here and is not under §5.1, and `"\u0780\u0660"` (Thaana and ARABIC-INDIC DIGIT ZERO,
   extensions Arab, Thaa and Yezi) is refused here and is single-script under §5.1. `JoiningControls`' script check
   over a matched span has the same shape. Carry Script_Extensions as a table and compute §5.1's resolved set, with
   tests on both cases. Script_Extensions changes for characters that already existed in each of 15.1, 16.0, 17.0 and
   18.0, so it is a table per version, as UTS #39's two are, and a `Unicode` answers from it. `TokenPolicy`
   (`tson-base`) judges by a `RestrictionLevel` and holds no `Unicode`, where `IdentifierPolicy` holds the one its
   names are judged by; decide then whether `ProcessorPolicy` holds the one both read. It comes before the move
   because it decides signatures: `scriptsOf` returns the union of Script values as a `Set<UnicodeScript>`, which a
   resolved script set is not, and returns the mutable `EnumSet` it built; `admits` has only its range form, `(text,
   from, to, alsoAdmitted)`, and wants one over a whole string.
7. [ ] **Invalid input is answered, thrown or ignored, case by case.** `JoiningControls.permitted` returns true for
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
8. [ ] **Properties the library carries are closed to its callers, awaiting a ruling.**
   `NfkcCasefold.isDefaultIgnorable` (Default_Ignorable_Code_Point), `IdnaProperty.isWhiteSpace` (White_Space) and six
   predicates of `JoiningControls` (Joining_Type left, right and transparent, virama, a combining class other than 0,
   `Indic_Syllabic_Category=Vowel_Dependent`) are package-private, though `UcdTablesTest` holds each to its file.
   `java.lang.Character` has none of them, and the JDK's regular expressions only White_Space; a caller asking whether
   a character is invisible wants the first. Script_Extensions joins them with step 6, and `Pattern_White_Space`,
   which the JDK lacks too, is eleven characters carried privately by `Lexer` (`tson-compiler`). Rule on which become
   public; each that does is a static method of `Unicode`. No named code point is added beyond the two
   joiners, which the library has rules about.
9. [ ] **A domain label takes three classes in two modules.** `IdnaProperty` (RFC 5892) and `BidiRule` (RFC 5893) are
   here, and `Punycode` (RFC 3492), a transform of a string that knows nothing of a network, is in `ltr8-net`, where
   `HostName` is its one caller. Gather the three as one type, `Idna`, here; `HostName` stays in `ltr8-net`, the
   format that composes them. `IdnaProperty.contextual` becomes a method of `Idna`, which leaves step 5 one name
   fewer.

## The move

- [ ] **The module becomes the library `io.ltr8:ltr8-unicode`, as `ltr8-iregex` did.** Its history is carried into
  the new repository, and it is published before anything here changes. Two things differ from `ltr8-iregex`.
  `tson-base` takes it as `api` and `requires transitive`, so its types are in TSON's own public signatures and a
  consumer of TSON meets the library's version. `ltr8-net` depends on it, so `ltr8-net` takes the published
  artifact here and moves after it. The root `CLAUDE.md`'s hard constraint, its module table and
  `design/modules.md` then name a second library.

## Before a first release, on either side of the move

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

- [ ] **Two tests say their sources hold no character beyond ASCII, and both do.** `IdnaPropertyTest`'s class
  comment and `BidiRuleTest`'s say every such character is an escape; both hold literal non-ASCII text, and
  `IdnaPropertyTest` holds literal U+200C and U+200D, which no reviewer can see. Write them as escapes.
