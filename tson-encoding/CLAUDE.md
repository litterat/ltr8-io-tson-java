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
- `plan.Agreements` is the one verdict on whether a class carries a schema type, by the type past its alias hops,
  never by a reader. Both stacks' `BindTargets` and record builders ask it per position and throw its reasons at
  their existing moments. A stack judges for itself only where it answers `NotJudged`: an extern position (JSON
  judges the landing through `Agreements` over the foreign schema; TSON nothing), a record family (TSON holds the
  base's class), a labelled choice, and the unruled divergences -- a name holder (`TypeRef`, `ValueRef`,
  `TypeExpr`) at a void, at an atom whose text reaches it, at an unbound record or at a record whose class it is
  (TSON refuses, JSON reads); a kind at `TypeExpr` (JSON refuses); a named tuple's positions read as its own entry
  (JSON judges at compile, TSON at the read). A `Token` component of a field is each encoding's.
- Names no type of either stack.
