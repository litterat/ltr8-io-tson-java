package io.ltr8.internet;

import io.ltr8.internet.UriTemplateConstraintException.Constraint;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a {@link UriTemplate} and judges it against the options: from {@link UriTemplate#parser()}. Immutable, and
 * safe to share between threads.
 *
 * <p>Every template is read by RFC 6570 §2's Level 4 grammar, as §2 recommends of a processor of any level, so that a
 * template above the level a caller expands is refused as that, by {@code maxLevel}, and not as text that is no
 * template. {@code tryParse}, {@code isValid} and {@link #violation} state what the options admit and catch nothing.
 *
 * <p>Text is any {@link CharSequence}, taken whole or as a range {@code [from, to)}, read by {@code charAt} within the
 * range and copied once, into the value. A template is parsed once and expanded many times, so no form takes octets
 * or the caller's functions.
 */
public final class UriTemplateParser {

    /** The parser of every template: no option set. */
    public static final UriTemplateParser ANY = UriTemplate.parser().build();

    private static final int PARSE = 0;
    private static final int TRY = 1;
    private static final int TEST = 2;

    private final int maxLevel;

    private UriTemplateParser(Builder builder) {
        this.maxLevel = builder.maxLevel;
    }

    /**
     * The template {@code text} holds, if the options admit it.
     *
     * @throws UriTemplateSyntaxException if the text is not a URI Template
     * @throws UriTemplateConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public UriTemplate parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The template {@code text} holds over {@code [from, to)}, if the options admit it.
     *
     * @throws UriTemplateSyntaxException if the text is not a URI Template
     * @throws UriTemplateConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public UriTemplate parse(CharSequence text, int from, int to) {
        return (UriTemplate) read(text, from, to, PARSE);
    }

    /** The template {@code text} holds, or empty where it is not one or an option refuses it. */
    public Optional<UriTemplate> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /** The template {@code text} holds over {@code [from, to)}, or empty where it is not one or is refused. */
    @SuppressWarnings("unchecked")
    public Optional<UriTemplate> tryParse(CharSequence text, int from, int to) {
        return (Optional<UriTemplate>) read(text, from, to, TRY);
    }

    /** Whether {@link #parse} would return a template; allocates nothing. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a template; allocates nothing. */
    public boolean isValid(CharSequence text, int from, int to) {
        return (Boolean) read(text, from, to, TEST);
    }

    /** The first option {@code template} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(UriTemplate template) {
        return Optional.ofNullable(Objects.requireNonNull(template, "template").level() > maxLevel
                ? Constraint.MAX_LEVEL : null);
    }

    /** The highest level admitted, 4 where the option is not set. */
    public int maxLevel() {
        return maxLevel;
    }

    private Object read(CharSequence text, int from, int to, int form) {
        Octets.checkRange(text, from, to);
        long scanned = UriTemplateGrammar.scan(text, from, to);
        if (scanned < 0) {
            if (form == PARSE) {
                throw new UriTemplateSyntaxException(UriTemplateGrammar.reason(scanned),
                        UriTemplateGrammar.index(scanned), text, from, to);
            }
            return form == TRY ? Optional.empty() : Boolean.FALSE;
        }
        if (scanned > maxLevel) {
            if (form == PARSE) {
                throw new UriTemplateConstraintException(Constraint.MAX_LEVEL, maxLevel,
                        UriTemplate.of(Octets.string(text, from, to), (int) scanned));
            }
            return form == TRY ? Optional.empty() : Boolean.FALSE;
        }
        if (form == TEST) {
            return Boolean.TRUE;
        }
        UriTemplate template = UriTemplate.of(Octets.string(text, from, to), (int) scanned);
        return form == TRY ? Optional.of(template) : template;
    }

    /** The options of a {@link UriTemplateParser}, each at its default until given; one given twice is the second. */
    public static final class Builder {

        private int maxLevel = 4;

        Builder() {
        }

        /** The highest of RFC 6570 §1.2's levels admitted, 1 to 4; 4, the default, admits every template. */
        public Builder maxLevel(int level) {
            maxLevel = level;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException where {@code maxLevel} is outside 1 to 4
         */
        public UriTemplateParser build() {
            if (maxLevel < 1 || maxLevel > 4) {
                throw new IllegalArgumentException("maxLevel " + maxLevel + " is outside 1-4, the levels RFC 6570 "
                        + "§1.2 defines");
            }
            return new UriTemplateParser(this);
        }
    }
}
