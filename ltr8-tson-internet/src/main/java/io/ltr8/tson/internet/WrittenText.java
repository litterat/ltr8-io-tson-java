package io.ltr8.tson.internet;

import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.units.Quote;

/**
 * The text read, carrying the text written before the type's normalization, which only a refusal consults: a format's
 * refusal is built once and handed the sequence it read, so the subject a diagnostic names rides in the sequence. A
 * value built from it holds the text read, as one built from the {@code String} would.
 */
record WrittenText(String written, String read, Normalization form) implements CharSequence {

    /** What a format reads for {@code written}, normalized to {@code read} under {@code form}. */
    static CharSequence of(String written, String read, Normalization form) {
        return written.equals(read) ? read : new WrittenText(written, read, form);
    }

    /**
     * The subject a refusal of {@code [from, to)} of {@code text}, a sequence a format was handed, names
     * ({@code TextRefusal.subject}); a {@code WrittenText} is always read whole.
     */
    static String subject(CharSequence text, int from, int to) {
        return text instanceof WrittenText w ? TextRefusal.subject(w.written, w.read, w.form)
                : Quote.of(text, from, to);
    }

    @Override
    public int length() {
        return read.length();
    }

    @Override
    public char charAt(int index) {
        return read.charAt(index);
    }

    @Override
    public CharSequence subSequence(int from, int to) {
        return read.subSequence(from, to);
    }

    @Override
    public String toString() {
        return read;
    }
}
