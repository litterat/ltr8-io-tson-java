package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.http.HeldMediaTypes;
import io.ltr8.http.MediaType;
import io.ltr8.http.MediaTypeConstraintException.Constraint;
import io.ltr8.http.MediaTypeRefusal;
import io.ltr8.http.MediaTypeSyntaxException.Reason;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.base.diagnostics.MediaTypeDiagnostics;
import io.ltr8.tson.schema.net.MediaTypeType;
import io.ltr8.unicode.units.Quote;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Parses and validates against net.tn's {@code net.media_type_type} (net.tn's {@code media_type}): a media type and its
 * parameters, read to an {@link MediaType}, whose grammar and equality are {@code io.ltr8.http}'s. A token that is not
 * a media type is a parse failure; one outside a facet is a constraint violation, the value being a media type.
 *
 * <p>The text and the facets are judged by an {@link io.ltr8.http.MediaTypeParser} built once from
 * {@link #constraints()}. Its refusals are bound to it as a function that throws this vocabulary's own exceptions in
 * this class's words, quoting a facet's list as the schema wrote it, so a refused read builds one exception and not
 * the library's as well. Its value function is {@link HeldMediaTypes#COMMON}, so a common media type is read to the
 * instance held, which differs from the one built only in identity.
 *
 * <p>A {@code String} target receives the canonical text, so a list declared {@code List<String>} compares by
 * value.
 */
public final class MediaTypeParser implements AtomTypeParser<MediaType> {

    /** net.tn's annotation name -- {@code !media_type}. */
    public static final String TYPENAME = "media_type";

    /** {@code media_type => !net.media_type_type {}}. */
    public static final MediaTypeParser UNCONSTRAINED = new MediaTypeParser(MediaTypeType.UNCONSTRAINED);

    private final MediaTypeType constraints;
    private final io.ltr8.http.MediaTypeParser<MediaType> parser;

    /** @throws IllegalStateException if a list is empty or holds a name that is none, which coherence refuses */
    public MediaTypeParser(MediaTypeType constraints) {
        this.constraints = constraints;
        this.parser = parserOf(constraints);
    }

    public MediaTypeType constraints() {
        return constraints;
    }

    /**
     * {@code tson-schema} refuses an empty list and a name that is none first ({@code MediaTypeType}'s coherence), so
     * a refusal here is a bug.
     */
    private static io.ltr8.http.MediaTypeParser<MediaType> parserOf(MediaTypeType constraints) {
        try {
            io.ltr8.http.MediaTypeParser.Builder<MediaType> builder = MediaType.parser()
                    .allowParameters(constraints.allowParameters());
            constraints.types().ifPresent(builder::types);
            constraints.suffixes().ifPresent(builder::suffixes);
            return builder.reading(HeldMediaTypes.COMMON, new Refusal(constraints)).build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a media type facet reached a reader without its coherence check", e);
        }
    }

    @Override
    public MediaType read(String text) {
        return parser.parse(text);
    }

    /** The type and subtype are quoted in lowercase, as the value the library would have built holds them. */
    private record Refusal(MediaTypeType constraints) implements MediaTypeRefusal<MediaType> {

        @Override
        public MediaType syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw new AtomParseException(Quote.of(text, from, to) + " is not a media type: it "
                    + MediaTypeDiagnostics.detail(text, from, to, reason, index), "a media type");
        }

        /** The library's default maximum stands, no facet setting one: a text past it is refused, not judged. */
        @Override
        public MediaType length(CharSequence text, int from, int to, Constraint constraint, int bound) {
            throw LengthRefusal.of(TYPENAME, bound);
        }

        @Override
        public MediaType constraint(CharSequence text, int from, int to, Constraint constraint, int slash,
                int subtypeEnd) {
            String quoted = Quote.of(text, from, to);
            throw switch (constraint) {
                case MIN_LENGTH, MAX_LENGTH -> new IllegalStateException(constraint + " reached the media type's "
                        + "constraint refusal, which the library answers through length");
                case ALLOW_PARAMETERS -> new AtomValidationException(quoted + " carries parameters, and this type "
                        + "admits a media type without them (allow_parameters: false)",
                        "a media type without parameters");
                case TYPES -> {
                    List<String> types = constraints.types().orElseThrow();
                    yield new AtomValidationException(quoted + " has the type " + Quote.of(folded(text, from, slash))
                            + ", which is not one of " + types, "a media type of type " + String.join(", ", types));
                }
                case SUFFIXES -> {
                    List<String> suffixes = constraints.suffixes().orElseThrow();
                    yield new AtomValidationException(quoted + " has the subtype "
                            + Quote.of(folded(text, slash + 1, subtypeEnd)) + ", which is none of " + suffixes
                            + " and has none of them as its suffix",
                            "a media type with the suffix " + String.join(", ", suffixes));
                }
            };
        }

        private static String folded(CharSequence text, int from, int to) {
            return text.subSequence(from, to).toString().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public String write(MediaType value) {
        return value.toString();
    }

    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(MediaType.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof MediaTypeParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "MediaTypeParser[constraints=" + constraints + "]";
    }
}
