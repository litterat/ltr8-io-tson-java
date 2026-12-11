package io.ltr8.internet;

import io.ltr8.internet.HostNameConstraintException.Constraint;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a host name and judges it against the options: from {@link HostName#parser()}. Immutable, and safe to share
 * between threads.
 *
 * <p>The caller decides what a parse builds: {@code parse(text, value, refusal)} takes the function that makes the
 * value from the name's range and kind and the one that answers a refusal, and {@code reader} binds the two once.
 * {@link #parse(CharSequence)} is that form with {@link HostName#value()} and {@link HostNameRefusal#throwing()}.
 * {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what the options
 * admit. A name the options refuse is never built.
 *
 * <p>Text is any {@link CharSequence}, read as {@link HostName} reads it, taken whole or as a range
 * {@code [from, to)}, or a range of octets in a {@code byte[]}, read as UTF-8. It must not change during a call, and
 * only a value built from it may hold it after the call returns.
 */
public final class HostNameParser {

    /** The parser of every host name: no option set. */
    public static final HostNameParser ANY = HostName.parser().build();

    private static final HostNameValue<Optional<HostName>> PRESENT = (text, from, to, idn) ->
            Optional.of(HostName.build(Octets.source(text), from, to, idn));
    private static final HostNameValue<Boolean> ADMITTED = (text, from, to, idn) -> Boolean.TRUE;

    private final boolean allowIdn;

    private HostNameParser(Builder builder) {
        this.allowIdn = builder.allowIdn;
    }

    /**
     * The host name {@code text} spells, if the options admit it.
     *
     * @throws HostSyntaxException if the text is not a host name
     * @throws HostNameConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public HostName parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The host name {@code text} spells over {@code [from, to)}, if the options admit it.
     *
     * @throws HostSyntaxException if the text is not a host name
     * @throws HostNameConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public HostName parse(CharSequence text, int from, int to) {
        return read(text, from, to, HostName.NEW, HostNameRefusal.throwing());
    }

    /** The host name {@code text} spells, or empty where it is not one or an option refuses it. */
    public Optional<HostName> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /** The host name {@code text} spells over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<HostName> tryParse(CharSequence text, int from, int to) {
        return read(text, from, to, PRESENT, Answer.empty());
    }

    /** Whether {@link #parse} would return a host name. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a host name. */
    public boolean isValid(CharSequence text, int from, int to) {
        return read(text, from, to, ADMITTED, Answer.REFUSED);
    }

    /**
     * What {@code value} makes of the host name {@code text} spells, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, and whatever either function returns or throws is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, HostNameValue<T> value, HostNameRefusal<T> refusal) {
        return parse(text, 0, AddressGrammar.length(text), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, HostNameValue, HostNameRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, HostNameValue<T> value, HostNameRefusal<T> refusal) {
        return read(text, from, to, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, HostNameValue, HostNameRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read in place as UTF-8. An index or a range a function is handed counts octets into
     * {@code text}, and the functions are handed the octets as a {@link CharSequence} whose every character is the
     * octet of its value. Octets that are not well-formed UTF-8 are each read as U+FFFD, which no host name holds.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, HostNameValue<T> value, HostNameRefusal<T> refusal) {
        return read(text, from, to, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * This parser with {@code value} and {@code refusal} bound to it, for a caller that reads many texts with the
     * same two functions.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> HostNameReader<T> reader(HostNameValue<T> value, HostNameRefusal<T> refusal) {
        return new HostNameReader<>(this, value, refusal);
    }

    /** The first option {@code name} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(HostName name) {
        return Optional.ofNullable(!allowIdn && Objects.requireNonNull(name, "name").isIdn() ? Constraint.ALLOW_IDN : null);
    }

    public boolean allowIdn() {
        return allowIdn;
    }

    /**
     * The read behind every form, of a {@link CharSequence} or a {@code byte[]}. {@code tryParse} and
     * {@code isValid} pass an {@link Answer}, which builds no refusal, so that they catch nothing; {@link HostName#NEW}
     * is built from the judgement without judging the text again.
     */
    @SuppressWarnings("unchecked")
    <T> T read(Object text, int from, int to, Object value, Object refusal) {
        Octets.checkRange(text, from, to);
        if (value == HostName.NEW) {
            int plain = HostName.plainLdh(text, from, to);
            if (plain != HostName.NOT_PLAIN) {
                return (T) HostName.plain(text, from, to, plain);
            }
        }
        long judged = HostName.judgeAny(text, from, to, null);
        if (judged >= 0) {
            return refusal instanceof Answer<?> answer ? (T) answer.answer() : ((HostRefusal<T>) refusal).syntax(
                    Octets.of(text), from, to, HostName.REASONS[HostName.reason(judged)], HostName.index(judged));
        }
        boolean idn = judged == HostName.IDN;
        if (idn && !allowIdn) {
            return refusal instanceof Answer<?> answer ? (T) answer.answer()
                    : ((HostNameRefusal<T>) refusal).constraint(Octets.of(text), from, to, Constraint.ALLOW_IDN);
        }
        return value == HostName.NEW ? (T) HostName.build(text, from, to, idn)
                : ((HostNameValue<T>) value).of(Octets.of(text), from, to, idn);
    }

    /** The options of a {@link HostNameParser}, each at its default until given; an option given twice is the second. */
    public static final class Builder {

        private boolean allowIdn = true;

        Builder() {
        }

        /**
         * Whether a name may hold an internationalized label, written as a U-label or an A-label alike; true, the
         * default, admits one.
         */
        public Builder allowIdn(boolean allow) {
            allowIdn = allow;
            return this;
        }

        /** The parser of these options, which no combination of makes incoherent. */
        public HostNameParser build() {
            return new HostNameParser(this);
        }
    }
}
