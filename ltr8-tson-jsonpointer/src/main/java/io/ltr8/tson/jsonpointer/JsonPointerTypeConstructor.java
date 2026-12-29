package io.ltr8.tson.jsonpointer;

import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.jsonpointer.JsonPointerConstraintException.Constraint;
import io.ltr8.jsonpointer.JsonPointerFormat;
import io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason;
import io.ltr8.jsonpointer.JsonPointerTextException;
import io.ltr8.tson.jsonpointer.schema.JsonPointerType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * jsonpointer.tn's {@code json_pointer_type} as the atom held in a definition's place: its natural type
 * {@link JsonPointer}, equal by its reference tokens and written in the form's canonical text, and the text as written.
 * {@code form} is the format's form and the length facets its bounds, in code points; where no {@code max_length} is
 * given the format's own maximum bounds a read and a write alike.
 */
public final class JsonPointerTypeConstructor
        extends AtomTypeConstructor<JsonPointerType, JsonPointerTypeConstructor.JsonPointerAtom> {

    private static final AtomMethods<JsonPointerAtom> METHODS = AtomMethods.stated(JsonPointerAtom.class)
            .atom(JsonPointerAtom.class, JsonPointer.class);

    private JsonPointerTypeConstructor(AtomMethods<JsonPointerAtom> methods) {
        super(JsonPointerType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<JsonPointerType, JsonPointerAtom> builder() {
        return builder(METHODS, JsonPointerTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if a length bound is one the format refuses, which coherence refuses */
    @Override
    public JsonPointerAtom construct(JsonPointerType definition) {
        Refusal refusal = new Refusal(definition.maxLength().isPresent());
        JsonPointerFormat.Builder builder = JsonPointerFormat.builder().form(definition.form().form())
                .readRefusal(refusal).writeRefusal(refusal);
        definition.minLength().ifPresent(builder::minLength);
        definition.maxLength().ifPresent(builder::maxLength);
        JsonPointerFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a length bound reached a reader without its coherence check", e);
        }
        return new JsonPointerAtom(definition, format, methods());
    }

    /** A JSON Pointer's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class JsonPointerAtom extends RuntimeAtom<JsonPointerType, JsonPointer> {

        private final JsonPointerFormat format;

        private JsonPointerAtom(JsonPointerType definition, JsonPointerFormat format,
                AtomMethods<JsonPointerAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public JsonPointerFormat format() {
            return format;
        }

        @Override
        public JsonPointer read(CharSequence text, int begin, int end) {
            return format.readJsonPointer(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, JsonPointer value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A refused write of
     * a pointer is handed no text, so it is worded by the count. A maximum no facet set is the library's own, a §9.1
     * refusal and not a verdict; the format's {@code maxLength()} answers the default as it answers a facet's, so
     * which it is is held here.
     */
    private record Refusal(boolean facetMaximum)
            implements JsonPointerFormat.ReadRefusal, JsonPointerFormat.WriteRefusal {

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, JsonPointerFormat format, Reason reason,
                int index) {
            boolean fragment = format.form() == JsonPointerFormat.Form.FRAGMENT;
            // The library counts an index from the sequence's start, and a token's is from its own. Every reason names
            // a character, but an index below zero would name none, and is never moved.
            int within = index < 0 ? index : index - from;
            return new AtomParseException(Quote.of(text, from, to) + " is not a JSON Pointer"
                    + (fragment ? "'s URI fragment (RFC 6901 §6)" : " (RFC 6901 §3)") + ": it "
                    + detail(text, index, within, reason, fragment),
                    fragment ? "a JSON Pointer's URI fragment" : "a JSON Pointer");
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, JsonPointerFormat format,
                Constraint constraint, long count, long bound) {
            return length(Quote.of(text, from, to) + " is ", constraint, count, bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, JsonPointerFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(JsonPointerFormat format, Constraint constraint, long count, long bound) {
            return length("the value written is ", constraint, count, bound);
        }

        /** Only a pointer and a text are written, and every pointer has a text: a write by tokens is no write here. */
        @Override
        public RuntimeException unwritable(JsonPointerFormat format, JsonPointerTextException.Reason reason) {
            return new IllegalStateException("a JSON Pointer of no text reached a write: " + reason);
        }

        private RuntimeException length(String subject, Constraint constraint, long count, long bound) {
            if (constraint == Constraint.MAX_LENGTH && !facetMaximum) {
                return LengthRefusal.of("json_pointer", bound);
            }
            String counted = subject + count + " code points long, ";
            return switch (constraint) {
                case MIN_LENGTH -> new AtomValidationException(counted + "less than the minimum " + bound,
                        "at least " + bound + " code points");
                case MAX_LENGTH -> new AtomValidationException(counted + "more than the maximum " + bound,
                        "at most " + bound + " code points");
                // A minor version of the library may add a constraint, and a consumer may resolve one newer than this.
                default -> new AtomValidationException(counted + "refused by " + constraint + " of " + bound,
                        "a JSON Pointer of an admitted length");
            };
        }

        /** What {@code reason} says of the character at {@code index}, worded at {@code within}, the token's own. */
        private static String detail(CharSequence text, int index, int within, Reason reason, boolean fragment) {
            String at = within < 0 ? "" : " at index " + within;
            return switch (reason) {
                case CHARACTER -> within == 0 && text.charAt(index) == '#'
                        ? "has '#'" + at + ": a fragment is written without the '#' before it"
                        : "has " + character(text, index) + at + ", which a URI fragment does not admit: write it "
                                + "percent-encoded";
                case PERCENT -> "has '%'" + at + " without two hexadecimal digits after it";
                case ENCODING -> fragment
                        ? "has a percent-encoded octet" + at + " that is not part of well-formed UTF-8"
                        : "has a surrogate" + at + " that is not half of a pair";
                case START -> "has " + character(text, index) + at + " where '/' is due: a pointer is empty or "
                        + "begins with '/'";
                case ESCAPE -> "has a '~'" + at + " not followed by '0' or '1': a '~' in a token is written '~0' "
                        + "and a '/' '~1'";
                // As for a constraint: a reason this library has no words for is still a form error.
                default -> "is refused as " + reason + at;
            };
        }

        /** The character at {@code index}, by its code point where it is no printable ASCII. */
        private static String character(CharSequence text, int index) {
            if (index < 0) {
                return "a character";
            }
            int cp = Character.codePointAt(text, index);
            return cp > 0x20 && cp < 0x7F ? "'" + (char) cp + "'" : "U+%04X".formatted(cp);
        }
    }
}
