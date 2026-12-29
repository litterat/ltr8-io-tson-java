package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.unicode.units.Quote;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigInteger;
import java.util.List;

/**
 * The kernel's {@code meta.count_type} as the atom held in a definition's place: its natural type {@link Long}, read
 * by the family's own grammar, so a processor holding the kernel alone reads its facets with no arbitrary-precision
 * arithmetic. A count reads {@code long} and {@link BigInteger}, and {@code int}, {@code short} and {@code byte} only
 * where its {@code max} fits the class, so a class too narrow for the count's range is refused where it is bound and
 * never per value ([TSON-SCHEMA] §5.5). Every integral type is written, as its digits judged by nothing. A
 * {@code String} is the text as given, read and written alike once the natural read admits it.
 */
public final class CountTypeConstructor extends AtomTypeConstructor<CountType, CountTypeConstructor.CountAtom> {

    /** The digits of 2^63-1: a well-formed count with more is out of range without being summed. */
    private static final int MOST_DIGITS = 19;

    /**
     * Every class reads a {@code long} and writes every integral primitive; a class reads a narrower primitive only
     * where its range fits it. Each primitive is a handle, since a lambda would box it: a narrow read is the
     * {@code long} read narrowed, which the range makes exact.
     */
    private static final AtomMethods<CountAtom> METHODS;

    static {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        try {
            MethodHandle value = lookup.findVirtual(CountAtom.class, "value",
                    MethodType.methodType(long.class, CharSequence.class, int.class, int.class));
            MethodHandle readInt = narrowed(value, int.class);
            MethodHandle readShort = narrowed(value, short.class);
            AtomMethods<CountAtom> methods = AtomMethods.stated(CountAtom.class);
            for (Class<? extends CountAtom> type : List.of(LongCount.class, IntCount.class, ShortCount.class,
                    ByteCount.class)) {
                methods = methods.atom(type, Long.class).reads(type, value);
                for (Class<?> primitive : List.of(long.class, int.class, short.class, byte.class)) {
                    methods = methods.writes(type, appended(primitive));
                }
            }
            METHODS = methods.reads(IntCount.class, readInt)
                    .reads(ShortCount.class, readInt).reads(ShortCount.class, readShort)
                    .reads(ByteCount.class, readInt).reads(ByteCount.class, readShort)
                    .reads(ByteCount.class, narrowed(value, byte.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private CountTypeConstructor(AtomMethods<CountAtom> methods) {
        super(CountType.class, methods);
    }

    /** {@code (CountAtom,CharSequence,int,int)type}: the {@code long} read, narrowed. */
    private static MethodHandle narrowed(MethodHandle value, Class<?> type) {
        return MethodHandles.explicitCastArguments(value, value.type().changeReturnType(type));
    }

    /** {@code (CountAtom,StringBuilder,type)void}: the digits, judged by nothing. */
    private static MethodHandle appended(Class<?> type) throws ReflectiveOperationException {
        MethodHandle append = MethodHandles.publicLookup().findVirtual(StringBuilder.class, "append",
                MethodType.methodType(StringBuilder.class, type == long.class ? long.class : int.class));
        return MethodHandles.dropArguments(append.asType(MethodType.methodType(void.class, StringBuilder.class, type)),
                0, CountAtom.class);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<CountType, CountAtom> builder() {
        return builder(METHODS, CountTypeConstructor::new)
                .reads(BigInteger.class, (atom, text, begin, end) -> BigInteger.valueOf(atom.value(text, begin, end)))
                .writes(BigInteger.class, (atom, sink, value) -> sink.append(value))
                .reads(String.class, (atom, text, begin, end) -> {
                    atom.value(text, begin, end);
                    return text.subSequence(begin, end).toString();
                })
                .writes(String.class, (atom, sink, text) -> {
                    atom.value(text, 0, text.length());
                    sink.append(text);
                });
    }

    @Override
    public CountAtom construct(CountType definition) {
        long most = definition.max().orElse(Long.MAX_VALUE);
        if (most <= Byte.MAX_VALUE) {
            return new ByteCount(definition, methods());
        }
        if (most <= Short.MAX_VALUE) {
            return new ShortCount(definition, methods());
        }
        return most <= Integer.MAX_VALUE ? new IntCount(definition, methods()) : new LongCount(definition, methods());
    }

    /** {@code 0}, or a digit 1 to 9 followed by digits: one value has one spelling. */
    private static boolean wellFormed(CharSequence text, int begin, int end) {
        int length = end - begin;
        if (length == 0 || (text.charAt(begin) == '0' && length > 1)) {
            return false;
        }
        for (int i = begin; i < end; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** The value of at most {@link #MOST_DIGITS} well-formed digits, or -1 past 2^63-1. */
    private static long parse(CharSequence digits, int begin, int end) {
        long value = 0;
        for (int i = begin; i < end; i++) {
            int digit = digits.charAt(i) - '0';
            if (value > (Long.MAX_VALUE - digit) / 10) {
                return -1;
            }
            value = value * 10 + digit;
        }
        return value;
    }

    /**
     * A count's atom, of every range: its public reads and writes, and those registered for its constructor beside
     * them. Each class offers the narrow reads its range fits.
     */
    public abstract static sealed class CountAtom extends RuntimeAtom<CountType, Long>
            permits LongCount, IntCount, ShortCount, ByteCount {

        CountAtom(CountType definition, AtomMethods<?> methods) {
            super(definition, methods);
        }

        @Override
        public Long read(CharSequence text, int begin, int end) {
            return value(text, begin, end);
        }

        /**
         * The constraints tested with {@code isPresent} rather than {@code ifPresent}: a capturing lambda per facet per
         * value is an allocation on the read path of every count read.
         */
        private long value(CharSequence text, int begin, int end) {
            LengthRefusal.number(text, begin, end);
            if (!wellFormed(text, begin, end)) {
                throw new AtomParseException(Quote.of(text, begin, end) + " is not a count: a count is 0, or a digit "
                        + "1 to 9 followed by digits, with no sign, base prefix or separator",
                        "a count, 0 or a digit 1 to 9 then digits");
            }
            long value = end - begin > MOST_DIGITS ? -1 : parse(text, begin, end);
            if (value < 0) {
                throw new AtomValidationException(Quote.of(text, begin, end) + " is out of range for a count [0, "
                        + Long.MAX_VALUE + "]", ">= 0 and <= " + Long.MAX_VALUE);
            }
            CountType definition = definition();
            if (definition.min().isPresent() && value < definition.min().get()) {
                long m = definition.min().get();
                throw new AtomValidationException(Quote.of(text, begin, end) + " is less than the minimum " + m,
                        ">= " + m);
            }
            if (definition.max().isPresent() && value > definition.max().get()) {
                long m = definition.max().get();
                throw new AtomValidationException(Quote.of(text, begin, end) + " is greater than the maximum " + m,
                        "<= " + m);
            }
            return value;
        }

        @Override
        public void write(StringBuilder sink, Long value) {
            sink.append(value.longValue());
        }

        /** A value is judged as a read of its digits is, since a write judges nothing. */
        @Override
        public void validate(Long value) {
            read(value.toString());
        }

        @Override
        public AtomCarriage carriage() {
            return AtomCarriage.NUMBER;
        }
    }

    /** A count whose {@code max} is past an {@code int}'s. */
    public static final class LongCount extends CountAtom {

        private LongCount(CountType definition, AtomMethods<?> methods) {
            super(definition, methods);
        }
    }

    /** A count whose {@code max} fits an {@code int}. */
    public static final class IntCount extends CountAtom {

        private IntCount(CountType definition, AtomMethods<?> methods) {
            super(definition, methods);
        }
    }

    /** A count whose {@code max} fits a {@code short}. */
    public static final class ShortCount extends CountAtom {

        private ShortCount(CountType definition, AtomMethods<?> methods) {
            super(definition, methods);
        }
    }

    /** A count whose {@code max} fits a {@code byte}. */
    public static final class ByteCount extends CountAtom {

        private ByteCount(CountType definition, AtomMethods<?> methods) {
            super(definition, methods);
        }
    }
}
