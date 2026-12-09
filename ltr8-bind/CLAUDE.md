# ltr8-bind — the generic binding engine

Describes how a Java class maps to a data form, as descriptors a serialization library walks. Depends on nothing.
Outstanding work is in this directory's `BACKLOG.md`, not the root one.

- Knows nothing of schemas. A binding profile name is opaque — matched by equality, never interpreted.
- Constructor selection is by `@Profile`, never by matching a field set.
- Registration is `DataBindContext.Builder`'s and closes at `build()`.
- A cyclic type graph resolves through a deferred supplier held in `Memoized` (`RecursiveModelTest`); laziness stays
  confined to the cyclic edge. A descriptor is cached only together with every descriptor its deferred edges reach,
  so a refusal leaves nothing behind that reaches it (`RecordRefusalTest`).
- A class joins its open unions when its component is cached, never while it resolves
  (`OpenUnionMembershipTest`).
- A name index is built once per class (`DataClassRecordFieldIndexTest`). A class's component names are distinct
  across every finder, `@Unbound` ones included and the `Annotations` carrier not (`RecordRefusalTest`).
- A refusal's own `getMessage()` is the fact: a `DataBindException` raised while describing a class passes up
  unwrapped, however deep the class sits (`RecordRefusalTest`).
- A bridged class is concrete, declares `ToData<S>` itself and has a public constructor taking exactly `S`
  (`ToDataBridgeTest`); `S` is described as any class is, and must be a record by its own components
  (`KindConflictRefusalTest`).
- An atom says its way in, `@Atom` on one public constructor or static method of its own, and its way out, `@Atom` on
  one public instance method or `ToData<S>`, possibly inherited; nothing is found by name, and the halves carry one
  value up to boxing. A `ToData` class marking no `@Atom` is a bridged class (`AtomFormTest`). `@Atom` on a class
  described as anything else, or on a super class's static method, refuses the class (`UnreadAtomRefusalTest`), save
  on an instance method a class described as an atom may inherit; on a record, described or registered bare, it is a
  second way to write it, refused naming `registerAtom(Class, bridge)` as a record's atom form (`AtomFormTest`).
- A binding annotation is never silently ignored: `@Field`, `@Union` or `@Unbound` is applied, or the class is
  refused (`IgnoredAnnotationRefusalTest`); a component's members merge `@Field` by attribute and must agree
  (`ComponentAnnotationPrecedenceTest`).
- What each kind reads of a class, its class-level marks and the walks over its members, is one table, `KindMarks`,
  applied for every kind of either entry point; a binder runs no walk of its own (`KindConflictRefusalTest`).
- `registerAtom(Class)` judges the class like describing it, refusing a mark its atom form does not read;
  `registerAtom(Class, bridge)` is an override, and sets the class's marks aside unread.
- A `@Field` bridge or a registered atom's, unlike a `ToData` class, may inherit `DataBridge<D, O>`; both arguments
  must resolve to classes, and a registered atom's `O` is the atom's class (`BridgedFieldTest`, `RecordRefusalTest`,
  `AtomBridgeRegistrationTest`).
- A descriptor's plain methods (`DataClassField`'s `get`, `set` and `isPresent`, `DataClassBridge`'s `toData` and
  `toObject`) run over its handles adapted once, in its constructor, and called with `invokeExact`. An unchecked
  throwable passes through as itself and a checked one arrives in an `UndeclaredThrowableException`, which is
  `DataCalls.unchecked`, public for a caller of the handles (`DataClassFieldConveniencesTest`,
  `DataClassBridgeConveniencesTest`, `DataCallsTest`).
- Also describes an interface (`getProtocol`); an exchange's invoker catches and wraps no throwable (`ExchangeHandlerTest`).
- The binder's tests (`src/test`) never see the examples: each asserts on the descriptor it gets back and invokes its
  handles itself, so a round trip through a mapper cannot stand in for what the descriptor guarantees. A test whose
  subject is a mapper lives in `src/examplesTest`, run by the `examplesTest` task, which may reuse `src/test`'s
  fixtures.
- A handle over a host class is built through the lookup given for that class's own module (`Builder.lookup`), and
  otherwise the public lookup; a lookup reaches a class, never a member the rules would not bind, and a module takes
  one lookup (`SuppliedLookupTest`, `SuppliedLookupNamedModuleTest`). The rules bind public members alone, save a
  record's canonical constructor unless private, since the language makes it as accessible as the record
  (`CanonicalConstructorAccessTest`).
