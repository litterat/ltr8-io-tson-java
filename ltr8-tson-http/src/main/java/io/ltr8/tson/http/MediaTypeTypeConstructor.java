package io.ltr8.tson.http;

import io.ltr8.http.HeldMediaTypes;
import io.ltr8.http.MediaType;
import io.ltr8.http.MediaTypeConstraintException.Constraint;
import io.ltr8.http.MediaTypeFormat;
import io.ltr8.http.MediaTypeSyntaxException.Reason;
import io.ltr8.tson.http.schema.MediaTypeType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;
import java.util.List;
import java.util.Locale;

/**
 * http.tn's {@code media_type_type} as the atom held in a definition's place: its natural type {@link MediaType}, read
 * through {@link HeldMediaTypes#COMMON} so a common media type is the instance held, and the text as written. The
 * facets are the format's options under their own names, but for {@code allow_parameters}: the format admits
 * parameters until it is told to refuse them, and the definition refuses them until it is told to admit them.
 */
public final class MediaTypeTypeConstructor
        extends AtomTypeConstructor<MediaTypeType, MediaTypeTypeConstructor.MediaTypeAtom> {

    private static final AtomMethods<MediaTypeAtom> METHODS = AtomMethods.stated(MediaTypeAtom.class)
            .atom(MediaTypeAtom.class, MediaType.class);

    private MediaTypeTypeConstructor(AtomMethods<MediaTypeAtom> methods) {
        super(MediaTypeType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<MediaTypeType, MediaTypeAtom> builder() {
        return builder(METHODS, MediaTypeTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if a list is empty or holds a name that is none, which coherence refuses */
    @Override
    public MediaTypeAtom construct(MediaTypeType definition) {
        MediaTypeFormat format;
        try {
            MediaTypeFormat.Builder builder = MediaTypeFormat.builder()
                    .refuseParameters(!definition.allowParameters())
                    .readRefusal(Refusal.INSTANCE)
                    .writeRefusal(Refusal.INSTANCE);
            definition.types().ifPresent(builder::types);
            definition.suffixes().ifPresent(builder::suffixes);
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a media type facet reached a reader without its coherence check", e);
        }
        return new MediaTypeAtom(definition, format, methods());
    }

    /** A media type's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class MediaTypeAtom extends RuntimeAtom<MediaTypeType, MediaType> {

        private final MediaTypeFormat format;

        private MediaTypeAtom(MediaTypeType definition, MediaTypeFormat format,
                AtomMethods<MediaTypeAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public MediaTypeFormat format() {
            return format;
        }

        @Override
        public MediaType read(CharSequence text, int begin, int end) {
            return format.readValue(text, begin, end, HeldMediaTypes.COMMON);
        }

        @Override
        public void write(StringBuilder sink, MediaType value) {
            format.write(sink, value);
        }
    }

    /**
     * The type and subtype are quoted in lowercase, as the value the library would have built holds them. A write is
     * handed the text it makes of a value, and refused in the words of a read of that text.
     */
    private enum Refusal implements MediaTypeFormat.ReadRefusal, MediaTypeFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, MediaTypeFormat format, Reason reason,
                int index) {
            if (reason == Reason.PARAMETER) {
                // Refused by the facet and not by the grammar, so it is the type that excludes the value.
                return new AtomValidationException(Quote.of(text, from, to) + " carries parameters, and this type "
                        + "admits a media type without them (allow_parameters: false)",
                        "a media type without parameters");
            }
            return new AtomParseException(Quote.of(text, from, to) + " is not a media type: it "
                    + MediaTypeDiagnostics.detail(text, from, to, reason, index), "a media type");
        }

        /** The library's default maximum stands, no facet setting one: a text past it is refused, not judged. */
        @Override
        public RuntimeException length(CharSequence text, int from, int to, MediaTypeFormat format,
                Constraint constraint, long count, long bound) {
            return LengthRefusal.of("media_type", bound);
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, MediaTypeFormat format,
                Constraint constraint, int slash, int subtypeEnd) {
            String quoted = Quote.of(text, from, to);
            return switch (constraint) {
                case MIN_LENGTH, MAX_LENGTH -> new IllegalStateException(constraint + " reached the media type's "
                        + "constraint refusal, which the library answers through length");
                case TYPES -> {
                    List<String> types = format.types().orElseThrow();
                    yield new AtomValidationException(quoted + " has the type " + Quote.of(folded(text, from, slash))
                            + ", which is not one of " + types, "a media type of type " + String.join(", ", types));
                }
                case SUFFIXES -> {
                    List<String> suffixes = format.suffixes().orElseThrow();
                    yield new AtomValidationException(quoted + " has the subtype "
                            + Quote.of(folded(text, slash + 1, subtypeEnd)) + ", which is none of " + suffixes
                            + " and has none of them as its suffix",
                            "a media type with the suffix " + String.join(", ", suffixes));
                }
            };
        }

        @Override
        public RuntimeException syntax(CharSequence text, MediaTypeFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, MediaTypeFormat format, Constraint constraint, int slash,
                int subtypeEnd) {
            return constraint(text, 0, text.length(), format, constraint, slash, subtypeEnd);
        }

        @Override
        public RuntimeException length(MediaTypeFormat format, Constraint constraint, long count, long bound) {
            return LengthRefusal.of("media_type", bound);
        }

        private static String folded(CharSequence text, int from, int to) {
            return text.subSequence(from, to).toString().toLowerCase(Locale.ROOT);
        }
    }
}
