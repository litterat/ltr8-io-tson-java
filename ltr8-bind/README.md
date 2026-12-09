# ltr8-bind

ltr8-bind describes how a Java class maps to a data form. Asked about a class, it returns a descriptor, a `DataClass`,
that says which form the class takes and has the methods that take a value of it apart and build one again.
A serialization library walks those descriptors to read and write its own format.

It is not a serialization library: it knows no wire format and no schema, and does no I/O.

## Requirements

- Java 25.
- JPMS module `io.ltr8.bind`, exporting `io.ltr8.bind` (the context and the descriptors), `io.ltr8.bind.annotation`
  and `io.ltr8.bind.bridge`.
- No dependencies.
- Maven coordinates `io.ltr8:ltr8-bind`.

## A first look

A Java record needs nothing added:

```java
public record Point(int x, int y) { }
```

A `DataBindContext` describes it as a `DataClassRecord`. Its fields read a value apart, and `construct` builds a
value from the fields' values, in field order:

```java
DataBindContext context = DataBindContext.builder().build();
DataClassRecord point = (DataClassRecord) context.getDescriptor(Point.class);

Point p = new Point(1, 2);
for (DataClassField field : point.fields()) {
    System.out.println(field.name() + " " + field.type() + " = " + field.get(p));
}
// x int = 1
// y int = 2

Object[] values = { 3, 4 };
Point q = (Point) point.construct(values);   // Point[x=3, y=4]
int x = point.fields()[0].getInt(q);         // 3, unboxed
```

Every descriptor calls the class this way: a plain method per operation, `get`, `set`, `construct`, `create`,
`size`, `put` and the rest, that throws no checked exception. Beside each sits the `MethodHandle` it runs over
(`accessor()`, `constructor()`, ...), for a caller composing handles of its own.

Each field's `dataClass()` is the descriptor of the field's own type, here a `DataClassAtom` for `int`, so a walk
recurses until it reaches atoms. The source tree's `src/examples` holds two complete walks: `MapMapper` writes a value
as nested `Map<String, Object>`s and reads it back, and `ArrayMapper` does the same with `Object[]`. They are examples
to copy from, in a module of their own (`io.ltr8.bind.examples`), and are not part of the jar:

```java
MapMapper mapper = new MapMapper(context);
Map<String, Object> data = mapper.toMap(new Point(1, 2));   // {x=1, y=2}
Point back = (Point) mapper.toObject(Point.class, data);
```

## What a class is described as

| Descriptor           | Data form                    | Java                                                     |
|----------------------|------------------------------|----------------------------------------------------------|
| `DataClassRecord`    | named fields                 | a `record`; a class marked `@Record`                     |
| `DataClassTuple`     | positional elements          | a `record` marked `@Tuple`                               |
| `DataClassUnion`     | one of several classes       | a `sealed` type; an abstract type marked `@Union`        |
| `DataClassAtom`      | one scalar                   | see below                                                |
| `DataClassArray`     | a sequence                   | a Java array; a `Collection`                             |
| `DataClassMap`       | keys and values              | a `Map`                                                  |
| `DataClassAnnotated` | a value with its annotations | `Annotated<T>`                                           |

An atom is a primitive or its box, a `String`, `BigInteger`, `BigDecimal` or `Date`, an enum, a class marking
`@Atom`, or a class registered as an atom on the context.

Any descriptor may carry a `DataClassBridge`: a value crosses to another class before it is walked (`toData`) and back
after (`toObject`). An enum crosses to its constant's name, a class implementing `ToData<S>` to its `S`, and a
`@Transparent` record to its one component.

A class says what the Java alone does not with the annotations in `io.ltr8.bind.annotation`:

| Annotation     | Says                                                                                               |
|----------------|----------------------------------------------------------------------------------------------------|
| `@Record`      | a class that is not a Java `record` is a record; on a constructor, the one it is built through     |
| `@Tuple`       | this `record` is written by position, not by name                                                  |
| `@Union`       | on an abstract type, a union of the classes listed, open where none are                            |
| `@Atom`        | one scalar: on a public constructor or static method the way in, on an instance method the way out |
| `@Transparent` | this one-component `record` is written as its component                                            |
| `@Field`       | a component's name in the data, that a read must supply it, or the bridge it crosses               |
| `@FieldOrder`  | the order of a record's fields                                                                     |
| `@Unbound`     | a component that belongs to the class and is not part of its data                                  |
| `@Profile`     | the binding profiles a constructor serves                                                          |
| `@Typename`    | a name the class gives itself, exposed as `DataClass.typeName()`, with no meaning here             |

A `@Record` class's fields are those its constructor stores, its public non-final fields, and its public getter and
setter pairs. `@Union` on a component lists the classes its value may be, where its declared type does not say.

```java
public sealed interface Shape permits Circle, Square { }
public record Circle(@Field("r") double radius) implements Shape { }
public record Square(double side) implements Shape { }

public final class Sku {
    private final String code;

    @Atom
    public Sku(String code) { this.code = code; }

    @Atom
    public String code() { return code; }
}

public final class Line {
    private final Sku sku;
    private final int quantity;

    @Record
    public Line(Sku sku, int quantity) {
        this.sku = sku;
        this.quantity = quantity;
    }

    public Sku sku() { return sku; }

    public int quantity() { return quantity; }
}
```

`Shape` is a `DataClassUnion` of `Circle` and `Square`, and `Circle`'s one field is named `r`. `Sku` is a
`DataClassAtom` whose bridge crosses to `String`. `Line` is a `DataClassRecord` with the fields `sku` and `quantity`,
found by reading which field its constructor stores each parameter in. `@Record` shares its simple name with
`java.lang.Record`, so import it by name: under `import io.ltr8.bind.annotation.*;` it does not compile.

`Annotations`, `Annotated<T>` and `AnnotatedMap<K, V>` carry metadata a format attaches to a value: a record component
of type `Annotations` receives the record's own (`DataClassRecord.annotationsCarrier()`), and `Annotated<T>` boxes any
other position.

## Rules a newcomer meets

- **Describing a class succeeds or is refused.** `getDescriptor` returns a descriptor or throws a `DataBindException`
  whose message names the class, what is wrong and, where there is one, the fix. A binding annotation is applied or the
  class is refused; nothing is guessed. `@FieldOrder` on a `@Tuple` record, which nothing would read, is refused: the
  class "carries @FieldOrder, but is a @Tuple, written as its components by position; an order applies only to a class
  described by its own components, so remove it".
- **A context is fixed when it is built.** Atoms, the profile and the name binder are set on
  `DataBindContext.Builder`. `build()` applies them, and throws `IllegalArgumentException` for a bad registration,
  such as a class registered twice. A built context has no setters and caches the descriptors it builds; one context
  may be shared between threads.
- **Bound members are public, and a class that is not needs its module's lookup.** A class is read and built
  through public members alone, save a record's canonical constructor, which binds at the record's own access
  unless private. One that is itself public, in a package its module exports, needs nothing more. One that is not, a
  package-private record or a class in an unexported package, is reached once the context is given a lookup made in
  its module, `DataBindContext.builder().lookup(MethodHandles.lookup())`; without it the class is refused, naming
  that call.
- **A profile chooses among constructors.** A context built with `profile("api-2")` describes a class through its
  constructor marked `@Profile("api-2")`, and a class with none for that profile through its usual one:

  ```java
  public record Order(String sku, int quantity, String currency) {
      @Profile(value = "api-2", fields = {"sku", "quantity"})
      public Order(String sku, int quantity) { this(sku, quantity, "AUD"); }
  }
  ```

  Under `DataBindContext.builder().profile("api-2").build()`, `Order`'s fields are `sku` and `quantity`; under any
  other context they are `sku`, `quantity` and `currency`. The name is opaque, matched by equality.
- **A type you do not own crosses by a bridge.** A `DataBridge<D, T>` converts between a Java type `T` and a data type
  `D`. Registered with `registerAtom`, it makes `T` an atom; named by `@Field(bridge = ...)`, it applies to one
  component. `registerAtom` without a bridge describes a class as an atom the format reads and writes itself:

  ```java
  DataBindContext context = DataBindContext.builder()
          .registerAtom(Pattern.class, new PatternStringBridge())
          .registerAtom(UUID.class)
          .build();
  ```

  A class of your own can instead implement `ToData<S>` and declare a public constructor taking exactly `S`.
- **A descriptor is called through its plain methods.** `field.get(record)`, `record.construct(values)`,
  `array.put(array, index, element)`: each runs over its handle, adapted once when the descriptor is built, and
  allocates nothing beyond what the class itself does, save an iterator over a Java array; a primitive read as `Object`
  is boxed, which `getInt`, `getLong`, `getDouble` and `getBoolean` avoid. What the class throws arrives as itself where
  it is unchecked, and wrapped in an `UndeclaredThrowableException` where it is checked; an argument of the wrong class
  is a `ClassCastException`. An array is read by index where `indexed(array)` says that is constant time, a Java array
  or a `RandomAccess` list, and otherwise through `iterator(array)`, the collection's own; it is filled by
  `create(size)` and `put` at each index from 0 up. A map is read through `iterator(map)`, its own entry iterator. The
  handles stay, unchanged, for a caller composing them, called with `invoke` inside `catch (Throwable)`.
- **A cyclic type graph resolves.** A record that reaches itself is described; the edge back is resolved on first use.
- **Names and interfaces.** `getDescriptor(String)` resolves a name a format carries to a class through the context's
  `DataNameBinder` (`DataNameBinder.ofMap(...)`, or one of your own), and `getProtocol(Class)` describes a public
  interface as `DataExchange`s, each a request, a response and declared errors.

## Background

The design follows Brian Goetz's
[Towards Better Serialization](https://openjdk.org/projects/amber/design-notes/towards-better-serialization): a
class's data form is reached through its public API, its constructors and accessors, rather than its private state.
Taking a value to data and back as an embedding-projection pair, and sorting classes by the data form they take, come
from the amber-dev thread
[Implementing Towards Better Serialization](https://mail.openjdk.org/pipermail/amber-dev/2020-August/006445.html).

## Licence

Apache License 2.0; see [LICENSE](LICENSE).
