package io.ltr8.tson.http;

import io.ltr8.http.AcceptConstraintException.Constraint;
import io.ltr8.http.AcceptFormat;
import io.ltr8.http.AcceptSyntaxException.Reason;
import io.ltr8.http.MediaRange;
import io.ltr8.tson.http.schema.MediaRangeType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * http.tn's {@code media_range_type} as the atom held in a definition's place: its natural type {@link MediaRange},
 * written as its canonical text, and the text as written. The type has no facet, so every atom holds the one format,
 * at its default bound on the length.
 *
 * <p>The text is read by {@link AcceptFormat#readMediaRange} and never by the format's own {@code readString} or
 * {@code write(StringBuilder, String)}: those judge a whole {@code Accept} field, which admits a list of ranges where
 * this type is one.
 */
public final class MediaRangeTypeConstructor
        extends AtomTypeConstructor<MediaRangeType, MediaRangeTypeConstructor.MediaRangeAtom> {

    private static final String EXPECTED = "a media range";

    private static final AcceptFormat ACCEPT = AcceptFormat.builder().readRefusal(Refusal.INSTANCE)
            .writeRefusal(Refusal.INSTANCE).build();

    private static final AtomMethods<MediaRangeAtom> METHODS = AtomMethods.stated(MediaRangeAtom.class)
            .atom(MediaRangeAtom.class, MediaRange.class);

    private MediaRangeTypeConstructor(AtomMethods<MediaRangeAtom> methods) {
        super(MediaRangeType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<MediaRangeType, MediaRangeAtom> builder() {
        return builder(METHODS, MediaRangeTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> {
                    atom.format().readMediaRange(text, begin, end);
                    return text.subSequence(begin, end).toString();
                })
                .writes(String.class, (atom, sink, text) -> {
                    atom.format().readMediaRange(text);
                    sink.append(text);
                });
    }

    @Override
    public MediaRangeAtom construct(MediaRangeType definition) {
        return new MediaRangeAtom(definition, ACCEPT, methods());
    }

    /** A media range's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class MediaRangeAtom extends RuntimeAtom<MediaRangeType, MediaRange> {

        private final AcceptFormat format;

        private MediaRangeAtom(MediaRangeType definition, AcceptFormat format, AtomMethods<MediaRangeAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public AcceptFormat format() {
            return format;
        }

        @Override
        public MediaRange read(CharSequence text, int begin, int end) {
            return format.readMediaRange(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, MediaRange value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. Every index the
     * format reports names a character, or the start of an empty range, and counts from the sequence's start, as
     * {@link MediaTypeDiagnostics} reads it.
     */
    private enum Refusal implements AcceptFormat.ReadRefusal, AcceptFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, AcceptFormat format, Reason reason,
                int index) {
            return new AtomParseException(Quote.of(text, from, to) + " is not a media range: it "
                    + MediaTypeDiagnostics.detail(text, from, to, reason, index), EXPECTED);
        }

        /** The library's default maximum stands, no facet setting one: a text past it is refused, not judged. */
        @Override
        public RuntimeException length(CharSequence text, int from, int to, AcceptFormat format,
                Constraint constraint, long count, long bound) {
            return LengthRefusal.of("media_range", bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, AcceptFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(AcceptFormat format, Constraint constraint, long count, long bound) {
            return LengthRefusal.of("media_range", bound);
        }
    }
}
