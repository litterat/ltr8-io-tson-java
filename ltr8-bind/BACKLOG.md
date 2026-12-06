# Backlog — ltr8-bind

Outstanding work on the binding engine and nothing else: every entry is something someone could pick up. An item that
ships comes out entirely, and a won't-do is not an entry.

- [ ] **A concrete sealed class whose own descriptor is the union cannot be written as itself.** A sealed class that
  can be instantiated and is described as a union, the root of a hierarchy or one between that is no `@Record`,
  `@Tuple` or `@Transparent`, is no member of that union, and an instance of it is refused by both mappers ("Class not
  of union type"): its one descriptor is the `DataClassUnion`, which names its members and cannot describe the class
  as one of them. A concrete sealed class carrying `@Record` is described as a record alone, so an instance of a class
  it permits, at a position of its type, is written as the root and loses its own fields (`RecRootLeaf(1, 2)` writes
  `{a=1}`). Both need a second description of one class, which is a ruling on the descriptors before it is work.
- [ ] **An accessor overridden with a computed body is read through the override.** `ImmutableFinder` matches a super
  class's `f()` returning `f` as the accessor, and virtual dispatch reaches a subclass's `f() { return "computed"; }`,
  so the class writes `{f=computed}` and a round trip loses the stored value (reproduced by probe). Reach the field
  without dispatch, or refuse an accessor overridden by a method that does not return its field, with a round trip.
- [ ] **`@Atom` on an interface's instance method is neither applied nor refused, awaiting a ruling.** An atom
  implementing the interface may or may not take it as its way out. Rule on it: refuse it, as
  `ComponentAnnotations.refuseAtom` refuses `@Atom` on a class described as something else
  (`UnreadAtomRefusalTest`), or apply it, with a test either way.
- [ ] **Prose outside `ltr8-bind` states rules the binder has changed.** `tson-schema/CLAUDE.md`,
  `skills/tson-java/references/bindings.md` and `IntegerType`'s Javadoc (`tson-schema`) say a class with more than one
  public constructor needs `@Record` on the canonical one, which a Java record does not. A comment in
  `tson-compiler`'s `DataClassObjectReader` says a class joins its union as it is analysed, where it joins once its
  component is cached. Correct each.
- [ ] **A bound class is reached through `MethodHandles.publicLookup()` alone, so it must be public in a package
  its module exports.** Every handle the analysis builds over a host class (`Members`, `RecordFields`,
  `RecordCreators`) comes from the public lookup, so a record a JPMS application keeps in an unexported package, or a
  package-private one, cannot be bound, and `opens` does not help: nothing calls `privateLookupIn`. Take a
  caller-supplied `Lookup` on `DataBindContext.Builder`, one per context or one per package for a deployment
  binding classes from several modules, and build a host class's handles through it, the public lookup staying
  the default. With a test binding a non-public record through a supplied lookup, and one showing the refusal
  without it names the class and the fix.
- [ ] **The tests of the mappers' own contract sit among the binder's.** `ArrayMapperRootTest`,
  `ArrayMapperInputTest`, `ArrayMapperArityTest` and `MapMapperRootTest` assert what a mapper does with its own data
  form (the root it refuses, the input it leaves alone, the arity it reads), not what the binder describes; nine more
  tests are named `*MapperTest` and unsorted. Give the `examples` source set tests of its own and move there each
  test whose subject is a mapper. A test that uses a mapper only to drive a round trip stays with the binder,
  `NamedModuleBindingTest` among them.
