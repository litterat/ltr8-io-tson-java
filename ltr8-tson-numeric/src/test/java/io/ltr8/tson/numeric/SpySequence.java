package io.ltr8.tson.numeric;

/**
 * A caller's own text, which records whether anything read it outside {@code [begin, end)} or copied it, so a test can
 * tell that a read was handed this very sequence and its range.
 */
final class SpySequence implements CharSequence {

    private final String text;
    private final int begin;
    private final int end;
    private boolean strayed;

    SpySequence(String text, int begin, int end) {
        this.text = text;
        this.begin = begin;
        this.end = end;
    }

    /** Whether a character outside the range was read, or the sequence was copied whole or in part. */
    boolean strayed() {
        return strayed;
    }

    @Override
    public int length() {
        return text.length();
    }

    @Override
    public char charAt(int index) {
        strayed |= index < begin || index >= end;
        return text.charAt(index);
    }

    @Override
    public CharSequence subSequence(int start, int stop) {
        strayed = true;
        return text.subSequence(start, stop);
    }

    @Override
    public String toString() {
        strayed = true;
        return text;
    }
}
