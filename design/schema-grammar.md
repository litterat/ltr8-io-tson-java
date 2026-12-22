# Schema grammar

Design notes for the first schema-pipeline phase: parsing a schema document into a `SchemaDocument`. Current form only;
history lives in git.

**Invariants**

- `TsonSchemaParser` is grammar-only: no namespace resolution, no materialization, no validation.
- A schema document is `[!!id] *!!import *annotation !schema schema-map`; the `!schema` tag names the pre-loaded
  kernel's root `schema`, an alias of `meta.schema`, and is matched as a spelling; an untagged root is a syntax error.
- It `extends TsonDataParser` in the same package and calls its package-private methods rather than re-implementing
  Part 1's grammar.
- `type-name = meta.identifier`: every declared name and type parameter is matched against `IdentifierProfile`; a type
  reference's head and a `!` head are each a `qualified-name`, each segment so matched, with an argument list's `<`
  adjacent to a reference's head (§12.3). Field names are the one naming position the parser leaves alone.
- `kind!` parses only as a record field's or a group member's type, its `!` adjacent and followed by whitespace; an
  adjacent `!` after a name anywhere else is a parse error saying where the mark stands. The AST's type holds it:
  only `FieldDef.FieldType` and `GroupDef.Member` take a `FieldTypeExpr`, every other slot a `TypeExpr`.
- A document has one declaration map. `geo => !schema { … }` is a schema map nested as an entry: its members go into
  that map under their paths (`geo.address`), and `geo` itself is a `SchemaMapDef` of its members' own names.
- `SchemaMap.declarations` is a `LinkedHashMap` and a duplicate name overwrites — the grammar layer doesn't dedupe.
- No production of the schema grammar takes the full `data-value`: `instance` takes a `core-value`, `atom-refinement` a
  braced `record-def`.
- `{` opening a type dispatches by one rule at every position, a declaration's body and a type slot alike: one consumed
  token plus one of lookahead (§12.2) decide a record body or the map. At a slot the record is a `RecordExpr`.
- `^` follows `!` and a name alone: after a bare name, an application or a parameter list at a type-def, and at a
  slot, it is a parse error naming the composition to write, for a record and a constructor alike. Only resolution
  knows what a name is, so a grammar that read `name ^` and let resolution refuse a constructor would carry one
  production for two verdicts. Lost: `name ^ { … }` refining a record, which spelled a derived record two ways.
- Nothing composes or subtracts at a slot: `&` or `-` after a slot's type, and a name before `{`, are
  parse errors naming the declaration to write (`inPlace`). A composition operand is read by `parseTypeRef`, which
  does not ask.
- `abstract` and `final` are marks at the type-def head and ordinary identifiers everywhere else — the parser decides
  on the word alone, never on what follows it. What may follow is a record body, a composition or a subtraction;
  anything else is a parse error at the mark. The mark is `StructuralTypeDef`'s, so no `!C { … }` entry, and so no
  resolved form, carries one.
- A mismatch names the construct the position admits, in the author's voice, not the token class.

Related: `design/schema-grammar-and-desugaring.md` (the desugaring phase that runs next),
`design/desugaring-forms-over-parameters.md`, `design/lexer-and-data-parsing.md` (the data grammar this imports),
`design/schema-side-diagnostics.md` (schema-side diagnostics and the recovering parse).

## Schema grammar (`tson-compiler/TsonSchemaParser.java`, `.../ast/schema/`)

`TsonSchemaParser` parses a schema document body (Part 2 §2.1, §5, §12.1) into a `SchemaDocument` — the
schema-grammar analogue of `Document`. It is **grammar-only**: no namespace resolution, no
materialization, no validation (those are the resolver's/linker's jobs).

- **`extends TsonDataParser`, same package** — §12.1 imports Part 1's `annotation`/`data-value`/directive
  grammar directly, so `TsonSchemaParser` calls straight into package-private methods rather than
  re-implementing them, adding only the schema-only tokens (`~ ^ & | ( ) < > ? ; -`).
- **The AST names a reference as the grammar writes it** (`ast.schema`). A reference is a `TypeRef`, sealed over
  `NameRef` and `ApplicationRef`. The model's `TypeRef` is a name only: resolution turns an `ApplicationRef` into the
  construction `meta.apply` (`ApplyBody`), since an application is sugar for it. The structural forms are expressions,
  not references: `ChoiceExpr`, `ArrayExpr`, `TupleExpr`, `MapExpr`. `TypeExpr` is any of them, a reference or a
  structural form, and is what §12.1's `type-expr` production parses to. A slot the grammar holds to a reference is
  typed by it: `MapExpr.keyType` is a `TypeRef` (`parseTypeRefHead`). `kind!` is no
  reference: a `DependentType`, a `FieldTypeExpr` beside `TypeExpr`.
- **The header is the data grammar's; the root's tag is this parser's rule.** `SchemaDocument(id, imports, body)`
  takes its `!!id` and `!!import`s off the stream's `DocumentStart`, then reads the root's annotations and requires
  the `!schema` tag (`expectSchemaTag`) before the schema map. The tag names the pre-loaded kernel's root `schema`, an
  alias of `meta.schema`, whatever the document imports, so it is matched as a spelling (`DocumentStart.SCHEMA_TAG`):
  which grammar the payload takes is settled before any name is looked up; an untagged root is a syntax error saying
  the document is data.
- **A schema map nests as an entry** (`nestedSchemaMap`, §4.1, §12.1). A `!` head spelled `schema`, or its
  target's path `meta.schema`, and followed by `{` reads `"!schema" ws schema-map`: the tag names what the root's
  does and is matched as a spelling for the same reason, so the payload is the schema grammar and never a data map,
  and no declaration of the document captures it — an import-free schema may declare its own `schema`, which the tag
  still does not name. It declares at least one member and takes no type parameters; the root alone may be empty, a
  schema that is its imports (SPEC-FEEDBACK.md #25), and `parseMembers` is told which it reads. Every schema map's
  members, the root's and each nested one's, go through `parseMembers` into the document's one
  declaration map, a nested map's under its path (`geo.address`, `geo.inner.deep`): the path is the member's identity
  and the key every later phase addresses it by. The entry `geo` is a `SchemaMapDef` of its members' own names, in
  source order. A recovered syntax error in a member is reported against its path.
- **`type-name = meta.identifier`, and that one rule replaces §12.1's number rule rather than joining it.**
  `expectTypeName` matches every declared name, type parameter and referenced name against
  `IdentifierProfile`, and `parseAtomRefinementOrInstance` matches each segment of the `!` head
  (`requireQualifiedName`). §12.1 states separately that
  "numbers are not declarable names"; identifier-Start is `XID_Start`, and every spelling the number grammar
  admits begins with a digit, a sign or a dot — all in token-Start only so a *number* can be an unquoted
  token — so the profile subsumes it and also catches the names that merely *begin* like a number (`42x`,
  `-foo`), which a number rule alone lets through. Field names are the one naming position the parser leaves
  alone: `field-name` stays lexical for the Class 1 reason (`design/lexer-and-data-parsing.md`), and
  `DefinitionResolver.requireIdentifier` applies the contract to the ones a declaration actually binds.
  §12.1's `type-name = meta.identifier` states it, and its note carries the field-name half.
- **`SchemaMap.declarations` is a `Map<String, Declaration>`** (a `LinkedHashMap`, insertion order
  preserved) — §3.4.1's Pass 1 shape and the schema's own `{type_name => top}`. A duplicate
  name overwrites, same "grammar layer doesn't dedupe" treatment the data grammar gives duplicate fields.
- **No production of the schema grammar takes the full `data-value`**, which §12.1 states.
  `instance`'s payload is a `core-value` (`Instance` wraps a `DataValue` with `typeRef` pre-set, no separate
  `target`); `construction-def` admits the implicit `&` before its trailing `record-def`; `field-modifier`'s
  value is a bare token or the void sentinel.
  - **`atom-refinement` is `"!" qualified-name ws "^" ws record-def`**, so the `^` branch requires a brace:
    `!integer ^ 5`, `!integer ^ !foo { … }` and `!integer ^ @doc:"d" { … }` are syntax errors, reported at the
    offending token, per declaration like every other schema syntax error.
  - An unquoted non-numeric type-argument always parses as a type reference, never a value literal — a
    deliberate grammar-layer deferral, classified at a later semantic layer.
- **A type reference's head is a `qualified-name`** (`parseTypeRefHead`, `requireQualifiedName`): `geo.address` and
  `geo.address<T>` parse, each `.`-separated segment an identifier, and the parser keeps the dotted text whole; it
  names the entry keyed by that path (`design/schema-resolution.md`). **The `<` is adjacent to the head** (§12.3):
  `box <text>` is a parse error naming the rule; inside the list whitespace and commas are free. The argument list is
  this grammar's alone, the data grammar having none ([TSON-DATA] §7.2.5).
- **`kind!` is read where a field's type is, and refused by name everywhere else** (§5.2, §12.1; `parseFieldType`,
  `parseTypeRefHead`). `parseFieldType` takes an adjacent `!` after the first name as the mark; `parseTypeRefHead`,
  which every other reference position reaches, refuses one with the message naming where it stands, so `[ kind! ]`,
  `box< kind! >`, `( kind! | text )`, `x => kind!`, a parameter's type and a field's value `~ kind!` are each that
  error. The brace dispatch takes an adjacent `!` after the first name as a map key, as it does `<`, so `{ kind! =>
  text }` reaches the same refusal and not a missing `:`. **The `!` is followed by whitespace** (§12.3), so `kind!}`,
  `a!b` and `kind!?` are parse errors; the token is one identifier (`a.b!` is refused), and a quoted token is never one
  (`"kind"!`).
- **A parameter may write a type after its name** (`type-param = param-name [ws ":" ws type-ref]`), on every
  type-def form alike. `parseTypeParamsOpt` still returns the names the type-def records; a written type goes to
  the declaration being parsed (`SchemaMap.Declaration.parameterTypes`), because it narrows what resolution
  derives rather than shaping the type-def, and the declaration survives every desugar rewrite of its type-def.
- **A `!` head behind a parameter list is the same production as one without** (§12.1's `instance =
  [type-params] "!" qualified-name ws core-value`) -- `box => <T> !meta.record { fields: { v => T } }`.
  §12.1 has one production for both, and its own note says so: "`!` opens an `instance`, with or without a
  preceding `<…>`". `Instance` carries
  the parameter list, and `parseTypeDef` reads that list *before* dispatching on `!` -- one token then
  decides.
  - **The payload is a `core-value`, and nothing narrower.** Which head a parameter list may precede is the
    resolver's question, not the grammar's: §5.10 admits `!meta.record` alone (a parametric record's explicit spelling),
    and `DefinitionResolver.parametricInstance` refuses any other head with the remedy in the message
    (`design/parametric-records.md`).
  - **An application is data too**: `!meta.array { element_type: box<text> }` is a `core-value`, the reference
    production being [TSON-DATA] §7.4's, and it is what the sugar `[box<text>]` expands
    to. What a payload cannot spell is sugar: `[text]` in a payload is a data array, never the array type, so a
    sugar argument there is named by the entry that declares it. That line falls where the
    grammars divide — a *type* position is schema grammar and takes the sugar forms, while `!C value` takes
    data.
  - A parameterized **atom refinement** is no form at all: §12.1 gives `atom-refinement` no parameter
    list, a refinement of an atom instance having no parameter to take, and the parser says so where the
    `^` is read.
- **`[definition-mark]` at the type-def head** (§12.1) — `abstract` or `final`, the words that say how the type may
  be realised, read by `parseDefinitionMarkOpt` before the parameter list and lowered by the resolver into
  `record.extension`. An unmarked declaration is OPEN, so the slot is optional and OPEN has no spelling.
  - **Sugar for a record definition's `extension`, and nothing else's.** `!meta.record { … }` states the field
    itself, so a mark before `!` is no production rather than a rule over the two statements. Lost: admitting the
    mark where `extension` is unwritten or agrees and refusing a contradiction — two cases the grammar needs none of.
    A declared application is its head's substitution, its `extension` the head's (§5.10), so it takes none either;
    one application marked alone is a composition, `abstract box<text> & {}`.
  - **One slot, not two flags.** The three ways a record may be realised are alternatives, so `x => abstract final
    { … }` is ungrammatical rather than a rule the resolver has to state and diagnose.
  - **The words are marks here unconditionally, and that is the whole of the reservation.** They stay ordinary
    identifiers at every other position — a declaration name, a field name, a field's type, an annotation name, a type
    argument — so no name leaves the namespace and [TSON-DATA] §7.4's "no reserved words" holds. What a schema
    declaring `abstract => { … }` gives up is naming it as a whole declaration body: `pet => abstract` is a
    declaration missing its definition, and `parseDefinitionMarkOpt` says so rather than leaving the type-ref parse to
    fail two tokens later.
  - **Deciding on the word alone is what keeps the marked composition writable.** `mid => abstract base & { … }` and
    `pet => abstract` differ only in what follows the head, so a conditional reading would have to give one of them
    up, and an abstract link in a chain is worth more than an alias to a type called `abstract`.
- **Two entry points, one grammar.** `parseSchemaDocument()` is fail-fast; `parseSchemaDocument(receiver)`
  reports each *declaration's* syntax error and resynchronises to the next, handing back no document at all
  if it reported anything. The mechanics, the resync rule and the two failures that stay fail-fast are in
  `design/schema-side-diagnostics.md` under "Schema-side diagnostics", with the rest of the diagnostics model.
- **A mismatch names the construct the position admits, not the token class** — `expect` takes that
  construct in the author's voice, and every call site here is phrased that way (`"a record field's ':'"`,
  `"a choice type's closing ')'"`), never as the enclosing construct. One position goes further and names
  the *fix*: an inline atom refinement or constructor application (`quantity: !integer ^ { min: 1 }`),
  rejected at a type-ref position with the "declare a named type and reference it by name" correction
  (§5.3). An element `?` and a size specifier are legal at a type-ref position, so neither has a diagnostic
  of that kind.
- **One production per container, reachable from `type-ref`** — `ArrayExpr`, `TupleExpr`, `MapExpr`, each
  admitting a size specifier after `;` and an element `?` at *every* position. §12.1 has one bracket
  production and one map production: every form is its construction, written in place (§5.3), so a sized form needs no
  declaration-level tier to carry it, and `type-def` reaches each container through `type-ref` like anything
  else, with no tie-break between a declaration-level and an inline spelling to state.
  - **Nesting is the recursion in `ElementType`**, which holds a plain `TypeExpr` — `[[T; 2]; 3]` and
    `{text => [order; 1..]}` and `{text => {text => integer}}` need no second node family.
  - **An element's `?` and a field's own `?`s cannot collide**: a field is `field-name ["?"] ":" type-ref
    ["?"]`, so in `xs?: [T?]?` the first belongs to the name (the key may be omitted), the inner to
    `element-type`, and the outer to the field's type (the field may be written `_`).
- **A field has one slot per question** (`FieldDef.omittable`, `FieldType.voidable`, the modifier), and the
  parser only records the marks: which combinations are refused is `FieldModifiers`', after parsing. The
  name's `?` needs no lexer change — `?` is always a token of its own, and `consumeAdjacentQuestion` holds it
  to the name as it holds the other to the type. A group member takes both `?`s — the name's makes it
  optional within its option — and refuses a modifier outright, its presence being the group's (§5.11).
  `|` separates a group's options and the members of one option are separated as record entries are; `)+`
  marks the at-least-one group, `+` binding to the `)` as `?` does. `checkGroupShape` refuses every group that
  restates plain fields or another group, so each presence rule has one spelling ([TSON-SCHEMA] §5.11).
  - A map key stays `type-name ["<" type-args ">"]` and nothing else — not a paren type, not a bracket form
    — which is what holds the brace dispatch below to its lookahead budget; a composite key earns a named
    declaration and the explicit `!meta.map { key_type: … }` form.
- **`{` opening a type dispatches by consuming one token and inspecting** (`parseBraceType`/
  `braceOpensMap`) — [TSON-DATA] §2.8's record/map idiom, imported wholesale into the schema grammar as
  §12.2 asks, one rule for a declaration's body and a type slot. `}`, `(` (a leading field group) and `@`
  (annotations, which the map sugar admits nowhere inside its braces) commit to a record; a name followed by `=>`,
  or by `<` opening a generic key's arguments, commits to a map; a name followed by anything else is a record whose
  field is missing its `:`. A `{` or `[` after the brace is refused there, a map's key being a name. At a slot the
  record is a `RecordExpr`, wherever a container may stand; at an argument or a parameter's bound it parses and a
  later phase refuses it, as it does a container there.
  - **A record body stays a record body wherever the grammar already fixed one** — a composition tail, a
    constructor vocabulary — so `config & {text => text}` fails at the `=>`, named as
    "a record body's entries are `name: type`; `=>` begins a map type only where a type is expected".
  - **One consequence of the dispatch is worth knowing before you write the test.** `{text? => integer}` is
    `name` followed by `?`, so it commits to a *record* before the `=>` is read, and the author gets a
    record-field diagnostic — while `{pair<text>? => integer}`, whose `<` commits to a map first, gets the
    map rule. Both are rejected (a `?` marks a map's *value*, never its key); only one mentions maps. §5.3
    states the interaction at the dispatch, and buying the better message with a third token of lookahead is
    a bad trade §12.2's stated budget — one consumed token plus one of lookahead — declines on the same
    terms.
