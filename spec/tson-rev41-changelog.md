---
title: "TSON 2027 Revision 41 — Change Log"
against: "TSON 2026 Revision 40"
status: "Open proposal. The six normative artifacts and five resolved fixtures are at `/2027/41/` identities; Parts 1, 2 and 3 are edited in place as each change lands."
inputs:
  - "SPEC-FEEDBACK.md, the register against Revision 40"
---

# TSON 2027 Revision 41 — Change Log

This document records the changes proposed for Revision 41 of the TSON specification series, item by item as each
lands on the proposal. The series year is the year the revision publishes; the revision number keeps counting.

## 1. Identities

Every companion artifact moves to `https://tson.io/2027/41/m/`, and each digest is restamped over the moved bytes
(Part 2 §13.2).

## 2. Changes

1. **`core.tn` imports the numeric and network libraries, and no longer the temporal one** (register #24).
   A schema writing `date`, `time`, `datetime`, `duration` or `period` imports `temporal.tn`; in a schema whose
   closure does not hold it, those names and `temporal` are free. Part 2 §1's artifact table and first example,
   §2.2.3, §3.1, §7.1, §9's table and its two paragraphs on the bundle; Part 1 §5.1, §5.5. `temporal.tn`'s and
   `core.tn`'s own `@doc` follow.
2. **The built-in vocabulary a processor reads is the kernel's rows and the rows of each library it carries**
   (register #24). Part 1 §1.5 requires a processor to recognise those names and to state which libraries it
   carries, where it required every row; §3.2 says a name in no row is rejected by every processor and a name of a
   library not carried by that processor alone; §5.1 states the rule. Part 2 §1.5 already asks only that the
   bundled libraries SHOULD be pre-loaded.

## 3. Migration from Revision 40

- A schema importing `core.tn` and writing a temporal type adds an `!!import` of `temporal.tn`.
- A schemaless document using `!date`, `!time`, `!datetime`, `!duration` or `!period` is read by a processor
  carrying the temporal library.
