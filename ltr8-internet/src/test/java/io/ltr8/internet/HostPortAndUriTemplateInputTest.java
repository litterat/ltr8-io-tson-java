package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * {@code CharSequenceInputTest}'s terms for a host and port and a URI Template: every entry point over a
 * {@link CharSequence} that is not a {@code String} and over a range of a larger buffer gives the {@code String}'s
 * outcome, a refusal's index into the caller's buffer, and a test reads ASCII in place without a copy or a read
 * outside the range.
 */
class HostPortAndUriTemplateInputTest {

    enum Kind { PARSE, TRY, TEST }

    interface Whole {
        Object apply(CharSequence text);
    }

    interface Ranged {
        Object apply(CharSequence text, int from, int to);
    }

    record Entry(String name, Kind kind, List<String> texts, Whole whole, Ranged ranged) {
        @Override
        public String toString() {
            return name;
        }
    }

    record Outcome(Object value, Class<?> refusal, Object reason, int index, String message, Outcome cause) {

        Outcome shifted(int by) {
            if (refusal == null || index < 0) {
                return this;
            }
            return new Outcome(null, refusal, reason, index + by,
                    message.replace("at index " + index, "at index " + (index + by)),
                    cause == null ? null : cause.shifted(by));
        }
    }

    private static final List<String> HOST_PORTS = List.of("example.com:8080", "example.com", "example.com:",
            "[::1]:443", "[2001:db8::1]", "192.0.2.1:80", "B\u00FCcher.example:1", "xn--bcher-kva.example", "",
            ":80", "::1", "2001:db8::1:443", "[::1", "[::1]x", "[v1.x]:80", "[fe80::1%25eth0]", "a_b:1",
            "example.com:8a", "example.com:65536", "example.com:0080", "a.example:1:2", "a.example:65535");

    private static final List<String> TEMPLATES = List.of("", "/a{b}", "https://example.com{/id*}{?q,r}",
            "caf\u00E9/{+x:3}", "{#x,y}", "x%20y{.a}", "a b", "{", "{x", "{=x}", "{x:0}", "{x.}", "%2", "}",
            "{a,}", "{x*:2}", "\u0085{x}", "{.x}");

    private static final List<String[]> PADDING = List.of(new String[] {"", ""}, new String[] {"1", "1"},
            new String[] {"[", "]"}, new String[] {":", ":"}, new String[] {"{", "}"}, new String[] {"\u00E9.", "0-"});

    private static final HostPortParser BOUNDED = HostPort.parser().allowIdn(false).allowNoPort(false).minPort(80)
            .maxPort(8080).build();

    private static final UriTemplateParser LEVEL_TWO = UriTemplate.parser().maxLevel(2).build();

    static List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        add(entries, "HostPort", HOST_PORTS, HostPort::parse, HostPort::parse, HostPort::tryParse, HostPort::tryParse,
                HostPort::isValid, HostPort::isValid);
        add(entries, "HostPortParser(bounded)", HOST_PORTS, BOUNDED::parse, BOUNDED::parse, BOUNDED::tryParse,
                BOUNDED::tryParse, BOUNDED::isValid, BOUNDED::isValid);
        add(entries, "UriTemplate", TEMPLATES, UriTemplate::parse, UriTemplate::parse, UriTemplate::tryParse,
                UriTemplate::tryParse, UriTemplate::isValid, UriTemplate::isValid);
        add(entries, "UriTemplateParser(level 2)", TEMPLATES, LEVEL_TWO::parse, LEVEL_TWO::parse, LEVEL_TWO::tryParse,
                LEVEL_TWO::tryParse, LEVEL_TWO::isValid, LEVEL_TWO::isValid);
        return entries;
    }

    private static void add(List<Entry> entries, String name, List<String> texts, Whole parse, Ranged rangedParse,
            Whole tryParse, Ranged rangedTryParse, Whole isValid, Ranged rangedIsValid) {
        entries.add(new Entry(name + ".parse", Kind.PARSE, texts, parse, rangedParse));
        entries.add(new Entry(name + ".tryParse", Kind.TRY, texts, tryParse, rangedTryParse));
        entries.add(new Entry(name + ".isValid", Kind.TEST, texts, isValid, rangedIsValid));
    }

    static Stream<Entry> tests() {
        return entries().stream().filter(entry -> entry.kind == Kind.TEST);
    }

    @ParameterizedTest
    @MethodSource("entries")
    void aSequenceOtherThanAStringIsReadAsTheString(Entry entry) {
        for (String text : entry.texts) {
            Outcome expected = outcome(() -> entry.whole.apply(text));
            for (CharSequence sequence : List.of(new StringBuilder(text), CharBuffer.wrap(text),
                    CharBuffer.wrap(text.toCharArray()), new Guarded(text, 0, text.length(), true))) {
                assertEquals(expected, outcome(() -> entry.whole.apply(sequence)),
                        entry + " over " + sequence.getClass().getSimpleName() + " of \"" + text + "\"");
            }
        }
    }

    @ParameterizedTest
    @MethodSource("entries")
    void aRangeIsReadAsTheTextItHoldsAndARefusalIndexesTheBuffer(Entry entry) {
        for (String text : entry.texts) {
            Outcome whole = outcome(() -> entry.whole.apply(text));
            for (String[] pad : PADDING) {
                String buffer = pad[0] + text + pad[1];
                int from = pad[0].length();
                int to = from + text.length();
                Outcome ranged = outcome(() -> entry.ranged.apply(new Guarded(buffer, from, to, true), from, to));
                assertEquals(whole.shifted(from), ranged, entry + " over \"" + text + "\" in \"" + buffer + "\"");
            }
        }
    }

    @ParameterizedTest
    @MethodSource("tests")
    void aTestCopiesNothingOfAsciiText(Entry entry) {
        for (String text : entry.texts) {
            if (!text.chars().allMatch(c -> c < 0x80) || text.toLowerCase(Locale.ROOT).contains("xn--")) {
                continue;
            }
            Outcome whole = outcome(() -> entry.whole.apply(text));
            String buffer = "::" + text + "/:";
            Guarded padded = new Guarded(buffer, 2, 2 + text.length(), false);
            assertEquals(whole, outcome(() -> entry.ranged.apply(padded, 2, 2 + text.length())),
                    entry + " over \"" + text + "\" in \"" + buffer + "\"");
        }
    }

    @ParameterizedTest
    @MethodSource("entries")
    void anEmptyRangeIsReadAsTheEmptyText(Entry entry) {
        Outcome empty = outcome(() -> entry.whole.apply(""));
        for (int at = 0; at <= 3; at++) {
            int from = at;
            assertEquals(empty.shifted(from), outcome(() -> entry.ranged.apply("abc", from, from)),
                    entry + " at " + from);
        }
    }

    @ParameterizedTest
    @MethodSource("entries")
    void aRangeOutsideTheTextOrANullTextIsRefusedAtEntry(Entry entry) {
        assertThrows(IndexOutOfBoundsException.class, () -> entry.ranged.apply("a.example:1", 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> entry.ranged.apply("a.example:1", 0, 12));
        assertThrows(IndexOutOfBoundsException.class, () -> entry.ranged.apply("a.example:1", -1, 4));
        assertThrows(NullPointerException.class, () -> entry.ranged.apply(null, 0, 0));
        assertThrows(NullPointerException.class, () -> entry.whole.apply(null));
    }

    @ParameterizedTest
    @MethodSource("entries")
    void everyTableHoldsBothAnAcceptedAndARefusedText(Entry entry) {
        List<Outcome> outcomes = entry.texts.stream().map(text -> outcome(() -> entry.whole.apply(text))).toList();
        assertTrue(outcomes.stream().anyMatch(o -> o.refusal == null && !Boolean.FALSE.equals(o.value)
                && !Optional.empty().equals(o.value)), entry.name);
        assertTrue(outcomes.stream().anyMatch(o -> o.refusal != null || Boolean.FALSE.equals(o.value)
                || Optional.empty().equals(o.value)), entry.name);
    }

    private static Outcome outcome(Supplier<Object> call) {
        try {
            return new Outcome(call.get(), null, null, -1, null, null);
        } catch (IllegalArgumentException e) {
            return refused(e);
        }
    }

    private static Outcome refused(Throwable e) {
        Object reason;
        int index = -1;
        switch (e) {
            case HostPortSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case HostSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case UriTemplateSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case HostPortConstraintException x -> reason = x.constraint();
            case UriTemplateConstraintException x -> reason = x.constraint();
            default -> throw new AssertionError("unexpected " + e, e);
        }
        return new Outcome(null, e.getClass(), reason, index, e.getMessage(),
                e.getCause() == null ? null : refused(e.getCause()));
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
            if (!copyable) {
                throw new AssertionError("subSequence(" + start + ", " + end + ")");
            }
            return new Guarded(backing.substring(start, end), Math.max(from - start, 0),
                    Math.min(to, end) - start, true);
        }

        @Override
        public String toString() {
            if (!copyable) {
                throw new AssertionError("toString()");
            }
            return backing;
        }
    }
}
