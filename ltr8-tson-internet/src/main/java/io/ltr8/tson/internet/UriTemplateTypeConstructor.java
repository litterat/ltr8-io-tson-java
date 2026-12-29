package io.ltr8.tson.internet;

import io.ltr8.internet.UriTemplate;
import io.ltr8.internet.UriTemplateConstraintException.Constraint;
import io.ltr8.internet.UriTemplateFormat;
import io.ltr8.internet.UriTemplateSyntaxException.Reason;
import io.ltr8.tson.internet.schema.UriTemplateType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.units.Quote;
import java.util.List;
import java.util.Optional;

/**
 * net.tn's {@code uri_template_type} as the atom held in a definition's place: its natural type {@link UriTemplate}
 * and the text as written, which are one spelling, since a template is its text. {@code max_level} is the format's
 * {@code maxLevel}; the {@code text_type} facets are judged beside the format ({@link TextFacets}), as
 * {@link IriTypeConstructor} judges them.
 */
public final class UriTemplateTypeConstructor
        extends AtomTypeConstructor<UriTemplateType, UriTemplateTypeConstructor.UriTemplateAtom> {

    private static final String EXPECTED = "an RFC 6570 URI Template";

    private static final AtomMethods<UriTemplateAtom> METHODS = AtomMethods.stated(UriTemplateAtom.class)
            .atom(UriTemplateAtom.class, UriTemplate.class);

    private UriTemplateTypeConstructor(AtomMethods<UriTemplateAtom> methods) {
        super(UriTemplateType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<UriTemplateType, UriTemplateAtom> builder() {
        return builder(METHODS, UriTemplateTypeConstructor::new)
                .reads(String.class, UriTemplateTypeConstructor::readText)
                .writes(String.class, UriTemplateTypeConstructor::writeText);
    }

    /** @throws IllegalStateException if {@code max_level} lies outside 1-4, which coherence refuses */
    @Override
    public UriTemplateAtom construct(UriTemplateType definition) {
        UriTemplateFormat format;
        try {
            UriTemplateFormat.Builder builder = UriTemplateFormat.builder()
                    .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
            definition.maxLevel().ifPresent(level -> builder.maxLevel(Math.toIntExact(level)));
            format = builder.build();
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalStateException("a uri_template facet reached a reader without its coherence check", e);
        }
        TextFacets facets = TextFacets.of(definition.length(), definition.minLength(), definition.maxLength(),
                definition.pattern());
        return new UriTemplateAtom(definition, format, facets, methods());
    }

    private static String readText(UriTemplateAtom atom, CharSequence text, int begin, int end) {
        return atom.read(text, begin, end).text();
    }

    private static void writeText(UriTemplateAtom atom, StringBuilder sink, String text) {
        int at = sink.length();
        atom.format.write(sink, text);
        atom.judgeWritten(sink, at, text);
    }

    /** A URI Template's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class UriTemplateAtom extends RuntimeAtom<UriTemplateType, UriTemplate> {

        private final UriTemplateFormat format;
        private final TextFacets facets;

        private UriTemplateAtom(UriTemplateType definition, UriTemplateFormat format, TextFacets facets,
                AtomMethods<UriTemplateAtom> methods) {
            this.format = format;
            this.facets = facets;
            super(definition, methods);
        }

        /**
         * The format this atom reads and writes through, its refusals installed, for a registered read or write. It
         * judges neither the normalization nor the {@code text_type} facets, which only this family's reads and
         * writes judge.
         */
        public UriTemplateFormat format() {
            return format;
        }

        @Override
        public UriTemplate read(CharSequence text, int begin, int end) {
            // Normalization applies to a String alone (no apply(CharSequence, int, int)), and the facets judge one.
            String written = text.subSequence(begin, end).toString();
            Normalization form = definition().normalization();
            String value = form.apply(written);
            UriTemplate read = format.readUriTemplate(WrittenText.of(written, value, form));
            facets.judge(value, written, form);
            judgeMember(value);
            return read;
        }

        @Override
        public void write(StringBuilder sink, UriTemplate value) {
            int at = sink.length();
            format.write(sink, value);
            judgeWritten(sink, at, value.text());
        }

        private void judgeWritten(StringBuilder sink, int at, String text) {
            facets.judgeWritten(sink, at, text);
            try {
                judgeMember(text);
            } catch (AtomTypeException refused) {
                sink.setLength(at);
                throw refused;
            }
        }

        /** A template is its text as written, so a member is one by its text. */
        private void judgeMember(String text) {
            Optional<List<String>> members = definition().members();
            if (members.isPresent() && !members.get().contains(text)) {
                throw new AtomValidationException(Quote.of(text) + " is not a member of this type -- expected one of "
                        + members.get(), "one of (" + String.join(", ", members.get()) + ")");
            }
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A read's subject is
     * the text as written ({@link WrittenText}); a template written is its text, so its refusal is a read's.
     */
    private enum Refusal implements UriTemplateFormat.ReadRefusal, UriTemplateFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, UriTemplateFormat format, Reason reason,
                int index) {
            return new AtomParseException(WrittenText.subject(text, from, to) + " is not a URI Template (RFC 6570): it "
                    + detail(text, from, to, reason, index), EXPECTED);
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, UriTemplateFormat format,
                Constraint constraint, long count, long bound) {
            return LengthRefusal.of("uri_template", bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, UriTemplateFormat format,
                Constraint constraint, long level, long bound) {
            return new AtomValidationException(WrittenText.subject(text, from, to) + " is a level " + level
                    + " template, and this type admits levels up to " + bound + " (max_level: " + bound + ")",
                    "a URI Template of level at most " + bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, UriTemplateFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(UriTemplateFormat format, Constraint constraint, long count, long bound) {
            return LengthRefusal.of("uri_template", bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, UriTemplateFormat format, Constraint constraint, long level,
                long bound) {
            return bound(text, 0, text.length(), format, constraint, level, bound);
        }

        /**
         * What {@code reason} says of the character at {@code index}, which the library names and does not word, its
         * index counted from {@code from}.
         */
        private static String detail(CharSequence text, int from, int to, Reason reason, int index) {
            String at = "at index " + (index - from);
            return switch (reason) {
                case LITERAL -> "has " + character(text, index) + " " + at + ", which no literal holds: write it "
                        + "percent-encoded";
                case NOT_UCSCHAR -> "has " + character(text, index) + " " + at + ", which RFC 3987 admits in no IRI";
                case PERCENT_ENCODING -> "has '%' " + at + " without two hexadecimal digits after it";
                case UNCLOSED_EXPRESSION -> "has '{' " + at + " and no '}' to close it";
                case RESERVED_OPERATOR -> "has the operator " + character(text, index) + " " + at
                        + ", which RFC 6570 reserves for future extension";
                case VARIABLE_NAME -> "has " + found(text, to, index) + " " + at
                        + ", where a variable name or what may follow one is due";
                case MODIFIER -> "has " + found(text, to, index) + " " + at + ", which cannot continue a modifier: a "
                        + "prefix length is 1 to 9999 with no leading zero, and ',' or '}' follows a modifier";
            };
        }

        /** What stands at {@code index}: a character, or the end of a text that stops where more was due. */
        private static String found(CharSequence text, int to, int index) {
            return index < to ? character(text, index) : "its end";
        }

        /** The character at {@code index}, by its code point where it is no printable ASCII. */
        private static String character(CharSequence text, int index) {
            int cp = Character.codePointAt(text, index);
            return cp > 0x20 && cp < 0x7F ? "'" + (char) cp + "'" : "U+%04X".formatted(cp);
        }
    }
}
