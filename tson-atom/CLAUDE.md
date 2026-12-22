# tson-atom — the built-in atom vocabulary

Which tokens each family accepts and what host value results, over a `String`, shared by both encodings. Read
`design/base-types-and-atom-vocabulary.md`; for refinement and the two per-family checks,
`design/atom-refinement-and-coherence.md`.

- `AtomType` takes text only. Anything depending on *how* a token was written (`value`, `Token`) stays in the encoding.
- Each family is a constraint record in its namespace's package (`schema.unicode.TextType`) plus a same-named
  `*Parser` in the unexported `atom.parser`. temporal.tn's five are `ltr8-tson-temporal`'s, records and parsers both,
  and no standard library's: this module does not depend on it, and its tests compose `TsonTemporal.LIBRARY`.
  numeric.tn's, binary.tn's, net.tn's, uuid.tn's and http.tn's are `ltr8-tson-numeric`'s, `ltr8-tson-binary`'s,
  `ltr8-tson-internet`'s, `ltr8-tson-uuid`'s and `ltr8-tson-http`'s the same way, and `StandardLibraries.NUMERIC`,
  `BINARY`, `NET`, `UUID` and `HTTP` are their libraries, so this module depends on all five; a test reaches one of
  their parsers through the vocabulary (`BuiltinTypeVocabulary.lookup`, `AtomParsers.forType` for a constrained body).
- Pattern facets are `String`, matched through `ltr8-iregex` (I-Regexp) — never `java.util.regex`.
- `AtomParsers` is the one answer to "which parser reads this body"; the compiled readers and the linker both ask it.
- `IdentifierGrammar.PROFILE` is built from `IdentifierType.IDENTIFIER`, never restated; `validate`/`hygiene` report
  and never throw.
- `expected` on a refusal is the constraint that failed, from `AtomTypeException`'s six shapes — never the type's name.
