package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.ReferenceGrammar;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.unicode.units.Quote;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A reference -- an instance of the kernel's {@code meta.ref} ([TSON-SCHEMA] §4.2) -- as the atom held in a
 * definition's place: a {@link TypeRefAtom} where {@code of} is a constructor, so a value is a type's name, and a
 * {@link ValueRefAtom} where it is none, so a value is a value's qualified name ({@link RefBody#namesTypes}).
 *
 * <p><b>Two modes.</b> {@link #construct} judges a name where the reference was linked: a type's name a member of the
 * closure its members were computed over, a value's name by what it reaches there (§5.12). A name a schema document
 * writes resolves in that schema, which that closure does not hold, so {@link #namesOnly} reads the grammar alone and
 * the schema's link judges the name (§8.1).
 */
public final class RefTypeConstructor extends AtomTypeConstructor<RefBody, RefTypeConstructor.RefAtom<?>> {

    @SuppressWarnings("unchecked") // the class of every RefAtom, whatever its natural type
    private static final Class<RefAtom<?>> ATOM = (Class<RefAtom<?>>) (Class<?>) RefAtom.class;

    private RefTypeConstructor(AtomMethods<RefAtom<?>> methods) {
        super(RefBody.class, methods);
    }

    /**
     * The atom each segment of a name is read by, built on the first read: the kernel's library holds this constructor,
     * so a field built with the class would ask for the library while it is being built.
     */
    private static final class Names {

        static final RuntimeAtom<IdentifierType, String> IDENTIFIER = IdentifierTypeConstructor.builder().build()
                .construct(IdentifierType.IDENTIFIER);
    }

    private static final AtomMethods<RefAtom<?>> METHODS = AtomMethods.stated(ATOM)
            .atom(TypeRefAtom.class, TypeRef.class)
            .atom(ValueRefAtom.class, ValueRef.class);

    /**
     * A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. A
     * {@code String} is a type's canonical text or a value's name, judged as the natural read judges it, and is
     * written as it is, judged by nothing.
     */
    public static Builder<RefBody, RefAtom<?>> builder() {
        return builder(METHODS, RefTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> switch (atom) {
                    case TypeRefAtom types -> types.read(text, begin, end).text();
                    case ValueRefAtom values -> values.read(text, begin, end).name();
                })
                .writes(String.class, (atom, sink, name) -> sink.append(name));
    }

    /** {@code definition}, judging a name where it was linked. */
    @Override
    public RefAtom<?> construct(RefBody definition) {
        return construct(definition, true);
    }

    /** {@code definition}, read where a name resolves in the document being read: the grammar alone. */
    public RefAtom<?> namesOnly(RefBody definition) {
        return construct(definition, false);
    }

    private RefAtom<?> construct(RefBody definition, boolean judges) {
        return definition.namesTypes() ? new TypeRefAtom(definition, judges, methods())
                : new ValueRefAtom(definition, judges, methods());
    }

    /** A reference's atom, of either kind: what a registered read or write is handed. */
    public abstract static sealed class RefAtom<T> extends RuntimeAtom<RefBody, T>
            permits TypeRefAtom, ValueRefAtom {

        private final boolean judges;

        RefAtom(RefBody definition, boolean judges, AtomMethods<?> methods) {
            this.judges = judges;
            super(definition, methods);
        }

        /** Whether a name is judged where the reference was linked, or read by the grammar alone. */
        public boolean judges() {
            return judges;
        }
    }

    /**
     * A reference that names types: a value is read by {@link ReferenceGrammar} into the {@link TypeRef} it is, and is
     * judged one of the reference's linked members, which carries the closure it finds its referent in. A type's name
     * is its path from the root, judged as one name. A {@code String} is its canonical text, judged alike.
     */
    public static final class TypeRefAtom extends RefAtom<TypeRef> {

        private TypeRefAtom(RefBody definition, boolean judges, AtomMethods<?> methods) {
            super(definition, judges, methods);
        }

        /** {@link ReferenceGrammar} reads a whole {@code String}, so the slice is taken as one. */
        @Override
        public TypeRef read(CharSequence text, int begin, int end) {
            TypeRef parsed = ReferenceGrammar.parse(text.subSequence(begin, end).toString());
            List<String> segments = new ArrayList<>(parsed.segments().size());
            for (String segment : parsed.segments()) {
                segments.add(Names.IDENTIFIER.read(segment));
            }
            TypeRef reference = TypeRef.of(String.join(".", segments));
            if (!judges()) {
                return reference;
            }
            RefBody kind = definition();
            if (kind.memberNames().contains(reference.name())) {
                return reference.withClosure(kind.closure());
            }
            throw new AtomValidationException(Quote.of(reference.text()) + " is not a member of this kind -- expected "
                    + "the name of a type whose value IS-A '" + kind.of().text() + "', one of " + kind.shownMembers(),
                    "one of (" + String.join(", ", kind.shownMembers()) + ")");
        }

        @Override
        public void write(StringBuilder sink, TypeRef value) {
            sink.append(value.text());
        }

        /** A value is judged as a read of its text is, since a write judges nothing. */
        @Override
        public void validate(TypeRef value) {
            read(value.text());
        }
    }

    /**
     * A reference that names values: a value is a qualified name ({@link ReferenceGrammar#valueName}) read into the
     * {@link ValueRef} a host receives. Where the reference was linked over a whole closure ({@link RefBody#values}),
     * the name is judged by what it reaches there and the value is delivered; a name reaching nothing, a type, or a
     * value whose type is no {@code of} is a constraint the value breaks. A reference whose schema is still resolving
     * has nothing to reach yet and reads the grammar alone. A {@code String} is the name, judged alike.
     */
    public static final class ValueRefAtom extends RefAtom<ValueRef<Object>> {

        private ValueRefAtom(RefBody definition, boolean judges, AtomMethods<?> methods) {
            super(definition, judges, methods);
        }

        /** {@link ReferenceGrammar} reads a whole {@code String}, so the slice is taken as one. */
        @Override
        public ValueRef<Object> read(CharSequence text, int begin, int end) {
            TypeRef read = ReferenceGrammar.valueName(text.subSequence(begin, end).toString());
            ValueRef<Object> cell = ValueRef.to(read.name());
            Optional<RefBody.Values> values = judges() ? definition().values() : Optional.empty();
            if (values.isEmpty()) {
                return cell;
            }
            try {
                cell.deliver(values.get().reach("this reference", read));
            } catch (SchemaValidationException refused) {
                throw new AtomValidationException(refused.getMessage(),
                        "the name of a value of '" + definition().of().text() + "'");
            }
            return cell;
        }

        @Override
        public void write(StringBuilder sink, ValueRef<Object> value) {
            sink.append(value.name());
        }

        /** A value is judged as a read of its name is, since a write judges nothing. */
        @Override
        public void validate(ValueRef<Object> value) {
            read(value.name());
        }
    }
}
