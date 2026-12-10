package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.CharBuffer;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * A mailbox over a {@link CharSequence} that is not a {@code String}, and over a range of a larger buffer: the same
 * outcome as the {@code String}, a refusal's index into the caller's buffer, no read outside the range, no copy by
 * {@code isValid} or by a refusal that builds no exception, and one copy of the range by a parse that succeeds.
 */
class MailboxCharSequenceTest {

    private static final List<String> TEXTS = List.of("ada@example.com", "x@y", "a.b@c.d", "", "ada", "@b", "a@",
            "a..b@c", "a@b.", "a@b@c", "a b@c", "j\u00F6rg@example.com", "a@b\n");

    /** Characters that would continue a mailbox if the range were not honoured, or end it wrongly. */
    private static final List<String[]> PADDING = List.of(new String[] {"", ""}, new String[] {"a", "b"},
            new String[] {"x@", "@y"}, new String[] {".", "."}, new String[] {"<", ">"}, new String[] {"\u00E9", " "});

    /** What a call came to: the value, or the refusal's reason, index and message. */
    private record Outcome(Object value, Object reason, int index, String message) {

        Outcome shifted(int by) {
            return reason == null ? this : new Outcome(null, reason, index + by,
                    message.replace(" at index " + index + " in ", " at index " + (index + by) + " in "));
        }
    }

    @Test
    void aSequenceOtherThanAStringIsReadAsTheString() {
        for (String text : TEXTS) {
            for (CharSequence sequence : List.of(new StringBuilder(text), CharBuffer.wrap(text),
                    CharBuffer.wrap(text.toCharArray()), new Guarded(text, 0, text.length(), true))) {
                String label = sequence.getClass().getSimpleName() + " of \"" + text + "\"";
                assertEquals(outcome(() -> Mailbox.parse(text)), outcome(() -> Mailbox.parse(sequence)), label);
                assertEquals(Mailbox.tryParse(text), Mailbox.tryParse(sequence), label);
                assertEquals(Mailbox.isValid(text), Mailbox.isValid(sequence), label);
            }
        }
    }

    @Test
    void aRangeIsReadAsTheTextItHoldsAndARefusalIndexesTheBuffer() {
        for (String text : TEXTS) {
            Outcome whole = outcome(() -> Mailbox.parse(text));
            for (String[] pad : PADDING) {
                String buffer = pad[0] + text + pad[1];
                int from = pad[0].length();
                int to = from + text.length();
                String label = "\"" + text + "\" in \"" + buffer + "\"";
                Guarded guarded = new Guarded(buffer, from, to, true);
                assertEquals(whole.shifted(from), outcome(() -> Mailbox.parse(guarded, from, to)), label);
                assertEquals(Mailbox.tryParse(text), Mailbox.tryParse(guarded, from, to), label);
                assertEquals(Mailbox.isValid(text), Mailbox.isValid(guarded, from, to), label);
            }
        }
    }

    @Test
    void whatNeedsNoValueCopiesNothing() {
        for (String text : TEXTS) {
            for (String[] pad : PADDING) {
                String buffer = pad[0] + text + pad[1];
                int from = pad[0].length();
                int to = from + text.length();
                Guarded guarded = new Guarded(buffer, from, to, false);
                String label = "\"" + text + "\" in \"" + buffer + "\"";
                assertEquals(Mailbox.isValid(text), Mailbox.isValid(guarded, from, to), label);
                if (!Mailbox.isValid(text)) {
                    assertEquals(Optional.empty(), Mailbox.tryParse(guarded, from, to), label);
                }
            }
            if (!Mailbox.isValid(text)) {
                assertEquals(Optional.empty(), Mailbox.tryParse(new Guarded(text, 0, text.length(), false)), text);
            }
            assertEquals(Mailbox.isValid(text), Mailbox.isValid(new Guarded(text, 0, text.length(), false)), text);
        }
    }

    @Test
    void anEmptyRangeIsRefusedAsTheEmptyText() {
        for (int from = 0; from <= 3; from++) {
            int at = from;
            assertEquals(outcome(() -> Mailbox.parse("")).shifted(at), outcome(() -> Mailbox.parse("a@b", at, at)),
                    "at " + at);
        }
    }

    @Test
    void aRangeOutsideTheTextIsRefusedBeforeItIsRead() {
        Guarded guarded = new Guarded("a@b", 3, 3, false);
        assertThrows(IndexOutOfBoundsException.class, () -> Mailbox.isValid(guarded, 0, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> Mailbox.parse(guarded, 2, 1));
    }

    private static Outcome outcome(Supplier<Mailbox> call) {
        try {
            return new Outcome(call.get(), null, -1, null);
        } catch (MailboxSyntaxException e) {
            return new Outcome(null, e.reason(), e.index(), e.getMessage());
        }
    }

    /**
     * A sequence that fails the test where it is read outside {@code [from, to)}, or, unless {@code copyable},
     * copied by {@code toString()} or {@code subSequence()}.
     */
    private record Guarded(String backing, int from, int to, boolean copyable) implements CharSequence {

        @Override
        public int length() {
            return backing.length();
        }

        @Override
        public char charAt(int index) {
            if (index < from || index >= to) {
                throw new AssertionError("read index " + index + " outside [" + from + ", " + to + ")");
            }
            return backing.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            if (!copyable || start != from || end != to) {
                throw new AssertionError("subSequence(" + start + ", " + end + ")");
            }
            return backing.substring(start, end);
        }

        @Override
        public String toString() {
            if (!copyable || from != 0 || to != backing.length()) {
                throw new AssertionError("toString()");
            }
            return backing;
        }
    }
}
