package io.ltr8.tson.uuid;

import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.uuid.schema.UuidType;
import io.ltr8.unicode.units.Quote;
import io.ltr8.uuid.UuidConstraintException.Constraint;
import io.ltr8.uuid.UuidFormat;
import io.ltr8.uuid.UuidSyntaxException.Reason;
import io.ltr8.uuid.UuidVariant;
import java.util.UUID;

/**
 * uuid.tn's {@code uuid_type} as the atom held in a definition's place: its natural type {@link UUID}, and the text as
 * written. The {@code version} facet is the format's {@code versions}, which admits only the variant in which a UUID
 * has a version ({@code SPEC-FEEDBACK.md} #4).
 */
public final class UuidTypeConstructor extends AtomTypeConstructor<UuidType, UuidTypeConstructor.UuidAtom> {

    private static final AtomMethods<UuidAtom> METHODS = AtomMethods.stated(UuidAtom.class)
            .atom(UuidAtom.class, UUID.class);

    private UuidTypeConstructor(AtomMethods<UuidAtom> methods) {
        super(UuidType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<UuidType, UuidAtom> builder() {
        return builder(METHODS, UuidTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if {@code version} lies outside 0-15, which coherence refuses */
    @Override
    public UuidAtom construct(UuidType definition) {
        UuidFormat.Builder builder = UuidFormat.builder().readRefusal(Refusal.INSTANCE)
                .writeRefusal(Refusal.INSTANCE);
        definition.version().ifPresent(builder::versions);
        UuidFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a version reached a reader without its coherence check", e);
        }
        return new UuidAtom(definition, format, methods());
    }

    /** A UUID's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class UuidAtom extends RuntimeAtom<UuidType, UUID> {

        private final UuidFormat format;

        private UuidAtom(UuidType definition, UuidFormat format, AtomMethods<UuidAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public UuidFormat format() {
            return format;
        }

        @Override
        public UUID read(CharSequence text, int begin, int end) {
            return format.readUuid(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, UUID value) {
            format.write(sink, value);
        }
    }

    /** A UUID the {@code version} facet refuses: one of another variant has no version at all. */
    private static AtomValidationException version(CharSequence text, int from, int to, UuidFormat format,
            UuidVariant variant, long version) {
        String quoted = Quote.of(text, from, to);
        long expected = format.versions().orElseThrow().getFirst();
        return new AtomValidationException(variant != UuidVariant.IETF
                ? quoted + " is not of RFC 9562's variant and has no version, expected version " + expected
                : quoted + " is version " + version + ", expected version " + expected, "version " + expected);
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds; a write is handed
     * the text it makes of a UUID, so a refused value is worded as a read of that text.
     */
    private enum Refusal implements UuidFormat.ReadRefusal, UuidFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, UuidFormat format, Reason reason,
                int index) {
            return new AtomParseException(Quote.of(text, from, to)
                    + " is not a valid UUID -- expected RFC 9562's 8-4-4-4-12 hex-and-hyphen form (§5.5)", "a UUID");
        }

        /** A constraint is refused only where {@code version} is set, the one option the format is built from. */
        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, UuidFormat format,
                Constraint constraint, UuidVariant variant, long version) {
            return version(text, from, to, format, variant, version);
        }

        @Override
        public RuntimeException syntax(CharSequence text, UuidFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, UuidFormat format, Constraint constraint,
                UuidVariant variant, long version) {
            return version(text, 0, text.length(), format, variant, version);
        }
    }
}
