# tson-atom — the standard list

`StandardLibraries`, the documents a processor links by default, and `StandardAtoms`, the vocabulary they make. The
kernel's atoms are `tson-schema`'s (`TsonKernel`) and every other library's its own module's; this module only lists
them. Read `design/base-types-and-atom-vocabulary.md`.

- `StandardLibraries.ALL` starts with `TsonKernel.LIBRARY` and each library follows every one it imports.
- temporal.tn's library is no standard library: this module does not depend on `ltr8-tson-temporal`, and its tests
  compose `TsonTemporal.LIBRARY`. A test here asks the vocabulary (`StandardAtoms.VOCABULARY.forName`,
  `AtomParsers.forType(StandardAtoms.VOCABULARY, body)` for a constrained body); a test of a kernel parser alone
  belongs in `tson-schema`.
