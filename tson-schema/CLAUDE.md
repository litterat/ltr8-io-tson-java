# tson-schema — the resolved-schema value model and the registry

The resolved-schema model (pure records, sealed interfaces, enums — §8's model), one package per namespace its entries
are declared in (`schema.meta`, `unicode`; `schema.atom` holds the atom contract and the families' shared facet
mechanics; numeric.tn's, binary.tn's, temporal.tn's, net.tn's, uuid.tn's and http.tn's records are each their library
module's),
`TsonSchemaRegistry`/`TsonSchema`/`TsonSchemaLoader`, `TsonBundledSchemas`, and `schema.resolved`, exported to
`tson-compiler` alone. And the kernel's library, `TsonKernel`: its atoms' type constructors in the exported
`schema.atom.constructor`, and in `schema.atom` the contract they are built on (`AtomTypeConstructor`, `RuntimeAtom`),
`AtomVocabulary`, `CompiledAtoms`, `AtomRefusal`, §7.7's name grammar (`IdentifierGrammar`) and a reference's
(`ReferenceGrammar`). Read `design/base-types-and-atom-vocabulary.md` for the atoms,
`design/linking-and-compilation.md` for the registry and identity, `design/namespace-types-and-value-entries.md` for
`NamespaceBody`, `Namespace` and `ValueEntry`, `design/parametric-records.md` for a parametric record (`RecordBody`
with `parameters`, `Param`, `ParamRef`, `ParametricEntry`).

- Knows no library but the kernel: nothing here names an `ltr8-tson-*` module, and a kernel constant reads in the
  kernel's own atoms (`KernelAtoms.forType(Top)`). A test of a kernel atom composes `TsonKernel.LIBRARY`; one
  needing another library's atoms belongs in that library's module, or in `tson-compiler`'s `atom` tests where it
  composes several.
- A `RuntimeAtom` reads and writes text only. Anything depending on *how* a token was written (`value`, `Token`) stays
  in the encoding.
- An atom implements the slice read and the write of its natural type, and offers a bound class nothing else but what
  its family's `AtomMethods` table states or a caller registers on the constructor's builder. Nothing is found by
  reflection, and no class is offered by default: a family offers `String` by stating it, as the text as given once
  it reads, and a class not offered is refused when the reader is built.
- An atom's class follows its definition's value set (an integer's range, a float's width, an enum of `true` and
  `false`), so a bound class narrower than that set is refused when the reader is built, never checked per read.
- `CompiledAtoms` is the one answer to "which atom reads this body"; the compiled readers and the linker both ask it,
  and the linker's `Entry.runtime` is built by its `construct`. An entry holds an atom only of its own value.
- `AtomVocabulary.atomReading`/`atomWriting` find the atom for a host class with no schema type: the one named atom
  whose natural type is the class, else the library's `defaultFor`, else a refusal naming the candidates. A token's
  form never chooses.
- Pattern facets are `String`, matched through `ltr8-iregex` (I-Regexp) — never `java.util.regex`.
- `IdentifierGrammar.PROFILE` is built from `IdentifierType.IDENTIFIER`, never restated; `validate`/`hygiene` report
  and never throw.
- `expected` on a refusal is the constraint that failed, from `AtomTypeException`'s six shapes — never the type's name.
- Names no `tson-compiler` type — the engine depends on this module, not the reverse. Where a compiler type is needed
  structurally, declare a stand-in (`schema.meta.Token`, `tson-base`'s `SourcePosition`).
- A class lives in the package of the namespace its entry is declared in, so the binder reaches a kernel class by
  path (`unicode.text_type` is `schema.unicode.TextType`); a class no entry declares stays in `schema.meta`. A
  library's classes bind by the name each declares or the library states for it, as its `TsonLibrary` binds them.
- `Top` is sealed all the way down: `Type`, `Alias`, `Extern`, `ValueEntry`, `IncompleteEntry`. An entry whose tag names an
  ordinary type is a `ValueEntry` wrapping the value (a `Namespace`, a bound object, or a tree); `Namespace` is the
  value of a namespace type and no `Top`. A parametric record is a `RecordBody` with `parameters`, and no type.
- An atom body's components mirror its constructor's *resolved*, flattened shape — one component per schema field name.
  A nested or missing component binds `null` silently.
- A bind target that is no Java record and has more than one public constructor needs `@Record` on the one it is built
  through. A record's canonical constructor is found without it.
- A `TypeRef` is a name or, inside a parametric record, a `ParamRef`, never an application: an application is an
  `ApplyBody` written in place, whose arguments are names, compared by head and arguments.
- A type slot holds a `TypeExpr`: a `TypeRef`, or a `TypeInline` wrapping a body with its constructor. A `TypeInline`
  is no entry, so nothing looks one up by name, and a name and a `TypeInline` are never the same type.
- `RecordBody`'s constructor turns the names its `parameters` declare into `ParamRef`s and refuses a `ParamRef` they do
  not declare. `RecordField.position` is `@Unbound`; an entry's position, annotations and constructor tag live beside
  the map in the schema's per-entry `EntryFacts`, never in a body.
- `TsonResolvedSchema` (`schema.resolved`) is the resolver's output and the linker's input only. `TsonSchema`
  holds its own fields, wraps none, and is what everything after link reads; a type it exposes is never in
  `schema.resolved`.
- `register` refuses a schema linked in another registry, a fork's base included: a schema built by hand names the
  registry it is registered in.
- The registry never overwrites an identity. A bundled schema's text is a resource of its library's module (meta.tn
  this one's, `src/main/resources`) and is verified against the held digests (`TsonBundledSchemas`', and
  each library module's `SHA256`) on every load: after editing one, run `scripts/restamp-bundled-schemas.sh`.
  `TsonBundledSchemas.fetch` serves meta.tn alone; the other bundled documents' texts are their libraries'.
