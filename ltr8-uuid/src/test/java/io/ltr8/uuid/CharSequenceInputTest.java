/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.uuid;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.CharBuffer;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link Uuids#parse} over a {@link CharSequence} that is not a {@code String}, and over a range of a larger buffer:
 * the outcome the {@code String} has, a refusal's index into the caller's buffer, and no copy and no read outside
 * the range where the text is a UUID, nor by a form that does not throw, by a {@link UuidParser}, or by a form given
 * the caller's functions.
 */
class CharSequenceInputTest {

    private static final List<String> ACCEPTED = List.of("f81d4fae-7dec-11d0-a765-00a0c91e6bf6",
            "F81d4FAE-7dEc-11D0-a765-00A0c91E6bF6", "00000000-0000-0000-0000-000000000000",
            "ffffffff-ffff-ffff-ffff-ffffffffffff");

    /** Characters that would continue a UUID, or misplace a hyphen, if the range were not honoured. */
    private static final List<String[]> PADDING = List.of(new String[] {"", ""}, new String[] {"0", "0"},
            new String[] {"-ab", "f-"}, new String[] {"é{", "}١"});

    /** What a parse came to, a refusal's message included, so that two parses compare whole. */
    private record Outcome(Object value, UuidSyntaxException.Reason reason, int index, String message) {

        Outcome shifted(int by) {
            if (reason == null) {
                return this;
            }
            return new Outcome(null, reason, index + by,
                    message.replace(" at index " + index + " in ", " at index " + (index + by) + " in "));
        }
    }

    static Stream<String> texts() {
        return Stream.concat(ACCEPTED.stream(), ParseTest.refusals().map(arguments -> (String) arguments.get()[0]));
    }

    static Stream<Arguments> textsAndPadding() {
        return texts().flatMap(text -> PADDING.stream().map(pad -> Arguments.of(text, pad[0], pad[1])));
    }

    @ParameterizedTest
    @MethodSource("texts")
    void aSequenceOtherThanAStringIsReadAsTheString(String text) {
        Outcome expected = outcome(() -> Uuids.parse(text));
        for (CharSequence sequence : List.of(new StringBuilder(text), CharBuffer.wrap(text),
                CharBuffer.wrap(text.toCharArray()), new Guarded(text, 0, text.length(), true))) {
            assertEquals(expected, outcome(() -> Uuids.parse(sequence)), sequence.getClass().getSimpleName());
        }
    }

    @ParameterizedTest
    @MethodSource("textsAndPadding")
    void aRangeIsReadAsTheTextItHoldsAndARefusalIndexesTheBuffer(String text, String before, String after) {
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        assertEquals(outcome(() -> Uuids.parse(text)).shifted(from),
                outcome(() -> Uuids.parse(new Guarded(buffer, from, to, true), from, to)));
    }

    @ParameterizedTest
    @MethodSource("textsAndPadding")
    void aUuidIsReadWithoutACopy(String text, String before, String after) {
        Outcome whole = outcome(() -> Uuids.parse(text));
        if (whole.reason != null) {
            return;
        }
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        assertEquals(whole, outcome(() -> Uuids.parse(new Guarded(text, 0, text.length(), false))));
        assertEquals(whole, outcome(() -> Uuids.parse(new Guarded(buffer, from, to, false), from, to)));
    }

    /** The forms that do not throw copy no text, whether they admit it or not, and nor does a configured parser. */
    @ParameterizedTest
    @MethodSource("textsAndPadding")
    void theFormsThatDoNotThrowAndAConfiguredParserReadWithoutACopy(String text, String before, String after) {
        Outcome whole = outcome(() -> Uuids.parse(text));
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        CharSequence alone = new Guarded(text, 0, text.length(), false);
        CharSequence ranged = new Guarded(buffer, from, to, false);
        boolean admitted = whole.reason == null;
        assertEquals(admitted, Uuids.tryParse(alone).isPresent());
        assertEquals(admitted, Uuids.isValid(alone));
        assertEquals(admitted, Uuids.tryParse(ranged, from, to).isPresent());
        assertEquals(admitted, Uuids.isValid(ranged, from, to));
        UuidParser ietf = Uuids.parser().variants(UuidVariant.IETF).build();
        boolean ietfAdmits = admitted && Uuids.variant((UUID) whole.value) == UuidVariant.IETF;
        assertEquals(ietfAdmits, ietf.tryParse(alone).isPresent());
        assertEquals(ietfAdmits, ietf.isValid(alone));
        assertEquals(ietfAdmits, ietf.tryParse(ranged, from, to).isPresent());
        assertEquals(ietfAdmits, ietf.isValid(ranged, from, to));
        if (admitted) {
            assertEquals(whole.value, UuidParser.ANY.parse(alone));
            assertEquals(whole.value, UuidParser.ANY.parse(ranged, from, to));
            if (ietfAdmits) {
                assertEquals(whole.value, ietf.parse(ranged, from, to));
            } else {
                assertThrows(UuidConstraintException.class, () -> ietf.parse(ranged, from, to));
            }
        }
    }

    /**
     * The forms that take a caller's functions read by index within the range and copy nothing, whatever the
     * outcome, and hand each function the caller's own sequence and range.
     */
    @ParameterizedTest
    @MethodSource("textsAndPadding")
    void theFunctionFormsReadInPlaceAndPassTheCallersSequenceAndRange(String text, String before, String after) {
        Outcome whole = outcome(() -> Uuids.parse(text));
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        UuidParser ietf = Uuids.parser().variants(UuidVariant.IETF).build();
        for (UuidParser parser : List.of(UuidParser.ANY, ietf)) {
            Guarded alone = new Guarded(text, 0, text.length(), false);
            Guarded ranged = new Guarded(buffer, from, to, false);
            String expected = verdict(parser, text);
            assertEquals(expected, parser.parse(alone, new Checking(alone, 0, text.length()),
                    new Checking(alone, 0, text.length())));
            assertEquals(expected, parser.parse(ranged, from, to, new Checking(ranged, from, to),
                    new Checking(ranged, from, to)));
            Checking bound = new Checking(ranged, from, to);
            assertEquals(expected, parser.reader(bound, bound).read(ranged, from, to));
            if (parser == UuidParser.ANY) {
                assertEquals(expected, Uuids.parse(ranged, from, to, new Checking(ranged, from, to),
                        new Checking(ranged, from, to)));
                assertEquals(whole.reason == null ? "value" : "syntax " + whole.reason, expected);
            }
        }
    }

    /** What {@link Checking} answers for {@code text}, from the throwing form. */
    private static String verdict(UuidParser parser, String text) {
        try {
            parser.parse(text);
            return "value";
        } catch (UuidSyntaxException e) {
            return "syntax " + e.reason();
        } catch (UuidConstraintException e) {
            return "constraint " + e.constraint();
        }
    }

    /** Both functions, failing the test unless given the sequence and range the parse was given. */
    private record Checking(CharSequence expected, int from, int to) implements UuidValue<String>,
            UuidRefusal<String> {

        @Override
        public String of(long most, long least) {
            return "value";
        }

        @Override
        public String syntax(CharSequence text, int from, int to, UuidSyntaxException.Reason reason, int index) {
            check(text, from, to);
            return "syntax " + reason;
        }

        @Override
        public String constraint(CharSequence text, int from, int to, UuidConstraintException.Constraint constraint,
                long most, long least) {
            check(text, from, to);
            return "constraint " + constraint;
        }

        private void check(CharSequence text, int from, int to) {
            if (text != expected || from != this.from || to != this.to) {
                throw new AssertionError("given another sequence or range: [" + from + ", " + to + ")");
            }
        }
    }

    @Test
    void anEmptyRangeIsRefusedAsTheEmptyTextAtItsPlaceInTheBuffer() {
        for (int at = 0; at <= 3; at++) {
            int from = at;
            assertEquals(outcome(() -> Uuids.parse("")).shifted(from), outcome(() -> Uuids.parse("abc", from, from)));
        }
    }

    @Test
    void aRangeOutsideTheTextIsRefusedAtEntry() {
        String text = ACCEPTED.get(0);
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.parse(text, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.parse(text, 0, text.length() + 1));
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.parse(text, -1, 35));
        assertEquals("text", assertThrows(NullPointerException.class, () -> Uuids.parse((CharSequence) null, 0, 0))
                .getMessage());
    }

    private static Outcome outcome(Supplier<Object> parse) {
        try {
            return new Outcome(parse.get(), null, -1, null);
        } catch (UuidSyntaxException e) {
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
