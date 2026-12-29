package io.ltr8.tson.numeric;

import io.ltr8.number.IntegerFormat;
import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberLimitException.Limit;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.numeric.schema.IntegerSize;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * numeric.tn's {@code integer_type} as the atom held in a definition's place, one atom class per natural type: the
 * narrowest of {@code Byte}, {@code Short}, {@code Integer} and {@code Long} whose range holds every value the type
 * admits, and {@link BigInteger} where no {@code long} range does. An atom reads and writes that box's primitive, so a
 * wider target is reached by widening and a narrower one is refused: {@code uint64} is a {@code BigInteger}, and
 * {@code uint64 ^ { max: 1000 }} a {@code Short}. Every atom reads and writes its text as a {@code String} too.
 *
 * <p>A width is the format's size; one wider than a size may be ({@link #SIZED_BITS}) is judged beside the format
 * by bit length, and {@code members}, which has no option, beside it on the value. Both are judged in the atom's own
 * reads and writes, which {@link IntegerAtom#format()} bypasses.
 */
public final class IntegerTypeConstructor
        extends AtomTypeConstructor<IntegerType, IntegerTypeConstructor.IntegerAtom<?>> {

    /** The widest size a format takes, whose range's ends have no more than a bound's 1,024 digits. */
    private static final BigInteger SIZED_BITS = BigInteger.valueOf(3_401);

    /** The widest width a refusal spells digit by digit: 256 bits is 78 digits. */
    private static final int SPELLED_BITS = 256;

    private static final IntegerSize INT8 = new IntegerSize(Byte.SIZE, true);
    private static final IntegerSize INT16 = new IntegerSize(Short.SIZE, true);
    private static final IntegerSize INT32 = new IntegerSize(Integer.SIZE, true);
    private static final IntegerSize INT64 = new IntegerSize(Long.SIZE, true);

    @SuppressWarnings("unchecked") // the class of every IntegerAtom, whatever its natural type
    private static final Class<IntegerAtom<?>> ATOM = (Class<IntegerAtom<?>>) (Class<?>) IntegerAtom.class;

    /**
     * Each width's primitive, a handle since a lambda would box it: the family's own read and write, not the
     * format's, since the facets beside the format judge every one.
     */
    private static final AtomMethods<IntegerAtom<?>> METHODS = AtomMethods.stated(ATOM)
            .atom(Int8Atom.class, Byte.class)
            .reads(Int8Atom.class, ownRead("readByte", Int8Atom.class, byte.class))
            .writes(Int8Atom.class, ownWrite(Int8Atom.class, byte.class))
            .atom(Int16Atom.class, Short.class)
            .reads(Int16Atom.class, ownRead("readShort", Int16Atom.class, short.class))
            .writes(Int16Atom.class, ownWrite(Int16Atom.class, short.class))
            .atom(Int32Atom.class, Integer.class)
            .reads(Int32Atom.class, ownRead("readInt", Int32Atom.class, int.class))
            .writes(Int32Atom.class, ownWrite(Int32Atom.class, int.class))
            .atom(Int64Atom.class, Long.class)
            .reads(Int64Atom.class, ownRead("readLong", Int64Atom.class, long.class))
            .writes(Int64Atom.class, ownWrite(Int64Atom.class, long.class))
            .atom(BigAtom.class, BigInteger.class);

    private IntegerTypeConstructor(AtomMethods<IntegerAtom<?>> methods) {
        super(IntegerType.class, methods);
    }

    public static Builder<IntegerType, IntegerAtom<?>> builder() {
        return builder(METHODS, IntegerTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.writeString(sink, text));
    }

    private static MethodHandle ownRead(String name, Class<?> atom, Class<?> value) {
        try {
            return MethodHandles.lookup().findStatic(IntegerTypeConstructor.class, name,
                    MethodType.methodType(value, atom, CharSequence.class, int.class, int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** One write serves every width: each primitive widens to the {@code long} its atom writes. */
    private static MethodHandle ownWrite(Class<?> atom, Class<?> value) {
        try {
            return MethodHandles.lookup().findVirtual(IntegerAtom.class, "writeLong",
                    MethodType.methodType(void.class, StringBuilder.class, long.class))
                    .asType(MethodType.methodType(void.class, atom, StringBuilder.class, value));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static byte readByte(Int8Atom atom, CharSequence text, int begin, int end) {
        return (byte) atom.judged(atom.format().readByte(text, begin, end), text, begin, end);
    }

    private static short readShort(Int16Atom atom, CharSequence text, int begin, int end) {
        return (short) atom.judged(atom.format().readShort(text, begin, end), text, begin, end);
    }

    private static int readInt(Int32Atom atom, CharSequence text, int begin, int end) {
        return (int) atom.judged(atom.format().readInt(text, begin, end), text, begin, end);
    }

    private static long readLong(Int64Atom atom, CharSequence text, int begin, int end) {
        return atom.judged(atom.format().readLong(text, begin, end), text, begin, end);
    }

    /** @throws IllegalStateException if the facets admit no value, which coherence refuses */
    @Override
    public IntegerAtom<?> construct(IntegerType definition) {
        IntegerSize size = definition.size().orElse(null);
        boolean sized = size != null && size.bits().compareTo(SIZED_BITS) <= 0;
        IntegerFormat format = format(definition, sized ? size : null);
        List<BigInteger> members = definition.members().orElse(null);
        IntegerSize wide = size != null && !sized ? size : null;
        Beside beside = wide == null && members == null ? null : new Beside(wide, members);
        BigInteger[] range = range(definition);
        if (range[0] == null || range[1] == null || !holds(Long.MIN_VALUE, Long.MAX_VALUE, range)) {
            return new BigAtom(definition, format, beside, methods());
        }
        if (holds(Byte.MIN_VALUE, Byte.MAX_VALUE, range)) {
            return new Int8Atom(definition, format, beside, methods());
        }
        if (holds(Short.MIN_VALUE, Short.MAX_VALUE, range)) {
            return new Int16Atom(definition, format, beside, methods());
        }
        return holds(Integer.MIN_VALUE, Integer.MAX_VALUE, range)
                ? new Int32Atom(definition, format, beside, methods())
                : new Int64Atom(definition, format, beside, methods());
    }

    /**
     * The least and greatest value the type admits, each null where it is past a {@code long}'s reach on that side:
     * the width's, narrowed by the bounds, an exclusive one the next integer inside, and by the least and greatest
     * member. {@code multiple_of} narrows nothing, and a width past 64 bits only bounds an unsigned one below.
     */
    private static BigInteger[] range(IntegerType definition) {
        IntegerSize size = definition.size().orElse(null);
        BigInteger least = size == null ? null : size.within(INT64) ? floor(size) : size.signed() ? null
                : BigInteger.ZERO;
        BigInteger greatest = size != null && size.within(INT64) ? ceiling(size) : null;
        least = tighter(least, definition.min().orElse(null), 1);
        least = tighter(least, definition.exclusiveMin().map(BigInteger.ONE::add).orElse(null), 1);
        greatest = tighter(greatest, definition.max().orElse(null), -1);
        greatest = tighter(greatest, definition.exclusiveMax().map(b -> b.subtract(BigInteger.ONE)).orElse(null), -1);
        List<BigInteger> members = definition.members().orElse(List.of());
        if (!members.isEmpty()) {
            least = tighter(least, members.stream().min(BigInteger::compareTo).orElseThrow(), 1);
            greatest = tighter(greatest, members.stream().max(BigInteger::compareTo).orElseThrow(), -1);
        }
        return new BigInteger[] {least, greatest};
    }

    /**
     * Every width's values are one value space ([TSON-SCHEMA] §5.5): {@code 1} read by {@code int8} and by {@code
     * integer} is one integer, though the two widths hold it in two classes, so it compares as one wherever it was read.
     */
    static Object identity(Number value) {
        if (value instanceof BigInteger big) {
            return big.bitLength() < Long.SIZE ? (Object) big.longValue() : big;
        }
        return value.longValue();
    }

    private static boolean holds(long least, long greatest, BigInteger[] range) {
        return range[0].compareTo(BigInteger.valueOf(least)) >= 0 && range[1].compareTo(BigInteger.valueOf(greatest)) <= 0;
    }

    /**
     * The format of the facets, {@code sized} its size where the format can hold it. A bound the size makes redundant
     * is no option of the format, which refuses one outside the size, so a value past the size and the bound is
     * refused as the size, as numeric.tn's width.
     */
    private static IntegerFormat format(IntegerType definition, IntegerSize sized) {
        Refusal refusal = new Refusal(definition);
        IntegerFormat.Builder builder = IntegerFormat.builder().allowPlusSign(true).allowSeparators(true)
                .allowRadixPrefixes(true).maxLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)
                .readRefusal(refusal).writeRefusal(refusal);
        if (sized != null) {
            builder.size(new io.ltr8.number.IntegerSize(sized.bits().longValueExact(), sized.signed()));
        }
        definition.min().filter(min -> sized == null || min.compareTo(floor(sized)) > 0).ifPresent(builder::min);
        definition.max().filter(max -> sized == null || max.compareTo(ceiling(sized)) < 0).ifPresent(builder::max);
        definition.exclusiveMin().filter(bound -> sized == null || sized.admits(bound)).ifPresent(builder::exclusiveMin);
        definition.exclusiveMax().filter(bound -> sized == null || sized.admits(bound)).ifPresent(builder::exclusiveMax);
        definition.multipleOf().ifPresent(builder::multipleOf);
        try {
            return builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("an integer's facets reached a reader without their coherence check", e);
        }
    }

    /**
     * An integer's atom, of every width: the format, the facets judged beside it, and the reads and writes every width
     * shares. A registered read or write is handed one of these.
     *
     * @param <T> the natural type
     */
    public abstract static sealed class IntegerAtom<T> extends RuntimeAtom<IntegerType, T>
            permits Int8Atom, Int16Atom, Int32Atom, Int64Atom, BigAtom {

        private final IntegerFormat format;
        /** Null where the format judges every facet. */
        private final Beside beside;

        IntegerAtom(IntegerType definition, IntegerFormat format, Beside beside, AtomMethods<?> methods) {
            this.format = format;
            this.beside = beside;
            super(definition, methods);
        }

        /**
         * The format, its refusals installed. It judges every facet but {@code members} and a width too wide to be a
         * bound, which only this atom's own reads and writes judge: {@link #readBigInteger(CharSequence, int, int)}
         * and {@link #validateBigInteger(BigInteger)} are those a registered read or write can call instead.
         */
        public IntegerFormat format() {
            return format;
        }

        @Override
        protected final Object key(T value) {
            return IntegerTypeConstructor.identity((Number) value);
        }

        private String readString(CharSequence text, int begin, int end) {
            if (beside == null) {
                return format.readString(text, begin, end);
            }
            readBigInteger(text, begin, end);
            return text.subSequence(begin, end).toString();
        }

        /** A facet beside the format needs the text's value, which the read gives and refuses in the write's words. */
        private void writeString(StringBuilder sink, String text) {
            if (beside == null) {
                format.write(sink, text);
                return;
            }
            readBigInteger(text, 0, text.length());
            sink.append(text);
        }

        /** The value {@code [begin, end)} of {@code text} denotes, judged by every facet, for a registered read. */
        public BigInteger readBigInteger(CharSequence text, int begin, int end) {
            BigInteger value = format.readBigInteger(text, begin, end);
            if (beside != null && !beside.admits(value)) {
                throw beside.refused(Quote.of(text, begin, end), value);
            }
            return value;
        }

        /** Refuses {@code value} as a write of it would, by every facet, for a registered write. */
        public void validateBigInteger(BigInteger value) {
            format.write(new StringBuilder(), value);
            if (beside != null && !beside.admits(value)) {
                throw beside.refused(Quote.of(value.toString()), value);
            }
        }

        final long judged(long value, CharSequence text, int begin, int end) {
            if (beside != null && !beside.admits(value)) {
                throw beside.refused(Quote.of(text, begin, end), BigInteger.valueOf(value));
            }
            return value;
        }

        /** A value refused beside the format is judged by the format first, so the refusal is the one a read gives. */
        final void writeLong(StringBuilder sink, long value) {
            if (beside != null && !beside.admits(value)) {
                validateLong(value);
            }
            format.write(sink, value);
        }

        /** The write's refusal words the verdict, so a value is refused as a write of it would be. */
        final void validateLong(long value) {
            format.write(new StringBuilder(), value);
            if (beside != null && !beside.admits(value)) {
                throw beside.refused(Quote.of(Long.toString(value)), BigInteger.valueOf(value));
            }
        }

        final boolean admits(BigInteger value) {
            return beside == null || beside.admits(value);
        }

        @Override
        public AtomCarriage carriage() {
            return AtomCarriage.NUMBER;
        }
    }

    public static final class Int8Atom extends IntegerAtom<Byte> {

        private Int8Atom(IntegerType definition, IntegerFormat format, Beside beside, AtomMethods<?> methods) {
            super(definition, format, beside, methods);
        }

        @Override
        public Byte read(CharSequence text, int begin, int end) {
            return readByte(this, text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Byte value) {
            writeLong(sink, value);
        }

        @Override
        public void validate(Byte value) {
            validateLong(value);
        }
    }

    public static final class Int16Atom extends IntegerAtom<Short> {

        private Int16Atom(IntegerType definition, IntegerFormat format, Beside beside, AtomMethods<?> methods) {
            super(definition, format, beside, methods);
        }

        @Override
        public Short read(CharSequence text, int begin, int end) {
            return readShort(this, text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Short value) {
            writeLong(sink, value);
        }

        @Override
        public void validate(Short value) {
            validateLong(value);
        }
    }

    public static final class Int32Atom extends IntegerAtom<Integer> {

        private Int32Atom(IntegerType definition, IntegerFormat format, Beside beside, AtomMethods<?> methods) {
            super(definition, format, beside, methods);
        }

        @Override
        public Integer read(CharSequence text, int begin, int end) {
            return readInt(this, text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Integer value) {
            writeLong(sink, value);
        }

        @Override
        public void validate(Integer value) {
            validateLong(value);
        }
    }

    public static final class Int64Atom extends IntegerAtom<Long> {

        private Int64Atom(IntegerType definition, IntegerFormat format, Beside beside, AtomMethods<?> methods) {
            super(definition, format, beside, methods);
        }

        @Override
        public Long read(CharSequence text, int begin, int end) {
            return readLong(this, text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Long value) {
            writeLong(sink, value);
        }

        @Override
        public void validate(Long value) {
            validateLong(value);
        }
    }

    public static final class BigAtom extends IntegerAtom<BigInteger> {

        private BigAtom(IntegerType definition, IntegerFormat format, Beside beside, AtomMethods<?> methods) {
            super(definition, format, beside, methods);
        }

        @Override
        public BigInteger read(CharSequence text, int begin, int end) {
            return readBigInteger(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, BigInteger value) {
            if (!admits(value)) {
                validate(value);
            }
            format().write(sink, value);
        }

        @Override
        public void validate(BigInteger value) {
            validateBigInteger(value);
        }
    }

    /**
     * A width too wide to fold, judged by bit length, and the members, compared on the value: [TSON-DATA] §4.3's
     * identity for this family, so {@code 0x50} and {@code 80} are one member. A {@code long} is looked up among the
     * members a {@code long} holds, which allocates nothing.
     */
    static final class Beside {

        private final IntegerSize wide;
        private final List<BigInteger> members;
        private final Set<BigInteger> memberSet;
        private final long[] longMembers;

        Beside(IntegerSize wide, List<BigInteger> members) {
            this.wide = wide;
            this.members = members;
            this.memberSet = members == null ? null : Set.copyOf(members);
            this.longMembers = members == null ? null : members.stream().filter(m -> m.bitLength() < Long.SIZE)
                    .mapToLong(BigInteger::longValue).sorted().toArray();
        }

        boolean admits(long value) {
            // Past 64 bits, a wide width admits every long of its sign.
            if (wide != null && !wide.signed() && value < 0) {
                return false;
            }
            return longMembers == null || Arrays.binarySearch(longMembers, value) >= 0;
        }

        boolean admits(BigInteger value) {
            return (wide == null || wide.admits(value)) && (memberSet == null || memberSet.contains(value));
        }

        AtomValidationException refused(String quoted, BigInteger value) {
            if (wide != null && !wide.admits(value)) {
                return width(quoted, wide);
            }
            return new AtomValidationException(quoted + " is not a member of this type -- expected one of " + members,
                    "one of (" + members.stream().map(BigInteger::toString).collect(Collectors.joining(", ")) + ")");
        }
    }

    private static AtomValidationException width(String quoted, IntegerSize size) {
        String[] range = range(size);
        return new AtomValidationException(quoted + " is out of range for a " + size.describe() + " integer ["
                + range[0] + ", " + range[1] + "]", ">= " + range[0] + " and <= " + range[1]);
    }

    private static BigInteger floor(IntegerSize size) {
        int bits = size.bits().intValueExact();
        return size.signed() ? BigInteger.ONE.shiftLeft(bits - 1).negate() : BigInteger.ZERO;
    }

    private static BigInteger ceiling(IntegerSize size) {
        int bits = size.bits().intValueExact();
        return BigInteger.ONE.shiftLeft(size.signed() ? bits - 1 : bits).subtract(BigInteger.ONE);
    }

    /** The tighter of two bounds. */
    private static BigInteger tighter(BigInteger held, BigInteger given, int sign) {
        return given == null ? held : held == null || given.compareTo(held) * sign > 0 ? given : held;
    }

    /** A width's ends as a refusal states them, a wide one by its power of two, so no refusal costs past its message. */
    private static String[] range(IntegerSize size) {
        BigInteger bits = size.bits();
        if (bits.compareTo(BigInteger.valueOf(SPELLED_BITS)) <= 0) {
            return new String[] {floor(size).toString(), ceiling(size).toString()};
        }
        return size.signed()
                ? new String[] {"-2^" + bits.subtract(BigInteger.ONE), "2^" + bits.subtract(BigInteger.ONE) + " - 1"}
                : new String[] {"0", "2^" + bits + " - 1"};
    }

    /**
     * The format's refusals as this family's diagnostics; a refused value write is worded as a read of the text the
     * write makes.
     */
    private static final class Refusal implements IntegerFormat.ReadRefusal, IntegerFormat.WriteRefusal {

        private final IntegerType definition;

        Refusal(IntegerType definition) {
            this.definition = definition;
        }

        @Override
        public RuntimeException syntax(CharSequence text, int begin, int end, IntegerFormat format, Reason reason,
                int index) {
            return syntax(Quote.of(text, begin, end));
        }

        @Override
        public RuntimeException length(CharSequence text, int begin, int end, IntegerFormat format,
                Constraint constraint, long count, long bound) {
            return NumberRefusals.length("an integer", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, int begin, int end, IntegerFormat format,
                Constraint constraint, BigInteger bound) {
            return refused(Quote.of(text, begin, end), constraint, bound);
        }

        /**
         * A value past the range of the primitive read, which holds the type's range but not always the format's
         * bounds: an exclusive bound or {@code members} narrows the range and not the format's {@code min} and
         * {@code max}. So the format's own read words the refusal, and a value it admits is no member.
         */
        @Override
        public RuntimeException limit(CharSequence text, int begin, int end, IntegerFormat format, Limit limit,
                long bound, int index) {
            if (limit != Limit.RANGE) {
                return new IllegalStateException("an integer read refused past " + limit + ", a limit of another read");
            }
            BigInteger value = format.readBigInteger(text, begin, end);
            if (definition.members().isEmpty()) {
                return new IllegalStateException("an integer's range admits " + value + ", past its atom's read");
            }
            IntegerSize wide = definition.size().filter(s -> s.bits().compareTo(SIZED_BITS) > 0).orElse(null);
            return new Beside(wide, definition.members().get()).refused(Quote.of(text, begin, end), value);
        }

        @Override
        public RuntimeException syntax(CharSequence text, IntegerFormat format, Reason reason, int index) {
            return syntax(Quote.of(text));
        }

        @Override
        public RuntimeException length(IntegerFormat format, Constraint constraint, long count, long bound) {
            return NumberRefusals.length("an integer", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, IntegerFormat format, Constraint constraint,
                BigInteger bound) {
            return refused(Quote.of(text), constraint, bound);
        }

        private static AtomParseException syntax(String quoted) {
            return new AtomParseException(quoted + " is not a valid integer -- only integer and based-integer forms "
                    + "are accepted (§5.6)", "an integer or based-integer form");
        }

        private RuntimeException refused(String subject, Constraint constraint, BigInteger bound) {
            return NumberRefusals.bound(subject, constraint, bound);
        }

        @Override
        public RuntimeException size(CharSequence text, int begin, int end, IntegerFormat format,
                io.ltr8.number.IntegerSize size) {
            return outside(Quote.of(text, begin, end), text.charAt(begin) == '-', format);
        }

        @Override
        public RuntimeException size(CharSequence text, IntegerFormat format, io.ltr8.number.IntegerSize size) {
            return outside(Quote.of(text), text.charAt(0) == '-', format);
        }

        /**
         * A value past the width on one side, and so past a {@code min} or {@code max} on that side, which is inside
         * the width: the tighter of the two, and the one refused, as the bounds of a value past both name the tighter.
         */
        private RuntimeException outside(String quoted, boolean below, IntegerFormat format) {
            BigInteger bound = (below ? format.min() : format.max()).orElse(null);
            return bound != null ? NumberRefusals.bound(quoted, below ? Constraint.MIN : Constraint.MAX, bound)
                    : width(quoted, definition.size().orElseThrow());
        }
    }
}
