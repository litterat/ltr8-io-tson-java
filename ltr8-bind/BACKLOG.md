# Backlog — ltr8-bind

Outstanding work on the binding engine and nothing else: every entry is something someone could pick up. An item that
ships comes out entirely, and a won't-do is not an entry.

## Before the module moves to its own repository

What a caller can see is settled while the callers build with it: a changed signature is one pull request here, and
a release there with a version change here once the module is a dependency. Rulings first, since each fixes what the
steps after it build on.

1. [ ] **The Java floor, awaiting a ruling.** The module needs Java 25: `DataBindContext` and `HostLookups` hold a
   `ScopedValue`, final in 25, and `ImmutableFinder` reads a constructor's bytecode through `java.lang.classfile`,
   final in 24, to find the field each parameter is stored in. `ltr8-unicode-identifier` publishes for Java 21. Rule
   on 25 as the published floor, or on what stands in for the two below it; reading a class file with no dependency
   has no counterpart before 24.
2. [ ] **Three rulings under "Describing a class" change a descriptor or a refusal a caller sees**: a concrete sealed
   class's second description, `@Atom` on an interface's instance method, and `DataClassRecord.isMutable()`. Make
   them before the move; the other entries there are defects a release can carry.
3. [ ] **A descriptor can be built and extended by anyone, awaiting a ruling.** `DataClass` is an open abstract class
   and each kind has public constructors over raw handles, so a caller's `switch` over the kinds is not exhaustive
   and a walker can be handed a descriptor the binder never judged; no module of this build constructs or extends
   one. `DataClassRecord.fields()`, `DataClassTuple.elements()` and `DataClassUnion.memberTypes()` return the array
   the descriptor holds. Rule on sealing `DataClass` over its seven kinds, on construction leaving the exported
   surface (the binders sit in another package of the module), and on copies or unmodifiable lists.
4. [ ] **A handle is called through `invoke` inside a `try`.** Some two dozen accessors across the descriptors
   return a `MethodHandle` whose signature is stated in Javadoc alone and whose call `throws Throwable`; only
   `DataClassField` (`get`, `set`, `isPresent`) and `DataClassBridge` (`toData`, `toObject`) offer a plain method
   beside the handle. Give every other handle one, under `DataCalls`' rule: a record's and a tuple's construction,
   an array and a map read and filled with no iterator object threaded through, an annotated box, and a primitive
   field read without its box. An implementation is held on the branch `feat/bind-plain-methods`, with its tests, an
   allocation test and a JMH benchmark as a `bench` source set; it waits on a ruling on the surface's shape. Measured
   there on JDK 25: a handle adapted once reads a record of four fields in 14.8 ns against 16.7 ns for `invoke` with
   `Object` arguments, a map of eight in 34 ns against 89 ns, and allocates what the same work written directly does.
5. [ ] **What a class says is read where it is judged.** Eleven classes of `analysis` read an annotation, and
   `DataClass`'s constructor and `DataNameBinder.ofClasses` read `@Typename`. `ClassSignals` collects a class's own
   marks into a value `Kind.of` decides from, and `ComponentAnnotations` merges a component's `@Field`, `@Union`
   and `@Unbound` across its members; the rest read an annotation where they judge it. Collect what a class and its
   members say (marks, names, required, bridges, order, profiles, union members, type name) into one model, so that
   no binder reads an annotation; the tests hold the behaviour. Whether the model is then a source a caller
   supplies is a ruling for a second source to inform: Jackson's annotations, in a module of its own so this one
   keeps no dependency. A source keeps two rules of this module: a mark it does not read refuses the class
   (`IgnoredAnnotationRefusalTest`), and a refusal names the mark as the class wrote it.
6. [ ] **A namespace has no Java form, awaiting a ruling.** A format's name reaches a class through a
   `DataNameBinder` the caller writes, a map, a package scan or the classes' own `@Typename`s, and `getProtocol`
   describes an interface's methods and nothing it nests. A class or interface nesting its records is a namespace
   in Java: the nest is the namespace, a nested class's name its type's, and an interface's methods exchanges over
   those types. Rule on whether a nest is described as one thing, its member types by name and its exchanges where
   it has methods, and on whether `DataProtocol`, `DataExchange` and `DataExchangeHandler` are in a first release
   as they stand: they are exercised in this build by their own tests alone, and `ProtocolBinder` refuses
   promise-typed returns so that async can arrive as a handler type of its own.
   `getDescriptor(String schemaTypeName)` names a schema in a module that knows none; the ruling names what it
   takes.
7. [ ] **An enum is written as its constants' names and nothing else, awaiting a ruling.** `EnumStringBridge` crosses
   by `name()` and `valueOf`, so a constant cannot stand for text that is no Java identifier. The root backlog's
   "Whether a closed set of text binds to a host enum" may rule that such a set binds to an enum; a constant then
   needs a way to state its spelling in the data, and two constants of one spelling refuse the enum.

## A second source

- [ ] **Jackson's annotations describe a class, in a module of its own.** Once step 5's model is a source a caller
  supplies. `@JsonProperty` is `@Field`'s name and required, `@JsonCreator` is `@Record` on a constructor or an
  atom's way in by its mode, `@JsonValue` an atom's way out, `@JsonIgnore` `@Unbound`, `@JsonSubTypes` `@Union`,
  `@JsonPropertyOrder` `@FieldOrder` and `@JsonTypeName` `@Typename`. A Jackson annotation with no counterpart
  (`@JsonUnwrapped`, `@JsonAnySetter`, `@JsonFormat`) refuses the class, as a mark this module does not read does,
  and so does a class marked in both vocabularies that disagree. The module depends on `jackson-annotations` alone,
  and this one still on nothing.

## Describing a class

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
- [ ] **A union refuses an enum constant that has a body.** `DataClassUnion.checkIsMember` asks
  `isMemberType(value.getClass())`, and a constant with a body is an instance of its own anonymous class, not of the
  enum. So `record Tagged(@Union({ Op.class, Integer.class }) Object tag)` refuses `Op.PLUS` where `PLUS` has a body,
  through the constructor handle and the accessor alike ("Value '…$Op$1' not in valid types […$Op, java.lang.Integer]");
  the example mappers ask with `getDeclaringClass()` and hide it. Ask with the enum's declaring class, with a test
  through both handles.
- [ ] **`@Profile` on a constructor nothing builds the class through is neither applied nor refused.**
  `RecordConstructors` selects among the public constructors and a record's canonical one, so a context naming the
  profile of a package-private non-canonical `@Profile` constructor falls back to the class's usual constructor and
  binds another shape. Refuse it, as `KindMarks` refuses `@Record` on such a constructor
  (`RECORD_ON_HIDDEN_CONSTRUCTOR`, `KindConflictRefusalTest`), with a test.
- [ ] **`DataClassRecord.isMutable()` is always false, awaiting a ruling.** `RecordBinder` passes `false` for every
  class, a getter and setter class included, and nothing reads it. Rule on it: compute it from the class, with a test,
  or remove the method and the constructor parameter.
