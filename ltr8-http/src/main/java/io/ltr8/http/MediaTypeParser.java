package io.ltr8.http;

import io.ltr8.http.MediaTypeConstraintException.Constraint;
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
 * <p>Text is any {@link CharSequence}, read as {@link MediaType} reads it: a {@code String} is not copied, and any
 * other sequence once. It must not change during a call, and nothing retains it after the call returns.
 */
public final class MediaTypeParser {

    /** The parser of every media type: no option set. */
    public static final MediaTypeParser ANY = MediaType.parser().build();

    private final boolean allowParameters;
    private final List<String> types;
    private final List<String> suffixes;
    private final List<String> foldedTypes;
    private final List<String> foldedSuffixes;

    private MediaTypeParser(Builder builder) {
        this.allowParameters = builder.allowParameters;
        this.types = builder.types;
        this.suffixes = builder.suffixes;
        this.foldedTypes = types.stream().map(name -> name.toLowerCase(Locale.ROOT)).toList();
        this.foldedSuffixes = suffixes.stream().map(name -> name.toLowerCase(Locale.ROOT)).toList();
    }

    /**
     * The media type {@code text} spells, if the options admit it.
     *
     * @throws MediaTypeSyntaxException if the text is not a media type
     * @throws MediaTypeConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public MediaType parse(CharSequence text) {
        MediaType value = MediaType.parse(text);
        Constraint broken = judge(value);
        if (broken != null) {
            throw new MediaTypeConstraintException(broken, value);
        }
        return value;
    }

    /** The media type {@code text} spells, or empty where it is not one or an option refuses it. */
    public Optional<MediaType> tryParse(CharSequence text) {
        return MediaType.tryParse(text).filter(value -> judge(value) == null);
    }

    /** Whether {@link #parse} would return a media type. */
    public boolean isValid(CharSequence text) {
        return MediaType.judge(Objects.requireNonNull(text, "text").toString()) instanceof MediaType value
                && judge(value) == null;
    }

    /** The first option {@code mediaType} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(MediaType mediaType) {
        return Optional.ofNullable(judge(Objects.requireNonNull(mediaType, "mediaType")));
    }

    public boolean allowParameters() {
        return allowParameters;
    }

    /** The top-level types admitted, as given; empty where every type is. */
    public List<String> types() {
        return types;
    }

    /** The structured syntax suffixes admitted, as given; empty where every subtype is. */
    public List<String> suffixes() {
        return suffixes;
    }

    private Constraint judge(MediaType value) {
        if (!allowParameters && !value.parameters().isEmpty()) {
            return Constraint.PARAMETERS;
        }
        if (!foldedTypes.isEmpty() && !foldedTypes.contains(value.type())) {
            return Constraint.TYPE;
        }
        if (foldedSuffixes.isEmpty()) {
            return null;
        }
        for (String suffix : foldedSuffixes) {
            if (hasSuffix(value.subtype(), suffix)) {
                return null;
            }
        }
        return Constraint.SUFFIX;
    }

    private static boolean hasSuffix(String subtype, String suffix) {
        int plus = subtype.length() - suffix.length() - 1;
        return subtype.equals(suffix) || plus >= 0 && subtype.charAt(plus) == '+' && subtype.endsWith(suffix);
    }

    /** The options of a {@link MediaTypeParser}, each at its default until given; one given twice is the second. */
    public static final class Builder {

        private boolean allowParameters = true;
        private List<String> types = List.of();
        private List<String> suffixes = List.of();

        Builder() {
        }

        /** Whether a media type may carry parameters; true, the default, admits them. */
        public Builder allowParameters(boolean allow) {
            allowParameters = allow;
            return this;
        }

        /**
         * The top-level types admitted, each an RFC 6838 {@code restricted-name}, compared without case; empty, the
         * default, admits every type.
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
         * {@code +}, compared without case; empty, the default, admits every subtype. A suffix admits a subtype that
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
         * @throws IllegalArgumentException naming the option, where {@code suffixes} holds a {@code +}, or
         *         {@code types} or {@code suffixes} a name that is not an RFC 6838 {@code restricted-name}
         */
        public MediaTypeParser build() {
            for (String type : types) {
                if (!MediaType.isRestrictedName(type)) {
                    throw new IllegalArgumentException("types holds '" + type + "', which is not an RFC 6838 name");
                }
            }
            for (String suffix : suffixes) {
                if (suffix.indexOf('+') >= 0) {
                    throw new IllegalArgumentException("suffixes holds '" + suffix + "', and a suffix is the text "
                            + "after a subtype's last '+'");
                }
                if (!MediaType.isRestrictedName(suffix)) {
                    throw new IllegalArgumentException("suffixes holds '" + suffix + "', which is not an RFC 6838 "
                            + "name");
                }
            }
            return new MediaTypeParser(this);
        }
    }
}
