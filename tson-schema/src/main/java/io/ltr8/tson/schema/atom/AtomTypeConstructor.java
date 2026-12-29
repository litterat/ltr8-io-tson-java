package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * What a constraint record means: given one resolved definition of its class, the atom a linked schema holds in the
 * definition's place. A family's constructor is built by its {@link Builder}, which holds the reads and writes of
 * every atom it will construct, a caller's registrations among them, so {@link #construct} only configures one.
 *
 * @param <B> the constraint record
 * @param <A> the atom: what a registered read or write is handed
 */
public abstract class AtomTypeConstructor<B extends Atom, A extends RuntimeAtom<B, ?>> {

    private final Class<B> definitionClass;
    private final AtomMethods<A> methods;

    protected AtomTypeConstructor(Class<B> definitionClass, AtomMethods<A> methods) {
        this.definitionClass = Objects.requireNonNull(definitionClass, "definitionClass");
        this.methods = Objects.requireNonNull(methods, "methods");
    }

    /** The constraint record this constructs from, the key it is registered under. */
    public final Class<B> definitionClass() {
        return definitionClass;
    }

    /** The reads and writes every atom this constructs offers, for the atom's constructor. */
    protected final AtomMethods<A> methods() {
        return methods;
    }

    /**
     * The atom {@code definition} denotes.
     *
     * @throws IllegalStateException where {@code definition} is one its coherence check refuses
     */
    public abstract A construct(B definition);

    /**
     * A builder of a family's constructor, whose atoms' reads and writes are {@code own}, the family's statement of
     * them; {@code make} is the family's own constructor, given the atoms' finished reads and writes, and is called
     * once here, with the family's own, to learn the family's class.
     *
     * @throws IllegalArgumentException where {@code own} states no atom class, or one that does not read and write
     *         its natural type
     */
    protected static <B extends Atom, A extends RuntimeAtom<B, ?>> Builder<B, A> builder(AtomMethods<A> own,
            Function<? super AtomMethods<A>, ? extends AtomTypeConstructor<B, A>> make) {
        own.requireComplete();
        return new Builder<>(Objects.requireNonNull(make, "make").apply(own).getClass(), own, make);
    }

    /**
     * The host types a caller reads and writes through one type constructor besides those its atoms read and write
     * themselves; {@link #build()} gives the constructor, whose every atom offers them.
     *
     * <p>Each is a method handle: a read of {@code V} is of type {@code (A,CharSequence,int,int)V} and a write of type
     * {@code (A,StringBuilder,V)void}, where {@code V} may be primitive. An {@link AtomRead} or {@link AtomWrite} of a
     * reference type is made a handle when registered. Every refusal is made at the registration, and a family of
     * several atom classes refuses what any one of them refuses: a handle of another shape or over another atom
     * class; a primitive type by an {@code AtomRead} or {@code AtomWrite}, which would answer it boxed; a type read or
     * written already in its direction, by the atom's own read or write, its family's table or a registration; and a
     * supertype of the natural type, which would capture the read and write a tree or an {@code Object} component
     * asks for.
     *
     * @param <B> the constraint record
     * @param <A> the atom
     */
    public static final class Builder<B extends Atom, A extends RuntimeAtom<B, ?>> {

        private static final MethodHandle ATOM_READ;
        private static final MethodHandle ATOM_WRITE;

        static {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            try {
                ATOM_READ = lookup.findVirtual(AtomRead.class, "read",
                        MethodType.methodType(Object.class, Object.class, CharSequence.class, int.class, int.class));
                ATOM_WRITE = lookup.findVirtual(AtomWrite.class, "write",
                        MethodType.methodType(void.class, Object.class, StringBuilder.class, Object.class));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private final Class<?> family;
        private final Function<? super AtomMethods<A>, ? extends AtomTypeConstructor<B, A>> make;
        private final Set<Class<?>> registeredReads = new HashSet<>();
        private final Set<Class<?>> registeredWrites = new HashSet<>();
        private AtomMethods<A> methods;

        private Builder(Class<?> family, AtomMethods<A> methods,
                Function<? super AtomMethods<A>, ? extends AtomTypeConstructor<B, A>> make) {
            this.family = family;
            this.methods = methods;
            this.make = make;
        }

        /**
         * {@code type} read by {@code read} as well.
         *
         * @throws IllegalArgumentException where {@code type} is primitive, read already, or a supertype of the
         *         natural type
         */
        public <V> Builder<B, A> reads(Class<V> type, AtomRead<? super A, ? extends V> read) {
            boxed(type, "AtomRead", readShape(type));
            return reads(ATOM_READ.bindTo(Objects.requireNonNull(read, "read")).asType(readShape(type)));
        }

        /**
         * {@code type} written by {@code write} as well.
         *
         * @throws IllegalArgumentException where {@code type} is primitive, written already, or a supertype of the
         *         natural type
         */
        public <V> Builder<B, A> writes(Class<V> type, AtomWrite<? super A, ? super V> write) {
            boxed(type, "AtomWrite", writeShape(type));
            return writes(ATOM_WRITE.bindTo(Objects.requireNonNull(write, "write")).asType(writeShape(type)));
        }

        /**
         * {@code read}, of type {@code (A,CharSequence,int,int)V}, as the read of {@code V}.
         *
         * @throws IllegalArgumentException where {@code read} is of another shape, or {@code V} is read already or a
         *         supertype of the natural type
         */
        public Builder<B, A> reads(MethodHandle read) {
            Class<?> type = read.type().returnType();
            if (type == void.class || !read.type().equals(readShape(type))) {
                throw new IllegalArgumentException("A read through " + atomName() + " is a handle of type ("
                        + atomName() + ",CharSequence,int,int)V, for the type V it reads; " + read.type() + " is not");
            }
            refused(type, registeredReads, "read");
            methods = methods.withReader(read);
            registeredReads.add(type);
            return this;
        }

        /**
         * {@code write}, of type {@code (A,StringBuilder,V)void}, as the write of {@code V}.
         *
         * @throws IllegalArgumentException where {@code write} is of another shape, or {@code V} is written already
         *         or a supertype of the natural type
         */
        public Builder<B, A> writes(MethodHandle write) {
            MethodType given = write.type();
            Class<?> type = given.parameterCount() == 3 ? given.parameterType(2) : void.class;
            if (type == void.class || !given.equals(writeShape(type))) {
                throw new IllegalArgumentException("A write through " + atomName() + " is a handle of type ("
                        + atomName() + ",StringBuilder,V)void, for the type V it writes; " + given + " is not");
            }
            refused(type, registeredWrites, "written");
            methods = methods.withWriter(write);
            registeredWrites.add(type);
            return this;
        }

        /**
         * The constructor, its atoms offering what is registered here so far; a later registration reaches only a
         * later {@code build()}.
         */
        public AtomTypeConstructor<B, A> build() {
            return make.apply(methods);
        }

        Class<?> family() {
            return family;
        }

        private String atomName() {
            return methods.atomClass().getSimpleName();
        }

        private MethodType readShape(Class<?> type) {
            return MethodType.methodType(type, methods.atomClass(), CharSequence.class, int.class, int.class);
        }

        private MethodType writeShape(Class<?> type) {
            return MethodType.methodType(void.class, methods.atomClass(), StringBuilder.class, type);
        }

        private static void boxed(Class<?> type, String form, MethodType wanted) {
            if (Objects.requireNonNull(type, "type").isPrimitive()) {
                throw new IllegalArgumentException(type + " is a primitive type, which an " + form
                        + " would box: offer a handle of type " + wanted + " instead");
            }
        }

        private static void refused(Class<?> type, Set<Class<?>> registered, String verb) {
            if (registered.contains(type)) {
                throw new IllegalArgumentException(type.getTypeName() + " is " + verb + " already");
            }
        }
    }
}
