package io.ltr8.http;

import io.ltr8.http.MediaTypeConstraintException.Constraint;
import io.ltr8.http.MediaTypeSyntaxException.Reason;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a media type as {@link MediaType#parse} does and judges it against the options: from
 * {@link MediaType#parser()}. Immutable, and safe to share between threads.
 *
 * <p>A media type is judged in the order {@link Constraint} declares: it must have no parameters where
 * {@code allowParameters} is false; its type must be one of {@code types} where that list is not empty; and its
 * subtype must be, or end {@code +} and, one of {@code suffixes} where that list is not empty. A name is compared
 * without ASCII case, as RFC 6838 §4.2 compares one.
 *
 * <p>The caller decides what a parse builds: {@link #parse(CharSequence, MediaTypeValue, MediaTypeRefusal)} takes
 * the function that makes the value and the one that answers a refusal, and {@link #reader} binds the two once.
 * {@link #parse(CharSequence)} is that form with {@code MediaType::of} and {@link MediaTypeRefusal#throwing()}.
 * {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what the options
 * admit.
 *
 * <p>The text and the options are judged before anything is built, in place, so that a refusal builds nothing the
 * refusal function does not. Text is read by index, whole or as a range {@code [from, to)}. It must not change
 * during a call, and nothing retains it after the call returns.
 */
public final class MediaTypeParser {

    /** The parser of every media type: no option set. */
    public static final MediaTypeParser ANY = MediaType.parser().build();

    private static final MediaTypeValue<MediaType> NEW = MediaType::of;
    private static final MediaTypeValue<Optional<MediaType>> PRESENT = (text, from, to, slash, subtypeEnd) ->
            Optional.of(MediaType.of(text, from, to, slash, subtypeEnd));
    private static final MediaTypeRefusal<Optional<MediaType>> EMPTY = new Answer<>(Optional.empty());
    private static final MediaTypeValue<Boolean> ADMITTED = (text, from, to, slash, subtypeEnd) -> Boolean.TRUE;
    private static final MediaTypeRefusal<Boolean> REFUSED = new Answer<>(Boolean.FALSE);

    private final boolean allowParameters;
    private final List<String> types;
    private final List<String> suffixes;
    private final String[] foldedTypes;
    private final String[] foldedSuffixes;

    private MediaTypeParser(Builder builder) {
        this.allowParameters = builder.allowParameters;
        this.types = builder.types == null ? List.of() : builder.types;
        this.suffixes = builder.suffixes == null ? List.of() : builder.suffixes;
        this.foldedTypes = types.stream().map(name -> name.toLowerCase(Locale.ROOT)).toArray(String[]::new);
        this.foldedSuffixes = suffixes.stream().map(name -> name.toLowerCase(Locale.ROOT)).toArray(String[]::new);
    }

    /**
     * The media type {@code text} spells, if the options admit it.
     *
     * @throws MediaTypeSyntaxException if the text is not a media type
     * @throws MediaTypeConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public MediaType parse(CharSequence text) {
        return read(text, 0, Objects.requireNonNull(text, "text").length(), NEW, MediaTypeRefusal.throwing());
    }

    /**
     * What {@code value} makes of the media type {@code text} spells, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, so a refused media type is never made, and whatever either function
     * returns or throws is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, MediaTypeValue<T> value, MediaTypeRefusal<T> refusal) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length(), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, MediaTypeValue, MediaTypeRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, MediaTypeValue<T> value, MediaTypeRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /**
     * This parser with {@code value} and {@code refusal} bound to it, for a caller that reads many texts with the
     * same two functions.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> MediaTypeReader<T> reader(MediaTypeValue<T> value, MediaTypeRefusal<T> refusal) {
        return new MediaTypeReader<>(this, value, refusal);
    }

    /** The media type {@code text} spells, or empty where it is not one or an option refuses it. */
    public Optional<MediaType> tryParse(CharSequence text) {
        return read(text, 0, Objects.requireNonNull(text, "text").length(), PRESENT, EMPTY);
    }

    /** Whether {@link #parse(CharSequence)} would return a media type. */
    public boolean isValid(CharSequence text) {
        return read(text, 0, Objects.requireNonNull(text, "text").length(), ADMITTED, REFUSED);
    }

    /** The first option {@code mediaType} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(MediaType mediaType) {
        Objects.requireNonNull(mediaType, "mediaType");
        String type = mediaType.type();
        String subtype = mediaType.subtype();
        return Optional.ofNullable(judge(!mediaType.parameters().isEmpty(), type, 0, type.length(), subtype, 0,
                subtype.length()));
    }

    public boolean allowParameters() {
        return allowParameters;
    }

    /** The top-level types admitted, as given; empty where every type is, no parser holding an empty list. */
    public List<String> types() {
        return types;
    }

    /** The structured syntax suffixes admitted, as given; empty where every subtype is, as {@link #types()}. */
    public List<String> suffixes() {
        return suffixes;
    }

    /**
     * The one scanner and the one judgement behind every form. {@code tryParse} and {@code isValid} pass functions
     * of the library's own that build no refusal, so that they catch nothing.
     */
    <T> T read(CharSequence text, int from, int to, MediaTypeValue<T> value, MediaTypeRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int slash = MediaType.slash(text, from, to);
        if (slash == to) {
            return refusal.syntax(text, from, to, Reason.NO_SLASH, -1);
        }
        int subtypeEnd = MediaType.subtypeEnd(text, slash + 1, to);
        if (isStar(text, from, slash) || isStar(text, slash + 1, subtypeEnd)) {
            return refusal.syntax(text, from, to, Reason.MEDIA_RANGE, isStar(text, from, slash) ? from : slash + 1);
        }
        if (!MediaType.isNameLength(text, from, slash)) {
            return refusal.syntax(text, from, to, Reason.TYPE_LENGTH, from);
        }
        int refused = MediaType.nameCharacterRefused(text, from, slash);
        if (refused >= 0) {
            return refusal.syntax(text, from, to, Reason.TYPE_CHARACTER, refused);
        }
        if (!MediaType.isNameLength(text, slash + 1, subtypeEnd)) {
            return refusal.syntax(text, from, to, Reason.SUBTYPE_LENGTH, slash + 1);
        }
        refused = MediaType.nameCharacterRefused(text, slash + 1, subtypeEnd);
        if (refused >= 0) {
            return refusal.syntax(text, from, to, Reason.SUBTYPE_CHARACTER, refused);
        }
        T answer = MediaType.parameters(text, from, to, subtypeEnd, null, refusal);
        if (answer != MediaType.PASSED) {
            return answer;
        }
        Constraint broken = judge(!allowParameters && MediaType.hasParameters(text, subtypeEnd, to), text, from,
                slash, text, slash + 1, subtypeEnd);
        return broken == null ? value.of(text, from, to, slash, subtypeEnd)
                : refusal.constraint(text, from, to, broken, slash, subtypeEnd);
    }

    private static boolean isStar(CharSequence text, int from, int to) {
        return to - from == 1 && text.charAt(from) == '*';
    }

    /**
     * Judged on the components in place, so that a media type the options refuse is never built to be judged.
     * {@code parameters} is whether it has any, which need not be found where {@code allowParameters} is true.
     */
    private Constraint judge(boolean parameters, CharSequence type, int typeFrom, int typeTo, CharSequence subtype,
            int subtypeFrom, int subtypeTo) {
        if (!allowParameters && parameters) {
            return Constraint.ALLOW_PARAMETERS;
        }
        if (foldedTypes.length > 0 && !isOneOf(type, typeFrom, typeTo, foldedTypes)) {
            return Constraint.TYPES;
        }
        if (foldedSuffixes.length == 0) {
            return null;
        }
        for (String suffix : foldedSuffixes) {
            int plus = subtypeTo - suffix.length() - 1;
            if (isFolded(subtype, subtypeFrom, subtypeTo, suffix)
                    || plus >= subtypeFrom && subtype.charAt(plus) == '+'
                    && isFolded(subtype, plus + 1, subtypeTo, suffix)) {
                return null;
            }
        }
        return Constraint.SUFFIXES;
    }

    private static boolean isOneOf(CharSequence text, int from, int to, String[] folded) {
        for (String name : folded) {
            if (isFolded(text, from, to, name)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the name over {@code [from, to)}, which is ASCII, is {@code folded} without case. */
    static boolean isFolded(CharSequence text, int from, int to, String folded) {
        if (to - from != folded.length()) {
            return false;
        }
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if ((c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c) != folded.charAt(i - from)) {
                return false;
            }
        }
        return true;
    }

    /** The answer of {@code tryParse} and {@code isValid} to every refusal, a constant, so that none allocates. */
    private record Answer<T>(T answer) implements MediaTypeRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, Constraint constraint, int slash, int subtypeEnd) {
            return answer;
        }
    }

    /**
     * The options of a {@link MediaTypeParser}, each at its default until given; one given twice is the second. A
     * list is the set it holds, so an empty one admits no media type and is refused, where an unset one admits every
     * media type.
     */
    public static final class Builder {

        private boolean allowParameters = true;
        /** Each null where unset. */
        private List<String> types;
        private List<String> suffixes;

        Builder() {
        }

        /** Whether a media type may carry parameters; true, the default, admits them. */
        public Builder allowParameters(boolean allow) {
            allowParameters = allow;
            return this;
        }

        /**
         * The top-level types admitted, each an RFC 6838 {@code restricted-name}, compared without case; unset, every
         * type is.
         */
        public Builder types(Collection<String> types) {
            this.types = List.copyOf(types);
            return this;
        }

        /** The top-level types admitted, as {@link #types(Collection)} takes them. */
        public Builder types(String... types) {
            return types(Arrays.asList(types));
        }

        /**
         * The RFC 6839 structured syntax suffixes admitted, each an RFC 6838 {@code restricted-name} without a
         * {@code +}, compared without case; unset, every subtype is. A suffix admits a subtype that
         * ends {@code +} and the suffix, and the subtype that is the suffix itself: {@code json} admits
         * {@code application/ld+json} and {@code application/json}.
         */
        public Builder suffixes(Collection<String> suffixes) {
            this.suffixes = List.copyOf(suffixes);
            return this;
        }

        /** The suffixes admitted, as {@link #suffixes(Collection)} takes them. */
        public Builder suffixes(String... suffixes) {
            return suffixes(Arrays.asList(suffixes));
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the option, where {@code types} or {@code suffixes} is empty,
         *         {@code suffixes} holds a {@code +}, or {@code types} or {@code suffixes} a name that is not an RFC 6838
         *         {@code restricted-name}
         */
        public MediaTypeParser build() {
            refuseEmpty("types", types);
            refuseEmpty("suffixes", suffixes);
            for (String type : types == null ? List.<String>of() : types) {
                if (!MediaType.isRestrictedName(type)) {
                    throw new IllegalArgumentException("types holds " + Quoting.quote(type)
                            + ", which is not an RFC 6838 name");
                }
            }
            for (String suffix : suffixes == null ? List.<String>of() : suffixes) {
                if (suffix.indexOf('+') >= 0) {
                    throw new IllegalArgumentException("suffixes holds " + Quoting.quote(suffix) + ", and a suffix is the "
                            + "text after a subtype's last '+'");
                }
                if (!MediaType.isRestrictedName(suffix)) {
                    throw new IllegalArgumentException("suffixes holds " + Quoting.quote(suffix) + ", which is not an "
                            + "RFC 6838 name");
                }
            }
            return new MediaTypeParser(this);
        }

        private static void refuseEmpty(String option, List<String> names) {
            if (names != null && names.isEmpty()) {
                throw new IllegalArgumentException(option + " is empty, so the parser would admit nothing");
            }
        }
    }
}
