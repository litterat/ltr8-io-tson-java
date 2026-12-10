package io.ltr8.tson.atom.parser;

import io.ltr8.http.MediaType;
import io.ltr8.http.MediaTypeConstraintException;
import io.ltr8.http.MediaTypeSyntaxException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.schema.net.MediaTypeType;

import java.util.List;
import java.util.Optional;

/**
 * Parses and validates against net.tn's {@code net.media_type_type} (net.tn's {@code media_type}): a media type and its
 * parameters, read to an {@link MediaType}, whose grammar and equality are {@code io.ltr8.http}'s. A token that is not
 * a media type is a parse failure; one outside a facet is a constraint violation, the value being a media type.
 *
 * <p>The text and the facets are judged by an {@link io.ltr8.http.MediaTypeParser} built once from
 * {@link #constraints()}; this class words its refusals, quoting a facet's list as the schema wrote it.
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
    private final io.ltr8.http.MediaTypeParser parser;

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
     * a refusal here is a bug. An empty list admits nothing there and everything to the library, so it is refused
     * here rather than passed on to widen.
     */
    private static io.ltr8.http.MediaTypeParser parserOf(MediaTypeType constraints) {
        if (constraints.types().filter(List::isEmpty).isPresent()
                || constraints.suffixes().filter(List::isEmpty).isPresent()) {
            throw new IllegalStateException("an empty types or suffixes reached a reader without its coherence check");
        }
        try {
            return MediaType.parser().allowParameters(constraints.allowParameters())
                    .types(constraints.types().orElse(List.of())).suffixes(constraints.suffixes().orElse(List.of()))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a media type facet reached a reader without its coherence check", e);
        }
    }

    @Override
    public MediaType read(String text) {
        try {
            return parser.parse(text);
        } catch (MediaTypeSyntaxException e) {
            throw new AtomParseException("'" + text + "' is not a media type: it " + e.detail(), "a media type");
        } catch (MediaTypeConstraintException e) {
            MediaType value = e.mediaType();
            throw switch (e.constraint()) {
                case PARAMETERS -> new AtomValidationException("'" + text + "' carries parameters, and this type "
                        + "admits a media type without them (allow_parameters: false)",
                        "a media type without parameters");
                case TYPE -> {
                    List<String> types = constraints.types().orElseThrow();
                    yield new AtomValidationException("'" + text + "' has the type '" + value.type() + "', which is "
                            + "not one of " + types, "a media type of type " + String.join(", ", types));
                }
                case SUFFIX -> {
                    List<String> suffixes = constraints.suffixes().orElseThrow();
                    yield new AtomValidationException("'" + text + "' has the subtype '" + value.subtype() + "', "
                            + "which is none of " + suffixes + " and has none of them as its suffix",
                            "a media type with the suffix " + String.join(", ", suffixes));
                }
            };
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
