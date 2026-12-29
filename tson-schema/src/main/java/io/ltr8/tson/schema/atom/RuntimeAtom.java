package io.ltr8.tson.schema.atom;

import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.meta.Atom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigInteger;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One atom definition as a processor holds it: what reads and writes a value of it, the value space a value is
 * judged against apart from any text (membership, equality), and the facts its encodings ask.
 *
 * <p>Its natural read and write are its own {@link #read(CharSequence, int, int)} and {@link #write}; every other
 * read and write is its class's table in {@link AtomMethods}, a caller's registrations among them. All are bound to
 * it when it is built: a read of {@code V} a handle of type {@code (CharSequence,int,int)V} over a slice of a text, a
 * write one of type {@code (StringBuilder,V)void}. The binding rule is stated here, once, for every family: an
 * offered type exactly; else, for a reference type the natural type is assignable to, the natural read or write,
 * which is what a tree or an {@code Object} component asks for; else the one nearest offered type by lossless
 * widening (primitive widenings that lose nothing, then a boxing or an integral value's {@code BigInteger} or
 * {@code BigDecimal}, then reference widening, and on the write side unboxing last); else a refusal, which for an
 * integral class narrower than an integral natural class names the fixes ({@link AtomRangeException}). Reads and
 * writes alike bind only what is offered: a {@code String} is one more type a family offers or does not.
 *
 * @param <B> the constraint record it was constructed from
 * @param <T> the natural type: the object form a read with no target in mind produces
 */
public abstract class RuntimeAtom<B extends Atom, T> {

    /** {@code (RuntimeAtom,CharSequence,int,int)Object}: the natural read, dispatched to the family's. */
    private static final MethodHandle READ;

    /** {@code (RuntimeAtom,StringBuilder,Object)void}: the natural write, dispatched to the family's. */
    private static final MethodHandle WRITE;

    private static final Set<Class<?>> INTEGRAL = Set.of(Byte.class, Short.class, Integer.class, Long.class);

    static {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        try {
            READ = lookup.findVirtual(RuntimeAtom.class, "read",
                    MethodType.methodType(Object.class, CharSequence.class, int.class, int.class));
            WRITE = lookup.findVirtual(RuntimeAtom.class, "write",
                    MethodType.methodType(void.class, StringBuilder.class, Object.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final B definition;
    private final Class<T> naturalType;

    /** Each read, {@code (CharSequence,int,int)V}, bound to this atom: the natural one and the table's. */
    private final Map<Class<?>, MethodHandle> readers;

    /** Each write, {@code (StringBuilder,V)void}, bound to this atom: the natural one and the table's. */
    private final Map<Class<?>, MethodHandle> writers;

    /**
     * An atom whose natural read and write are its own methods, offering beside them its class's table among
     * {@code methods}, those registered for its type constructor included, bound to it.
     *
     * @throws IllegalArgumentException where {@code methods} hold none of its class
     */
    @SuppressWarnings({"this-escape", "unchecked"}) // the natural type is what this class's read returns, a T
    protected RuntimeAtom(B definition, AtomMethods<?> methods) {
        this.definition = Objects.requireNonNull(definition, "definition");
        // Only binding runs here: a handle bound to this atom is not called before its subclass is built.
        AtomMethods.Bound bound = methods.bind(this);
        this.naturalType = (Class<T>) bound.naturalType();
        Map<Class<?>, MethodHandle> reads = new LinkedHashMap<>();
        reads.put(naturalType, READ.bindTo(this).asType(MethodType.methodType(naturalType, CharSequence.class,
                int.class, int.class)));
        reads.putAll(bound.readers());
        Map<Class<?>, MethodHandle> writes = new LinkedHashMap<>();
        writes.put(naturalType, WRITE.bindTo(this).asType(MethodType.methodType(void.class, StringBuilder.class,
                naturalType)));
        writes.putAll(bound.writers());
        this.readers = Collections.unmodifiableMap(reads);
        this.writers = Collections.unmodifiableMap(writes);
    }

    public B definition() {
        return definition;
    }

    public Class<T> naturalType() {
        return naturalType;
    }

    /**
     * The host types read exactly, which an {@link AtomBindException} lists; a type they widen or box to, and a
     * supertype of the natural type, binds too.
     */
    public Set<Class<?>> readTypes() {
        return readers.keySet();
    }

    /**
     * The host types written exactly, which an {@link AtomBindException} lists; a type that widens to one, a box of a
     * primitive one, and a supertype of the natural type, binds too.
     */
    public Set<Class<?>> writeTypes() {
        return writers.keySet();
    }

    /**
     * The value the text from {@code begin} to {@code end} denotes, as its natural type: the natural read, judged
     * against the definition, reading nothing of the text outside the slice.
     *
     * @throws AtomTypeException where the slice is not a value of the definition
     */
    public abstract T read(CharSequence text, int begin, int end);

    /**
     * The value the whole of {@code text} denotes.
     *
     * @throws AtomTypeException where the text is not a value of the definition
     */
    public final T read(CharSequence text) {
        return read(text, 0, text.length());
    }

    /**
     * Appends {@code value}'s text to {@code sink}: the natural write.
     *
     * @throws AtomTypeException where the value is not one of the definition, leaving {@code sink} as it was
     * @throws WriteException where the value is one the form cannot spell
     */
    public abstract void write(StringBuilder sink, T value);

    /**
     * Refuses {@code value} unless it is a value of the definition: by default, by writing it where nothing keeps the
     * text, so a value is refused as a write of it would be.
     *
     * @throws AtomTypeException where it is not
     * @throws WriteException where it is one the form cannot spell
     */
    public void validate(T value) {
        write(new StringBuilder(), value);
    }

    /**
     * Whether {@code value} is a value of the definition: {@link #validate} as a predicate, false where it refuses the
     * value, by an {@link AtomTypeException} or a {@link WriteException}.
     *
     * @throws LimitExceededException where the value is past a limit of this processor, which judges no value
     */
    public boolean contains(T value) {
        try {
            validate(value);
            return true;
        } catch (AtomTypeException | WriteException refused) {
            return false;
        }
    }

    /**
     * What {@code value} compares as: a key whose {@code equals} and {@code hashCode} are the value space's equality
     * ([TSON-SCHEMA] §5.5), so two spellings of one value are one key. A value is judged as the atom's own, its
     * natural read of the text, whatever class a position binds; anything else is returned as it is.
     */
    public final Object identity(Object value) {
        return naturalType.isInstance(value) ? key(naturalType.cast(value)) : value;
    }

    /** {@link #identity} of a value of the natural type: by default the value, for a type whose {@code equals} it is. */
    protected Object key(T value) {
        return value;
    }

    /**
     * A read of a value's text, from {@code begin} to {@code end}, as {@code target}.
     *
     * @return a handle of type exactly {@code (CharSequence,int,int)target}, which throws the {@link AtomTypeException}
     *         a refused text is
     * @throws AtomBindException where no read reaches {@code target} without loss
     */
    public final MethodHandle bindReaderTo(Class<?> target) throws AtomBindException {
        MethodHandle exact = readers.get(Objects.requireNonNull(target, "target"));
        if (exact != null) {
            return exact;
        }
        MethodHandle natural = readers.get(naturalType);
        if (!target.isPrimitive() && target.isAssignableFrom(naturalType)) {
            return natural.asType(natural.type().changeReturnType(target));
        }
        try {
            return Widening.reader(readers, target);
        } catch (AtomBindException refused) {
            Class<?> wide = MethodType.methodType(target).wrap().returnType();
            if (INTEGRAL.contains(wide) && (INTEGRAL.contains(naturalType) || naturalType == BigInteger.class)) {
                throw new AtomRangeException(target, MethodType.methodType(naturalType).unwrap().returnType());
            }
            throw refused;
        }
    }

    /**
     * A write of {@code type} to a sink. Where {@code type} is a supertype of the natural type, the handle casts what it
     * is given to the natural type.
     *
     * @return a handle of type exactly {@code (StringBuilder,type)void}, which throws the {@link AtomTypeException} a
     *         refused value is
     * @throws AtomBindException where no write takes {@code type} without loss
     */
    public final MethodHandle bindWriterTo(Class<?> type) throws AtomBindException {
        MethodHandle exact = writers.get(Objects.requireNonNull(type, "type"));
        if (exact != null) {
            return exact;
        }
        if (!type.isPrimitive() && type.isAssignableFrom(naturalType)) {
            return writers.get(naturalType).asType(MethodType.methodType(void.class, StringBuilder.class, type));
        }
        return Widening.writer(writers, type);
    }

    /** How a value is carried, in every encoding, which decides its discrimination class: by default a string. */
    public AtomCarriage carriage() {
        return AtomCarriage.STRING;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "[" + definition + "]";
    }

}
