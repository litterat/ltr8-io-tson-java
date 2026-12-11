package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.CharBuffer;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every read over a {@link CharSequence} that is not a {@code String}, and over a range of a larger buffer: the outcome
 * the {@code String} has, a refusal's index into the caller's buffer, and no read outside the range. A sequence that is
 * neither a {@code String} nor a {@code StringBuilder} is never copied, by any form, whether the text is admitted or
 * not; those two are copied only where {@link JdkBase64} decodes them, which {@link JdkPathTest} covers.
 */
class CharSequenceInputTest {

    /** Characters that would continue the text, or end its padding, if the range were not honoured. */
    private static final List<String[]> AROUND = List.of(new String[] {"", ""}, new String[] {"A", "A"},
            new String[] {"==", "=="}, new String[] {"é ", "\n😀"}, new String[] {"TWFu", "TWFu"});

    /** Octets whose text in every encoding is long enough for {@link JdkBase64} to decode a {@code String} of it. */
    private static final byte[] LONG = new byte[JdkBase64.SHORTEST * 3];

    static {
        for (int i = 0; i < LONG.length; i++) {
            LONG[i] = (byte) (i * 37 + 11);
        }
    }

    private record Outcome(String octets, BytesSyntaxException.Reason reason, int index) {

        Outcome shifted(int by) {
            return reason == null || index < 0 ? this : new Outcome(null, reason, index + by);
        }
    }

    static Stream<Arguments> texts() {
        Stream<Arguments> refused = ReasonTest.refusals().map(a -> Arguments.of(a.get()[0], a.get()[1]));
        Stream<Arguments> admitted = Stream.of(BytesEncoding.values()).flatMap(encoding -> Stream.of("",
                encoding.text(new byte[] {1}), encoding.text(new byte[] {1, 2}), encoding.text(new byte[] {1, 2, 3}),
                encoding.text(new byte[] {(byte) 0xFF, 0, (byte) 0x80, 0x7F, 9, 10, 11}), encoding.text(LONG))
                .map(text -> Arguments.of(encoding, text)));
        return Stream.concat(admitted, refused).flatMap(a -> AROUND.stream().map(around -> Arguments.of(a.get()[0],
                a.get()[1], around[0], around[1])));
    }

    @ParameterizedTest
    @MethodSource("texts")
    void aSequenceOtherThanAStringIsReadAsTheString(BytesEncoding encoding, String text, String before,
            String after) {
        Outcome expected = outcome(() -> encoding.parse(text));
        for (CharSequence sequence : List.of(new StringBuilder(text), CharBuffer.wrap(text),
                CharBuffer.wrap(text.toCharArray()), new Guarded(text, 0, text.length(), true))) {
            assertEquals(expected, outcome(() -> encoding.parse(sequence)), sequence.getClass().getSimpleName());
        }
    }

    @ParameterizedTest
    @MethodSource("texts")
    void aRangeIsReadAsTheTextItHoldsAndARefusalIndexesTheBuffer(BytesEncoding encoding, String text, String before,
            String after) {
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        assertEquals(outcome(() -> encoding.parse(text)).shifted(from),
                outcome(() -> encoding.parse(new Guarded(buffer, from, to, true), from, to)));
    }

    /**
     * Nothing copies a sequence that is neither a {@code String} nor a {@code StringBuilder} but a thrown refusal's
     * message, which reads it by index within the range.
     */
    @ParameterizedTest
    @MethodSource("texts")
    void everyFormReadsAnyOtherSequenceWithoutACopy(BytesEncoding encoding, String text, String before, String after) {
        Outcome whole = outcome(() -> encoding.parse(text));
        boolean admitted = whole.reason == null;
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        CharSequence alone = new Guarded(text, 0, text.length(), false);
        CharSequence ranged = new Guarded(buffer, from, to, false);
        BytesParser readyMade = ConfigurableParserTest.readyMade(encoding);
        BytesParser bounded = encoding.parser().minLength(1).maxLength(5).build();
        boolean boundedAdmits = admitted && whole.octets.length() / 2 >= 1 && whole.octets.length() / 2 <= 5;
        assertEquals(admitted, encoding.tryParse(alone).isPresent());
        assertEquals(admitted, encoding.isValid(alone));
        assertEquals(admitted, encoding.tryParse(ranged, from, to).isPresent());
        assertEquals(admitted, encoding.isValid(ranged, from, to));
        assertEquals(admitted, readyMade.tryParse(ranged, from, to).isPresent());
        assertEquals(admitted, readyMade.isValid(ranged, from, to));
        assertEquals(boundedAdmits, bounded.tryParse(alone).isPresent());
        assertEquals(boundedAdmits, bounded.isValid(alone));
        assertEquals(boundedAdmits, bounded.tryParse(ranged, from, to).isPresent());
        assertEquals(boundedAdmits, bounded.isValid(ranged, from, to));
        assertEquals(whole, outcome(() -> encoding.parse(alone)));
        assertEquals(whole.shifted(from), outcome(() -> encoding.parse(ranged, from, to)));
        assertEquals(whole.shifted(from), outcome(() -> readyMade.parse(ranged, from, to)));
        if (admitted) {
            if (boundedAdmits) {
                assertEquals(whole, outcome(() -> bounded.parse(ranged, from, to)));
            } else {
                assertThrows(BytesConstraintException.class, () -> bounded.parse(ranged, from, to));
            }
        }
    }

    @Test
    void anEmptyRangeIsReadAsTheEmptyText() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            for (int at = 0; at <= 4; at++) {
                assertEquals(0, encoding.parse(new Guarded("TWFu", at, at, false), at, at).length);
            }
        }
    }

    @Test
    void aRangeOutsideTheTextIsRefusedAtEntry() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            assertThrows(IndexOutOfBoundsException.class, () -> encoding.parse("TWFu", 3, 2));
            assertThrows(IndexOutOfBoundsException.class, () -> encoding.parse("TWFu", 0, 5));
            assertThrows(IndexOutOfBoundsException.class, () -> encoding.tryParse("TWFu", -1, 4));
            assertThrows(IndexOutOfBoundsException.class, () -> encoding.isValid("TWFu", 0, 5));
            assertThrows(IndexOutOfBoundsException.class, () -> BytesParser.BASE64.isValid("TWFu", 2, 1));
            assertEquals("text", assertThrows(NullPointerException.class,
                    () -> encoding.parse((CharSequence) null, 0, 0)).getMessage());
            assertEquals("text", assertThrows(NullPointerException.class,
                    () -> encoding.isValid(null)).getMessage());
            assertEquals("text", assertThrows(NullPointerException.class,
                    () -> BytesParser.BASE16.tryParse(null)).getMessage());
        }
    }

    private static Outcome outcome(Supplier<byte[]> parse) {
        try {
            return new Outcome(HexFormat.of().formatHex(parse.get()), null, -1);
        } catch (BytesSyntaxException e) {
            return new Outcome(null, e.reason(), e.index());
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
            if (!copyable) {
                throw new AssertionError("subSequence(" + start + ", " + end + ")");
            }
            return backing.subSequence(start, end);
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
