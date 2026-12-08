# ltr8-unicode — Unicode properties and algorithms (`io.ltr8.unicode.identifier`)

Unicode Character Database properties and the algorithms over them, each to its Unicode standard: identifier
properties and profiles (UAX #31), normalization forms (UAX #15, NFKC_Casefold) and UTS #39's security mechanisms —
identifier status, confusable skeletons over a set, joining-control contexts and restriction levels. IDNA2008 is not
here: `ltr8-net` implements it over this module's public properties. Depends on nothing and knows nothing of TSON,
so it carries no `Tson` prefix and is usable on its own. What a format chooses
— its own profile, the policy it applies, the words of a refusal — belongs to the module that defines the format
(`tson-atom`'s `IdentifierGrammar`, `tson-base`'s `TokenPolicy` and `IdentifierPolicy`, for TSON's).

**This copy is frozen: change nothing in this directory.** The library is developed in its own repository (the
sibling checkout `../ltr8-unicode-identifier-java`), which carries this module's history. A fix or a feature goes
there, and its `BACKLOG.md` holds the outstanding work; the one here is as it stood at the move. This module stays
as it is until a version of the library is published to Maven, when the TSON modules take that dependency and this
directory is removed.

- Every answer is the running JDK's Unicode version's, which `Unicode.runtime()` detects (`VersionDetectionTest`),
  unless the caller forces a `Unicode`, and that changes three tables, UTS #39's two and Script_Extensions, and the
  rules a restriction level applies, and nothing else: the rule is its version's, as the tables are
  (`ScriptResolution`).
- A table that changes for existing characters (UTS #39's two, Script_Extensions) is carried per version; one that
  changes only at new code points is carried at the newest and read only where the JDK assigns. A data file is
  carried for a version only where what is read from it changes, for a character that already existed, against the
  next copy carried, so a test reads the oldest copy at or after the JDK's version. `UcdTablesTest` holds each table
  to its files, and `:ltr8-unicode:generateUnicodeTables` writes them all.
- A generated table is a whole file in `io.ltr8.unicode.identifier.data`, which is not exported; the generator edits no
  hand-written file. The class path does not hide that package, so no public member there exposes an array or a
  mutable collection: what crosses to `io.ltr8.unicode.identifier` is a lookup, which may answer an immutable set per code
  point.
- A JDK property is used only where it agrees with the JDK's Unicode version; where it does not, or the JDK lacks
  the property, the table is carried here. One answer is not the JDK's version's: U+200C and U+200D are
  `ID_Continue` and `XID_Continue` on a JDK of Unicode 15.0 as from 15.1, so that a joiner is judged alike on every
  Java (`UcdTablesTest.xidContinueIsTheProperty`).
- `Unicode` is the way in: a static method where the JDK answers or the value made holds no version, an instance
  method where the version's tables are read. No other type takes a `Unicode`, or has a public constructor or
  factory, save a value a caller states (the records `Violation` and `ConfusableScope.Collision`) and
  `UnicodeVersion.of`, the version's own parser.
- A type is one question a caller asks, named for the question and not for the section of a standard.
- No policy: the caller chooses the profile, the level and the form; this module answers what that choice admits.
- A check is written for the text that passes: the valid path allocates nothing and does the least work, and a
  refusal may allocate and be slow.
- Input that is data never throws, and where a rule cannot hold the answer is the refusing one; a caller's error
  (`null`, an index out of bounds) throws at entry, before any other effect. Text not in a form a method requires is
  a stated precondition, unchecked, whose answer is unspecified and never an exception. `InvalidInputTest` holds it
  over every public method.
