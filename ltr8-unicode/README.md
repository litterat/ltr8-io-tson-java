# ltr8-unicode

ltr8-unicode answers the questions a program asks before it accepts a name or compares two strings: is this text an
identifier under the rules I chose, which form should it be compared in, does it read like another name, and may it
stand in a domain name. Each answer follows a Unicode standard or an IDNA RFC: identifier syntax (UAX #31),
normalization (UAX #15 and `NFKC_Casefold`), the security mechanisms of UTS #39, and IDNA2008's derived property,
Bidi rule and Punycode (RFC 5892, RFC 5893, RFC 3492).

It is not a general Unicode library. It has no collation, segmentation, case mapping or bidi reordering, and no IDNA
processing: no UTS #46 mapping, no A-labels, no validity of a whole label. It sets no policy either. The caller
chooses the profile, the form and the restriction level, and this library says what that choice admits.

## A first look

`Unicode` is the way in: the library is its methods, the values they return and the enums those take (`Normalization`,
`RestrictionLevel`, `UnicodeVersion`). Its static methods need no Unicode version; `Unicode.runtime()` is the version
of the running JDK, for those that read a version's tables.

An identifier profile says which strings are names: the UAX #31 shape `Start Continue* (Medial Continue+)*`, each set
drawn from a Unicode property and adjusted, and the form the text must be in.

```java
IdentifierProfile names = Unicode.identifierProfile()   // XID_Start, XID_Continue, NFC
        .startAdd("_")
        .normalization(Normalization.NFKC_CASEFOLD)
        .build();

names.violation("total_count");                                // Optional.empty
names.violation("Total").orElseThrow().rule();                 // NOT_NORMALIZED
names.violation(Normalization.NFKC_CASEFOLD.apply("Total"));   // Optional.empty: "total"

Violation refused = names.violation("2nd_place").orElseThrow();
refused.rule();        // NOT_START_CHARACTER
refused.index();       // 0
refused.codePoint();   // 0x32, the digit 2
refused.message();
// '2nd_place': U+0032 at index 0 cannot start an identifier -- its Start characters are XID_Start and '_'
```

Two names that read alike share a skeleton, so a set of names can be checked for look-alikes:

```java
Unicode unicode = Unicode.runtime();
unicode.confusable("admin", "\u0430dmin");   // true: Cyrillic a
unicode.firstCollision(List.of("order", "payment", "payrnent"));
// Optional[Collision[first=payment, second=payrnent]]
```

## Requirements

- Java 25.
- JPMS module `io.ltr8.unicode`, exporting `io.ltr8.unicode`.
- No dependencies.
- Maven coordinates `io.ltr8:ltr8-unicode`.

## A tour by task

**Is this text an identifier?** `Unicode.identifierProfile()` returns a builder that starts as UAX #31's default
identifier in NFC. A caller states what differs: `startBase`, `continueBase` or `base` for both (`XID`, `ID`, `ASCII`
or `NONE`); `startAdd`, `continueAdd`, `medial` and `exclude`, each adding the code points of a string to its set; and
`normalization`. `build()` refuses a profile that would admit nothing or admit ambiguously, with an
`IllegalArgumentException`, and the builder's `incoherence()` lists why without throwing. The profile answers with the
same names. `violation(text)` returns the `Violation` or empty. `isStart(cp)`, `isContinue(cp)` and `isMedial(cp)` are
its character classes, for a tokenizer that scans for where a name ends, and `isIdentifierCharacter(cp)` their union;
they leave the form, the joiner contexts and where a medial may stand to `violation`. `adds(cp)` says whether a code
point is one of the profile's own additions. `Unicode.isXidStart`,
`Unicode.isXidContinue`, `Unicode.isIdStart` and `Unicode.isIdContinue` are the bare properties, and
`Unicode.joinerPermitted(text, index)` is UTS #39 §3.1.1.1's rule for the `Unicode.ZWNJ` or `Unicode.ZWJ` at an
index, which every profile applies.

```java
import io.ltr8.unicode.IdentifierProfile.Base;

IdentifierProfile header = Unicode.identifierProfile()
        .base(Base.ASCII).medial("-").normalization(Normalization.ASCII_CASEFOLD).build();
header.violation("content-type");   // Optional.empty
header.violation("content--type");
// Optional[Violation[rule=MEDIAL_AFTER_MEDIAL, index=8, codePoint=45,
//     message='content--type': U+002D at index 8 follows another medial character]]
```

**Is this character space, or invisible?** The properties `java.lang.Character` lacks are static methods of `Unicode`.
`isWhitespace(cp)` is Unicode's White_Space, which `Character.isWhitespace` is not; `isPatternWhitespace(cp)` is the
eleven characters a syntax following UAX #31 reads as space between tokens, a set that never changes; and
`isDefaultIgnorable(cp)` is a character rendered as nothing where it is not supported, so that text holding one can
read as the text without it. `joiningType(cp)` is Joining_Type, how a character joins its neighbours in a cursive
script, and `isVirama(cp)` the sign that joins an Indic conjunct: the two properties a rule about a joiner's context
reads.

```java
Unicode.isWhitespace('\u00A0');          // true: no-break space, which Character.isWhitespace refuses
Unicode.isPatternWhitespace('\u00A0');   // false
Unicode.isPatternWhitespace('\u200E');   // true: LEFT-TO-RIGHT MARK
Unicode.isDefaultIgnorable('\u00AD');    // true: soft hyphen
Unicode.joiningType('\u0628');           // DUAL_JOINING: ARABIC LETTER BEH
Unicode.isVirama('\u094D');              // true: DEVANAGARI SIGN VIRAMA
```

**Which form do I compare in?** `Normalization` is `NONE`, `NFC`, `NFD`, `NFKC`, `NFKD`, `NFKC_CASEFOLD` or
`ASCII_CASEFOLD`. `apply(text)` puts text into the form and `isNormalized(text)` says whether it already is.
`Unicode.nfc` and `Unicode.nfkcCasefold` are the same forms as static calls.

```java
Normalization.NFKC.apply("\uFB01le");                // "file", from the fi ligature
Normalization.NFKC_CASEFOLD.apply("Stra\u00DFe");    // "strasse"
Normalization.ASCII_CASEFOLD.apply("Content-Type");  // "content-type"
Normalization.NFC.isNormalized("cafe\u0301");        // false: e and a combining acute
```

**Does this name read like another?** `unicode.skeleton(text)` is UTS #39's skeleton: two strings are
confusable exactly when their skeletons are equal. `unicode.confusable(first, second)` asks it of two strings, a
string never being confusable with itself, `unicode.firstCollision(names)` checks a whole set, and a
`ConfusableScope` takes names one at a time. A skeleton folds no case, so `PayPal` and `paypal` are not confusable:
fold names compared without regard to case first, with `NFKC_CASEFOLD`.

```java
ConfusableScope keys = Unicode.runtime().confusableScope();
keys.add("l0g");   // Optional.empty
keys.add("I0g");   // Optional[Collision[first=l0g, second=I0g]]
```

**Should this character be in a name at all?** `unicode.isIdentifierAllowed(cp)` is UTS #39's General Security
Profile, which drops obsolete, technical and limited-use characters. `unicode.restrictedCharacter(text, profile)`
applies it to a name, counting the profile's own additions as allowed.

**Does this text mix scripts?** `unicode.scriptExtensions(cp)` is the set of scripts a character is used with: its
Script_Extensions where the version lists one, as U+0640 ARABIC TATWEEL is used with Arabic, Syriac and others, and its
Script otherwise. `RestrictionLevel` is UTS #39 §5.2's levels, from `ASCII_ONLY` to `UNRESTRICTED`, and
`unicode.admits(level, text)` judges text by one, from those sets as §5.1 resolves them: Han with kana is one script,
Japanese, and Latin with U+064B ARABIC FATHATAN two. `admits(level, text, alsoAdmitted)` adds script combinations
the caller allows, `restrictionLevel(text)` names the tightest level the text meets in one scan, and `scripts(text)`
names the scripts a refusal mixed; each has a form over a range, `(text, from, to)`. They judge scripts alone: §5.2
also asks that every character be `Identifier_Status=Allowed` at each level but `UNRESTRICTED`
(`level.restrictsCharacters()`), which is `restrictedCharacter(text, profile)`. `admits(level, text, profile)` and
`restrictionLevel(text, profile)` judge the level entire, and only the second answers `UNRESTRICTED`:

```java
Unicode unicode = Unicode.runtime();
String name = "id_\u043F\u043E\u043B\u044C";   // Latin and Cyrillic
unicode.admits(RestrictionLevel.MODERATELY_RESTRICTIVE, name);                       // false
unicode.admits(RestrictionLevel.MODERATELY_RESTRICTIVE, name,
        List.of(Set.of(UnicodeScript.LATIN, UnicodeScript.CYRILLIC)));               // true
unicode.restrictionLevel(name);                                                      // MINIMALLY_RESTRICTIVE
unicode.scripts(name);                                                               // [LATIN, CYRILLIC]
```

A level judges one string alone and refuses every mixed-script name it does not admit; where the names of a set are
known, a `ConfusableScope` refuses only a real collision.

**May this code point stand in a domain name?** `Unicode.idna()` holds IDNA2008's mechanisms over one label.
`property(cp)` is RFC 5892's value: `PVALID`, `CONTEXTJ`, `CONTEXTO`, `DISALLOWED` or `UNASSIGNED`.
`permitted(label, index)` says whether the code point at an index may stand there, by its property and, for a
contextual one, Appendix A's rule; `characterViolation(label)` names the first that may not, and checks nothing of a
label but its characters. `hasRightToLeft` and `bidiViolation` apply RFC 5893 to a name holding right-to-left text,
and `encodePunycode` and `decodePunycode` are RFC 3492, the text an A-label carries after its `xn--`: the caller
removes and adds the prefix, and encodes only a label holding a character beyond ASCII, since `abc` encodes to
`abc-`:

```java
Idna idna = Unicode.idna();
idna.property('\u00FC');                 // PVALID: u with diaeresis
idna.property('\u00DC');                 // DISALLOWED: its capital, unstable under case folding
idna.permitted("l\u00B7l", 1);           // true: a middle dot between two l
idna.characterViolation("b\u00DCcher").orElseThrow().rule();   // DISALLOWED_CHARACTER, at index 1
idna.hasRightToLeft("\u0645\u062B\u0627\u0644");   // true
idna.bidiViolation("1abc").orElseThrow().rule();   // BIDI_RULE_1, at index 0
idna.encodePunycode("b\u00FCcher");      // Optional[bcher-kva]
idna.decodePunycode("bcher-kva");         // Optional[b\u00FCcher], empty for text that is not Punycode
```

## Rules a newcomer meets

- **A code point is an `int`, text is a `String`, and an index counts UTF-16 units.** The ranges `Unicode.admits`
  judges, the positions `Unicode.joinerPermitted` and `Idna.permitted` take, and a `Violation`'s `index` are `String`
  indices.
- **A check returns a `Violation`; it does not throw.** `IdentifierProfile.violation`, `Unicode.restrictedCharacter`,
  `Idna.characterViolation` and `Idna.bidiViolation` return `Optional<Violation>`, empty when the text passes, and
  `IdentifierProfile.Builder.incoherence` a `List<Violation>`. Its `rule`, `index` and `codePoint` are the contract: a
  caller routes on the rule and points at the index and code point, each -1 where a refusal has no place, as an
  empty text has none. Its `message` is not: it is English for a person, names the offending code point as
  `U+XXXX` because much of what is refused is invisible, and may change.
- **A profile judges text already in its form.** `violation` refuses text that is not in the profile's `Normalization`
  rather than normalising it. Put the text into the form first and store it that way; equal names are then equal
  strings.
- **ZWNJ and ZWJ are `XID_Continue`, and a profile admits them only where they shape text.** `violation` admits a joiner
  only in UTS #39 §3.1.1.1's contexts: under an NFC profile, a Persian word that needs ZWNJ passes and `ad`, U+200C,
  `min` does not. `NFKC_CASEFOLD` removes both joiners, so a profile in that form admits neither. The property holds
  the joiners from Unicode 15.1; `isXidContinue` and `isIdContinue` answer the same on Java 21, whose Unicode is 15.0.
- **Data never throws; a caller's error does, at once.** Input that is data has an answer, and where a rule cannot
  hold on it the answer is the refusing one. An `int` outside 0..10FFFF is no code point: every predicate answers
  false and `Idna.property` answers `DISALLOWED`. Empty text has an answer, and `Idna.bidiViolation("")` is a
  `BIDI_RULE_1` violation with no place. An index in bounds that is not at the character a rule is about answers
  false, so `Unicode.joinerPermitted` is false off a joiner. `null`, or a collection holding `null`, throws
  `NullPointerException`, and an index or range outside the text `IndexOutOfBoundsException`, each before any other
  effect. Text not in the form a method requires, NFC for `Unicode.joinerPermitted` and `Idna`'s checks, stays a
  precondition, since a check on every call would undo the cheap valid path: the answer is unspecified, and never
  an exception. `UnicodeVersion.of` parses configuration, so a version not carried is an
  `IllegalArgumentException`, and so is an incoherent profile to `IdentifierProfile.Builder.build`.
- **Everything is immutable and thread-safe, save one.** The classes are static functions and immutable values; a
  `ConfusableScope` is a mutable set for one thread.
- **Text already in a form comes back as itself.** `apply` returns the same instance when nothing changes, save
  `NFKC_CASEFOLD` over text beyond ASCII, so a caller that normalises before every comparison rarely copies.

## Unicode version

Most properties are read from the running JDK: `java.lang.Character` (General_Category, Script, Bidi_Class, the
identifier properties) and `java.text.Normalizer`. A table that differs between versions only at newly assigned code
points is carried at the newest version and read only where the JDK assigns. UTS #39's two data files,
`IdentifierStatus.txt` and `confusables.txt`, and `ScriptExtensions.txt`, whose property the JDK does not expose,
change for characters that already existed, so they are carried for each `UnicodeVersion` (15.0, 15.1, 16.0, 17.0 and
18.0, what Java 21 to 28 ship), and a `Unicode` answers from one version's three: `isIdentifierAllowed(cp)`,
`skeleton(text)` and `scriptExtensions(cp)`, and `admits(level, text)`, which judges a restriction level's script
conditions by them.

`Unicode.runtime()` is the JDK's version. The JDK states none, and one code point does not prove it: an update release
may carry a single character of a later version, as the updates of Java 8 and 11 took U+32FF from Unicode 12.1. So the
first call compares the JDK's General_Category at every code point with a fingerprint of each carried version, a pass
of about 15 ms, once; an exact match is the version.

A JDK that matches none, one newer than every table or one with a character backported, gets the newest version all
of whose newly assigned characters it assigns (the oldest, if none), and one warning through `System.Logger` naming
that version.

`Unicode.ofVersion(UnicodeVersion.V16_0)` forces a version. It changes those three tables and the rules a restriction
level applies, and nothing else: the rule a level applies is its version's, as the tables are -- the writing systems
UTS #39 §5.1 adds to a script set (Hntl from 18.0) and UAX #31 Table 5's Recommended scripts (Bopomofo until 16.0).
General_Category, Script, Bidi_Class, the identifier properties and normalization stay the JDK's. A version newer than
the JDK's names scripts the JDK's `UnicodeScript` has no constant for, and `scriptExtensions` leaves those out.

## What it implements

| Type                             | Implements                                                         | Data                            |
|----------------------------------|--------------------------------------------------------------------|---------------------------------|
| `Unicode` (static)               | UAX #31 `XID_Start`, `XID_Continue`, `ID_Start`, `ID_Continue`      | JDK, less two carried lists     |
| `Unicode` (static)               | UAX #15 NFC; `toNFKC_Casefold` (The Unicode Standard §3.13)        | JDK, carried default ignorables |
| `Unicode` (static)               | UCD `Default_Ignorable_Code_Point`                                 | carried                         |
| `Unicode` (static)               | UCD `White_Space` and `Pattern_White_Space`                        | carried                         |
| `Unicode`, `JoiningType`         | UCD Joining_Type and `Canonical_Combining_Class=9`                 | carried, JDK General_Category   |
| `Normalization`                  | UAX #15 NFC, NFD, NFKC, NFKD; `toNFKC_Casefold`; ASCII case folding | JDK                             |
| `IdentifierProfile`              | UAX #31 R1 default identifier syntax, with a profile               | the rows above and below        |
| `Unicode`, `UnicodeVersion`      | UTS #39 §3.1 `Identifier_Status=Allowed` and §4 `skeleton()`       | carried, per version            |
| `Unicode`, `UnicodeVersion`      | UAX #24 Script_Extensions                                          | carried per version, JDK Script |
| `Unicode` (static)               | UTS #39 §3.1.1.1 limited contexts for ZWNJ and ZWJ                 | carried, JDK General_Category   |
| `ConfusableScope`                | UTS #39 §4 distinctness over a set of names                        | `Unicode`                       |
| `Unicode`, `RestrictionLevel`    | UTS #39 §5.1 resolved script set and §5.2 restriction levels       | Script_Extensions, per version  |
| `Idna`                           | RFC 5892 derived property (§2, §3) and contextual rules (App. A)   | computed from JDK properties    |
| `Idna`                           | RFC 5893 §2 Bidi rule                                              | JDK Bidi_Class                  |
| `Idna`                           | RFC 3492 Punycode, with §5's parameters                            | none                            |

Not covered: UAX #31's immutable identifiers (R2), pattern syntax (R3) and hashtags; UTS #39's `Identifier_Type`,
`bidiSkeleton()`, mixed-number detection and whole-script confusable sets; and the IDNA protocol of RFC 5891.
General_Category and Script are `java.lang.Character`'s and are not wrapped here, and `java.net.IDN` is IDNA2003,
which this library does not implement.

## Licence

Apache License 2.0; see [LICENSE](LICENSE).
