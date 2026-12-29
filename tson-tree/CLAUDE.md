# tson-tree — the `TsonValue` tree model

Read `design/tree-model.md`. Depends only on `ltr8-jsonpointer`, and names no `tson-compiler` type.

- Pure immutable nodes, read-side only: no builders or transforms until a concrete use case exists.
- `get`/`at` never throw for what a tree lacks; a `TsonMissing` carries the RFC 6901 pointer of the failed step.
  `at` reads its pointer through `ltr8-jsonpointer`, which throws on one RFC 6901 refuses.
- One no-value node: `TsonVoid` is `_` (or a collecting-mode failure). `null` is a `TsonAtom` holding a string.
- A name read schemaless is a `TsonAtom` holding its text: nothing resolves without a schema.
- `as(Class)` casts; `asInt`/`asLong`/`asDouble`/`asBigInteger` convert, and are the stable way to read a number:
  the holder's class is its atom's natural type. A test about host type uses `as(Class)`.
