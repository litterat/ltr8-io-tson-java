package io.ltr8.tson.jsonpointer.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.jsonpointer.JsonPointerFormat;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * jsonpointer.tn's {@code jsonpointer.json_pointer_type} constructor (RFC 6901). Pure constraint value --
 * {@code JsonPointerTypeConstructor}'s atom does the reading, through {@code ltr8-jsonpointer}. {@code spec} is pinned
 * to RFC 6901, flat and a bare {@link String}, as net.tn's are.
 */
@Typename(name = "jsonpointer.json_pointer_type")
public record JsonPointerType(TypeChain chain,
        String spec, Form form, @Field("min_length") Optional<Long> minLength,
                                @Field("max_length") Optional<Long> maxLength) implements Atom {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public JsonPointerType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public JsonPointerType(String spec, Form form, Optional<Long> minLength, Optional<Long> maxLength) {
        this(TypeChain.EMPTY, spec, form, minLength, maxLength);
    }

    @Override
    public JsonPointerType withChain(TypeChain chain) {
        return new JsonPointerType(chain, spec, form, minLength, maxLength);
    }

    /**
     * jsonpointer.tn's {@code jsonpointer.json_pointer_form}, the text a pointer is read from and written to. The two
     * forms are two languages over one value space, neither inside the other ({@code %2Fa} is a fragment and no text,
     * {@code /a b} a text and no fragment), so a form is part of the type and no narrowing.
     */
    public enum Form {
        TEXT, FRAGMENT;

        /** The form as {@code ltr8-jsonpointer} names it. */
        public JsonPointerFormat.Form form() {
            return switch (this) {
                case TEXT -> JsonPointerFormat.Form.TEXT;
                case FRAGMENT -> JsonPointerFormat.Form.FRAGMENT;
            };
        }

        /** The most code points the format reads where no {@code max_length} is given. */
        public long defaultLength() {
            return switch (this) {
                case TEXT -> JsonPointerFormat.STANDARD.maxLength();
                case FRAGMENT -> JsonPointerFormat.FRAGMENT.maxLength();
            };
        }

        /** The greatest {@code max_length} the format takes. */
        public long greatestLength() {
            return switch (this) {
                case TEXT -> JsonPointerFormat.STANDARD.maxLengthCeiling();
                case FRAGMENT -> JsonPointerFormat.FRAGMENT.maxLengthCeiling();
            };
        }
    }

    /** {@code json_pointer_type.spec}'s pinned value. */
    public static final String SPEC = "https://www.rfc-editor.org/rfc/rfc6901";

    /** {@code json_pointer => !jsonpointer.json_pointer_type {}} -- jsonpointer.tn's {@code json_pointer}. */
    public static final JsonPointerType UNCONSTRAINED = new JsonPointerType(SPEC, Form.TEXT, Optional.empty(),
            Optional.empty());

    /**
     * {@inheritDoc}
     *
     * <p>{@code min_length} may only rise and {@code max_length} only fall. {@code form} may not be refined at all:
     * the two forms are two value sets of text, neither inside the other, so another form is another instance.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof JsonPointerType other)) {
            return List.of("refines a json_pointer with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        if (form != other.form) {
            violations.add("form " + other.form + " replaces the source's own " + form
                    + "; a form picks the type and is not a narrowing, so it is not refinable -- declare a new type "
                    + "instead (!jsonpointer.json_pointer_type { form: " + other.form + " })");
        }
        AtomNarrowing.checkAtLeast(violations, "min_length", minLength, other.minLength);
        AtomNarrowing.checkAtMost(violations, "max_length", maxLength, other.maxLength);
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>What {@code ltr8-jsonpointer}'s builder refuses: a negative bound, {@code min_length} above {@code max_length},
     * a {@code max_length} above the form's greatest, and a {@code min_length} above the form's default where no
     * {@code max_length} lowers or raises it.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkNonNegative(violations, "min_length", minLength);
        AtomCoherence.checkNonNegative(violations, "max_length", maxLength);
        AtomCoherence.checkOrdered(violations, "min_length", minLength, "max_length", maxLength);
        maxLength.filter(max -> max > form.greatestLength()).ifPresent(max -> violations.add("max_length " + max
                + " is above " + form.greatestLength() + ", the most code points a " + form + " pointer is read in"));
        if (maxLength.isEmpty()) {
            minLength.filter(min -> min > form.defaultLength()).ifPresent(min -> violations.add("min_length " + min
                    + " is above " + form.defaultLength() + ", the most code points a " + form + " pointer is read in "
                    + "where max_length is unset"));
        }
        return List.copyOf(violations);
    }
}
