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
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * uuid.tn's {@code uuid_type} as the atom held in a definition's place: its natural type {@link UUID}, and the text as
 * written. The {@code variants} and {@code versions} facets are the format's options of those names; {@code versions}
 * admits only the variant in which a UUID has a version.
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

    /**
     * @throws UnsupportedOperationException for a {@code COMPACT} or {@code BRACED} form
     * @throws IllegalStateException if {@code variants} and {@code versions} admit no UUID, which coherence refuses
     */
    @Override
    public UuidAtom construct(UuidType definition) {
        if (definition.form() != UuidType.Form.HYPHENATED) {
            throw new UnsupportedOperationException("a uuid_type of form " + definition.form() + " is not "
                    + "implemented: ltr8-uuid reads and writes RFC 9562's 36-character form only");
        }
        UuidFormat.Builder builder = UuidFormat.builder().readRefusal(Refusal.INSTANCE)
                .writeRefusal(Refusal.INSTANCE);
        definition.variants().ifPresent(variants -> builder.variants(
                variants.stream().map(UuidType.Variant::variant).toList()));
        definition.versions().ifPresent(builder::versions);
        UuidFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a variant or version reached a reader without its coherence check", e);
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

    /**
     * A UUID the {@code variants} or {@code versions} facet refuses: one of a variant other than {@code IETF} has no
     * version at all.
     */
    private static AtomValidationException refused(CharSequence text, int from, int to, UuidFormat format,
            Constraint constraint, UuidVariant variant, long version) {
        String quoted = Quote.of(text, from, to);
        if (constraint == Constraint.VARIANTS) {
            String expected = "variant " + either(format.variants().orElseThrow());
            return new AtomValidationException(quoted + " is of variant " + variant + ", expected " + expected,
                    expected);
        }
        String expected = "version " + either(format.versions().orElseThrow());
        return new AtomValidationException(variant != UuidVariant.IETF
                ? quoted + " is not of RFC 9562's variant and has no version, expected " + expected
                : quoted + " is version " + version + ", expected " + expected, expected);
    }

    /** {@code 4}, {@code 4 or 7}, {@code 1, 4 or 7}. */
    private static String either(List<?> admitted) {
        String last = String.valueOf(admitted.getLast());
        return admitted.size() == 1 ? last : admitted.subList(0, admitted.size() - 1).stream().map(String::valueOf)
                .collect(Collectors.joining(", ")) + " or " + last;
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

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, UuidFormat format,
                Constraint constraint, UuidVariant variant, long version) {
            return refused(text, from, to, format, constraint, variant, version);
        }

        @Override
        public RuntimeException syntax(CharSequence text, UuidFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, UuidFormat format, Constraint constraint,
                UuidVariant variant, long version) {
            return refused(text, 0, text.length(), format, constraint, variant, version);
        }
    }
}
