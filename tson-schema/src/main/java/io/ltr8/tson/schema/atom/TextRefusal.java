package io.ltr8.tson.schema.atom;

import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.units.CodePoints;
import io.ltr8.unicode.units.Quote;

import java.util.Optional;

/**
 * How a family composing {@code unicode.text_type} refuses a value, whichever namespace declares it: the subject a
 * refusal names, and the type's three length facets.
 */
public final class TextRefusal {

    private TextRefusal() {
    }

    /**
     * How a refusal names a token: the written text quoted by {@link Quote#of}, and where the type's form changed
     * it, the value it was read as -- {@code "PUT" (read as "put" under NFKC_CASEFOLD)}. The facets judge the value,
     * so the message states it; the written spelling leads because it is the text a reader has to find in the
     * document, and a repair of a generated document starts from what was emitted.
     */
    public static String subject(String written, String value, Normalization form) {
        return written.equals(value) ? Quote.of(written)
                : Quote.of(written) + " (read as " + Quote.of(value) + " under " + form + ")";
    }

    /**
     * {@link #checkLengths(String, String, Optional, Optional, Optional)} over {@code value}, read from {@code written}
     * under {@code form}, its {@link #subject} built only where a facet refuses it: a read that passes quotes nothing.
     *
     * @throws AtomValidationException if {@code value} breaks one
     */
    public static void checkLengths(String value, String written, Normalization form, Optional<Long> length,
                                    Optional<Long> minLength, Optional<Long> maxLength) {
        if (length.isEmpty() && minLength.isEmpty() && maxLength.isEmpty()) {
            return;
        }
        int count = CodePoints.length(value);
        if (length.isPresent() && count != length.get() || minLength.isPresent() && count < minLength.get()
                || maxLength.isPresent() && count > maxLength.get()) {
            checkLengths(value, subject(written, value, form), length, minLength, maxLength);
        }
    }

    /**
     * {@code text_type}'s three length facets over {@code text}, a refusal naming it as {@code subject}. A length
     * counts code points, as {@code text_type} says, so a character outside the Basic Multilingual Plane is one
     * character and not the two UTF-16 units {@link String#length} would count.
     *
     * @throws AtomValidationException if {@code text} breaks one
     */
    public static void checkLengths(String text, String subject, Optional<Long> length, Optional<Long> minLength,
                                    Optional<Long> maxLength) {
        if (length.isEmpty() && minLength.isEmpty() && maxLength.isEmpty()) {
            return;
        }
        int count = CodePoints.length(text);
        if (length.isPresent() && count != length.get()) {
            throw new AtomValidationException(
                    subject + " is " + count + " characters, expected exactly " + length.get(),
                    "exactly " + length.get() + " characters");
        }
        if (minLength.isPresent() && count < minLength.get()) {
            throw new AtomValidationException(
                    subject + " is " + count + " characters, less than the minimum " + minLength.get(),
                    "at least " + minLength.get() + " characters");
        }
        if (maxLength.isPresent() && count > maxLength.get()) {
            throw new AtomValidationException(
                    subject + " is " + count + " characters, more than the maximum " + maxLength.get(),
                    "at most " + maxLength.get() + " characters");
        }
    }
}
