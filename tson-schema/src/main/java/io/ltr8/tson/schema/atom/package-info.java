/**
 * What every atom family shares, whichever namespace declares it.
 *
 * <p>The contract a family's library states and a reader asks: {@code AtomType}, which reads text to a host value and
 * refuses with an {@code AtomTypeException}; the {@code AtomFamily} a constraint record is read by; and the
 * {@code AtomLibrary} a schema document declares its families in, composed into an {@code AtomVocabulary}. It is here,
 * below every parser, so that a registry of schemas can carry the vocabulary its schemas are read by. A parser is
 * written with {@code AtomTypeParser}'s answers to a binding and {@code LengthRefusal}, so a library in a module of
 * its own needs this package and no other module's.
 *
 * <p>And the number token: {@code DataNumbers}, [TSON-DATA] §7.6's grammar, and {@code NumberNarrowing}, an exact
 * value to the host class a binding asks for. Both encodings' engines read and bind a number with no type annotation
 * through them, so a processor composed without numeric.tn's library still reads one; they are here, below that
 * library, because its parsers read through the same two.
 *
 * <p>And the facet-comparison mechanics: {@code AtomNarrowing}, behind {@code Atom.constraintsCheck} (does a
 * refinement tighten its source?), and {@code AtomCoherence}, behind {@code Atom.coherenceCheck} and
 * {@code Product.coherenceCheck} (does one body's own facets admit any value?). A family says which of its fields is
 * which kind of facet; how a facet is compared is said here, once, for every namespace's families.
 *
 * <p>No schema entry is bound to a class here: the kernel's {@code atom} namespace declares annotations and the
 * {@code atom.specification} mixin, whose {@code spec} field a family composing it carries as its own.
 */
package io.ltr8.tson.schema.atom;
