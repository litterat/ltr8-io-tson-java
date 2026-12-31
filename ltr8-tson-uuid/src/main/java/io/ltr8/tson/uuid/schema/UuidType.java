package io.ltr8.tson.uuid.schema;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.uuid.UuidFormat;
import io.ltr8.uuid.UuidVariant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * uuid.tn's constructor (§5.5's {@code uuid} atom, RFC 9562). Pure
 * constraint values, no parsing/validation behavior -- {@code UuidTypeConstructor}'s atom
 * holds one of these and does the actual reading/writing.
 *
 * <p>Also an {@link Atom} variant: uuid.tn's {@code uuid} is a constructor-application
 * instance (§5.5) whose resolved body is exactly {@link #UNCONSTRAINED}.
 */
@Typename(name = "uuid_type")
public record UuidType(TypeChain chain,
        Optional<List<Variant>> variants, Optional<List<Long>> versions, Form form) implements Atom {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public UuidType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public UuidType(Optional<List<Variant>> variants, Optional<List<Long>> versions, Form form) {
        this(TypeChain.EMPTY, variants, versions, form);
    }

    @Override
    public UuidType withChain(TypeChain chain) {
        return new UuidType(chain, variants, versions, form);
    }

    /** uuid.tn's {@code uuid_variant}, RFC 9562 §4.1's variants. */
    public enum Variant {
        NCS_COMPATIBLE, IETF, MICROSOFT_COMPATIBLE, RESERVED_FUTURE;

        /** The variant as {@code ltr8-uuid} names it. */
        public UuidVariant variant() {
            return switch (this) {
                case NCS_COMPATIBLE -> UuidVariant.NCS_COMPATIBLE;
                case IETF -> UuidVariant.IETF;
                case MICROSOFT_COMPATIBLE -> UuidVariant.MICROSOFT_COMPATIBLE;
                case RESERVED_FUTURE -> UuidVariant.RESERVED_FUTURE;
            };
        }
    }

    /**
     * uuid.tn's {@code uuid_form}, the one text a UUID is read from and written to. Like {@code bytes}' alphabet it
     * picks a spelling and changes no value, so it is part of the type and no narrowing.
     */
    public enum Form {
        HYPHENATED, COMPACT, BRACED;

        /** The form as {@code ltr8-uuid} names it. */
        public UuidFormat.Form form() {
            return switch (this) {
                case HYPHENATED -> UuidFormat.Form.HYPHENATED;
                case COMPACT -> UuidFormat.Form.COMPACT;
                case BRACED -> UuidFormat.Form.BRACED;
            };
        }
    }

    /** uuid.tn's {@code uuid}, the unconstrained UUID, §5.5's {@code !uuid}. */
    public static final UuidType UNCONSTRAINED = new UuidType(Optional.empty(), Optional.empty(), Form.HYPHENATED);

    /** {@link #UNCONSTRAINED} admitting only {@code versions}. */
    public static UuidType ofVersions(long... versions) {
        return new UuidType(Optional.empty(), Optional.of(Arrays.stream(versions).boxed().toList()), Form.HYPHENATED);
    }

    /**
     * {@inheritDoc}
     *
     * <p>{@code variants} and {@code versions} are member sets and only shrink, and stating one over a source that
     * states none narrows. {@code form} may not be refined at all, for the reason {@code binary.bytes_type}'s
     * {@code encoding} may not: a spelling narrows nothing, so another form is another instance.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof UuidType other)) {
            return List.of("refines a uuid with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        if (form != other.form) {
            violations.add("form " + other.form + " replaces the source's own " + form
                    + "; a form is a spelling and not a narrowing, so it is not refinable -- declare a "
                    + "new type instead (!uuid_type { form: " + other.form + " })");
        }
        AtomNarrowing.checkSubset(violations, "variants", variants.orElse(List.of()),
                other.variants.orElse(List.of()));
        AtomNarrowing.checkSubset(violations, "versions", versions.orElse(List.of()),
                other.versions.orElse(List.of()));
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>{@code ltr8-uuid}'s judgement of the options ({@link UuidFormat.Builder#validate}): a version lies in 0-15,
     * RFC 9562's four-bit field, and {@code versions} admits only the {@code IETF} variant, so beside a
     * {@code variants} without it the body admits no UUID ([TSON-SCHEMA] §7.4).
     */
    @Override
    public List<String> coherenceCheck() {
        UuidFormat.Builder builder = UuidFormat.builder();
        variants.ifPresent(stated -> builder.variants(stated.stream().map(Variant::variant).toList()));
        versions.ifPresent(builder::versions);
        List<String> violations = new ArrayList<>();
        builder.validate((option, violation, conflicting, value) -> violations.add(switch (violation) {
            case EMPTY -> option.name().toLowerCase(Locale.ROOT) + " is empty, so the body admits no UUID";
            case OUT_OF_RANGE -> "versions holds " + value + ", outside 0-15, the versions a UUID can have";
            case CONFLICT -> "versions is set and variants " + variants.orElseThrow() + " does not hold IETF, the only "
                    + "variant in which a UUID has a version, so the body admits no UUID";
        }));
        return List.copyOf(violations);
    }
}
