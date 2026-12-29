# tson-encoding — the binding both encodings read into Java objects through

No public front: `TsonTypeBinding` is the one exported type. `plan.BindingTable`, in the package exported only to the
two stacks, holds one `TsonTypeBinding` per entry of a linked schema the binder binds under one `DataBindContext`,
found by `EntryKey` or written name; an entry nothing binds is absent. Both stacks' bind readers are built from it,
and a consumer asks it through a compiled schema's `binding(...)`. Read `design/modules.md` for the boundary.

- A factory in either stack asks the table; it never calls `DataBindContext.getDescriptor` for a schema entry or
  walks an alias itself. Which entry a name is asked as is `TsonSchema.bindingCandidates`, in `tson-schema`.
- Every answer is stored at load; a query never consults the context. Nothing here may describe a class lazily, and
  an absent entry keeps only its reason string, never an exception.
- `BindingTable.strict` fails on a class the context cannot describe (`BindMismatchException`); `checkpoint`, the
  resolution core's, holds it as absent. A compiled schema over a checkpoint's table answers no `binding(...)`.
- A parametric record is never asked of the binder (§5.10).
- `plan.UnboundValues` is both bind compiles' refusal of a value entry held as a tree; neither stack has its own.
- `atom` is the two stacks' too: an atom's read and write bound to a host class (`AtomReads`, `SchemalessAtomReads`,
  `AtomWrites`), stated once for both. Each stack frames the text. `AtomWrites` holds the order a write with no schema
  type is decided in; a tag is the atom's name and never follows the value.
- Names no type of either stack.
