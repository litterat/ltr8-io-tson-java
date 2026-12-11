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

import io.ltr8.uuid.UuidConstraintException.Constraint;
import io.ltr8.uuid.UuidSyntaxException.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * The parse whose caller supplies the value function and the refusal function, per call and bound once: with
 * {@code UUID::new} and {@link UuidRefusal#throwing()} it is {@code parse} exactly, each function receives what the
 * library's exception carries, what a function returns is the parse's result, and the forms that state a verdict
 * consult no caller's function.
 */
class CallerFunctionsTest {

    private static final String V1 = "c232ab00-9414-11ec-b3c8-9f6bdeced846";
    private static final String V4 = "919108f7-52d1-4320-9bac-f847db4148a8";
    private static final String V7 = "017f22e2-79b0-7cc3-98c4-dc0c0c07398f";
    private static final String NCS = "919108f7-52d1-4320-1bac-f847db4148a8";
    private static final String NIL = "00000000-0000-0000-0000-000000000000";
    private static final String MAX = "ffffffff-ffff-ffff-ffff-ffffffffffff";

    private static final UuidParser V7_ONLY = Uuids.parser().versions(7).build();

    /** Never called: a parse that calls it fails the test. */
    private static final UuidValue<UUID> NOT_CALLED_VALUE = (most, least) -> {
        throw new AssertionError("value function called");
    };
    private static final UuidRefusal<UUID> NOT_CALLED_REFUSAL = new UuidRefusal<>() {
        @Override
        public UUID syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw new AssertionError("syntax refusal called");
        }

        @Override
        public UUID constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
            throw new AssertionError("constraint refusal called");
        }
    };

    /** What a parse came to, compared whole: the value, or the exception's type, codes, message and UUID. */
    private record Outcome(Object value, Class<?> type, Object code, int index, String message, UUID uuid) {
    }

    /** Every parser of {@link ConfigurableParserTest}, and the one {@link Uuids}' forms stand for. */
    static Stream<Arguments> parsers() {
        return ConfigurableParserTest.verdicts().map(arguments -> arguments(arguments.get()[0], arguments.get()[1]));
    }

    /**
     * The tables' texts, and a fuzz: UUIDs with a character changed, inserted or removed, and texts of no form. Each
     * test loops over them, so that the fuzz is not counted as hundreds of tests.
     */
    private static final List<String> TEXTS = texts();

    private static List<String> texts() {
        List<String> texts = new ArrayList<>();
        ConfigurableParserTest.texts().forEach(texts::add);
        Random random = new Random(1268);
        String alphabet = "0123456789abcdefABCDEFg-_ {}١１𝟏";
        for (int i = 0; i < 400; i++) {
            StringBuilder text = new StringBuilder(new UUID(random.nextLong(), random.nextLong()).toString());
            int at = random.nextInt(text.length());
            char c = alphabet.charAt(random.nextInt(alphabet.length()));
            switch (random.nextInt(4)) {
                case 0 -> text.setCharAt(at, c);
                case 1 -> text.insert(at, c);
                case 2 -> text.deleteCharAt(at);
                default -> {
                }
            }
            texts.add(text.toString());
        }
        for (int i = 0; i < 100; i++) {
            StringBuilder text = new StringBuilder();
            for (int n = random.nextInt(40); n > 0; n--) {
                text.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            texts.add(text.toString());
        }
        return List.copyOf(texts);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    void withTheConstructorAndTheThrowingRefusalItIsParse(String written, UuidParser parser) {
        UuidReader<UUID> reader = parser.reader(UUID::new, UuidRefusal.throwing());
        for (String text : TEXTS) {
            String buffer = "{" + text + "}";
            int to = text.length() + 1;
            Outcome expected = outcome(() -> parser.parse(text));
            assertEquals(expected, outcome(() -> parser.parse(text, UUID::new, UuidRefusal.throwing())), text);
            assertEquals(expected, outcome(() -> reader.read(text)), text);
            Outcome ranged = outcome(() -> parser.parse(buffer, 1, to));
            assertEquals(ranged, outcome(() -> parser.parse(buffer, 1, to, UUID::new, UuidRefusal.throwing())), text);
            assertEquals(ranged, outcome(() -> reader.read(buffer, 1, to)), text);
            if (parser == UuidParser.ANY) {
                assertEquals(expected, outcome(() -> Uuids.parse(text, UUID::new, UuidRefusal.throwing())), text);
                assertEquals(ranged, outcome(() -> Uuids.parse(buffer, 1, to, UUID::new, UuidRefusal.throwing())),
                        text);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    void eachFunctionReceivesWhatTheExceptionCarries(String written, UuidParser parser) {
        for (String text : TEXTS) {
            String buffer = "{" + text + "}";
            int to = text.length() + 1;
            Recording recording = new Recording();
            Object answered = parser.parse(buffer, 1, to, recording, recording);
            try {
                UUID parsed = parser.parse(buffer, 1, to);
                assertEquals(List.of("value " + parsed.getMostSignificantBits() + " "
                        + parsed.getLeastSignificantBits()), recording.calls, text);
                assertSame(Recording.VALUE, answered, text);
            } catch (UuidSyntaxException e) {
                assertEquals(List.of("syntax 1 " + to + " " + e.reason() + " " + e.index()), recording.calls, text);
                assertSame(Recording.SYNTAX, answered, text);
            } catch (UuidConstraintException e) {
                assertEquals(List.of("constraint 1 " + to + " " + e.constraint() + " "
                        + e.uuid().getMostSignificantBits() + " " + e.uuid().getLeastSignificantBits()),
                        recording.calls, text);
                assertSame(Recording.CONSTRAINT, answered, text);
            }
            assertTrue(recording.texts.stream().allMatch(seen -> seen == buffer), "the caller's own sequence");
        }
    }

    @Test
    void aConstraintRefusalMayAcceptTheValue() {
        UuidRefusal<UUID> accepting = new UuidRefusal<>() {
            @Override
            public UUID syntax(CharSequence text, int from, int to, Reason reason, int index) {
                throw new AssertionError(reason);
            }

            @Override
            public UUID constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
                return new UUID(most, least);
            }
        };
        assertEquals(Uuids.parse(V4), V7_ONLY.parse(V4, UUID::new, accepting));
        assertEquals(Uuids.parse(NCS), V7_ONLY.reader(UUID::new, accepting).read(NCS));
    }

    @Test
    void aRefusalsReturnIsTheResultAndIsNotJudged() {
        UuidRefusal<UUID> replacing = new Sentinel<>(Uuids.NIL);
        assertSame(Uuids.NIL, V7_ONLY.parse(V4, UUID::new, replacing));
        assertSame(Uuids.NIL, V7_ONLY.parse("not a uuid", UUID::new, replacing));
        assertSame(Uuids.NIL, Uuids.parse("not a uuid", UUID::new, replacing));
        UuidRefusal<UUID> nothing = new Sentinel<>(null);
        assertNull(V7_ONLY.parse(V4, UUID::new, nothing));
        assertNull(V7_ONLY.reader(UUID::new, nothing).read("{" + V7 + "}"));
        assertEquals(Optional.of(Constraint.VERSIONS), V7_ONLY.violation(Uuids.NIL), "what was returned was refused");
    }

    @Test
    void aValueFunctionMayReturnAnInstanceItHolds() {
        UuidValue<UUID> interned = (most, least) -> most == 0 && least == 0 ? Uuids.NIL
                : most == -1 && least == -1 ? Uuids.MAX : new UUID(most, least);
        assertSame(Uuids.NIL, Uuids.parse(NIL, interned, UuidRefusal.throwing()));
        assertSame(Uuids.MAX, UuidParser.ANY.parse(MAX.toUpperCase(), interned, UuidRefusal.throwing()));
        assertSame(Uuids.MAX, UuidParser.ANY.reader(interned, UuidRefusal.throwing()).read("<" + MAX + ">", 1, 37));
        assertEquals(Uuids.parse(V4), Uuids.parse(V4, interned, UuidRefusal.throwing()));
        UuidValue<String> named = (most, least) -> most == 0 && least == 0 ? "nil" : "other";
        assertSame("nil", Uuids.parse(NIL, named, new Sentinel<>("refused")));
        assertSame("refused", Uuids.parse("nil", named, new Sentinel<>("refused")));
    }

    @Test
    void theValueFunctionIsNotCalledWhereAConstraintRefuses() {
        assertSame(Uuids.MAX, V7_ONLY.parse(V4, NOT_CALLED_VALUE, new Sentinel<>(Uuids.MAX)));
        assertSame(Uuids.MAX, V7_ONLY.parse(V1, NOT_CALLED_VALUE, new Sentinel<>(Uuids.MAX)));
        assertSame(Uuids.MAX, V7_ONLY.reader(NOT_CALLED_VALUE, new Sentinel<>(Uuids.MAX)).read(NCS));
        assertThrows(UuidConstraintException.class, () -> V7_ONLY.parse(V4, NOT_CALLED_VALUE, UuidRefusal.throwing()));
    }

    /** Binding functions leaves the parser as it was: its verdicts never reach a caller's function. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    void theFormsThatStateAVerdictConsultNoCallersFunction(String written, UuidParser parser) {
        List<Optional<UUID>> before = TEXTS.stream().map(parser::tryParse).toList();
        UuidReader<UUID> reader = parser.reader(NOT_CALLED_VALUE, NOT_CALLED_REFUSAL);
        assertSame(parser, reader.parser());
        for (int i = 0; i < TEXTS.size(); i++) {
            String text = TEXTS.get(i);
            String buffer = "{" + text + "}";
            Optional<UUID> admitted = before.get(i);
            assertEquals(admitted, reader.parser().tryParse(text), text);
            assertEquals(admitted.isPresent(), reader.parser().isValid(text), text);
            assertEquals(admitted.isPresent(), reader.parser().isValid(buffer, 1, text.length() + 1), text);
            assertEquals(admitted, reader.parser().tryParse(buffer, 1, text.length() + 1), text);
            if (Uuids.isValid(text)) {
                assertEquals(admitted.isEmpty(), reader.parser().violation(Uuids.parse(text)).isPresent(), text);
            }
        }
    }

    @Test
    void aReaderIsImmutableByConstruction() {
        assertTrue(Modifier.isFinal(UuidReader.class.getModifiers()));
        for (Field field : UuidReader.class.getDeclaredFields()) {
            assertTrue(Modifier.isFinal(field.getModifiers()) && Modifier.isPrivate(field.getModifiers()),
                    field::toString);
        }
    }

    @Test
    void aRefusalOfTextAloneIsALambdaAndItsConstraintRefusalThrowsAsThrowingDoes() {
        UuidRefusal<UUID> nil = (text, from, to, reason, index) -> Uuids.NIL;
        assertSame(Uuids.NIL, Uuids.parse("not a uuid", UUID::new, nil));
        assertSame(Uuids.NIL, UuidParser.ANY.reader(UUID::new, nil).read(V4 + "0"));
        for (String text : List.of(V4, NCS)) {
            UuidConstraintException expected = assertThrows(UuidConstraintException.class, () -> V7_ONLY.parse(text));
            UuidConstraintException thrown = assertThrows(UuidConstraintException.class,
                    () -> V7_ONLY.parse(text, UUID::new, nil));
            assertEquals(expected.constraint() + " " + expected.uuid() + " " + expected.getMessage(),
                    thrown.constraint() + " " + thrown.uuid() + " " + thrown.getMessage());
        }
    }

    @Test
    void aNullFunctionIsRefusedWhenItIsBoundAndNotAtTheFirstRead() {
        UuidRefusal<UUID> throwing = UuidRefusal.throwing();
        assertEquals("value", assertThrows(NullPointerException.class,
                () -> V7_ONLY.reader(null, throwing)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> V7_ONLY.reader(UUID::new, null)).getMessage());
        UuidReader<UUID> reader = V7_ONLY.reader(UUID::new, throwing);
        assertEquals("text", assertThrows(NullPointerException.class, () -> reader.read(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> reader.read((CharSequence) null, 0, 0)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> reader.read((byte[]) null, 0, 0)).getMessage());
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(V7, 3, 2));
    }

    @Test
    void aNullArgumentIsRefusedPerCallWhateverTheText() {
        UuidRefusal<UUID> throwing = UuidRefusal.throwing();
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> Uuids.parse(null, UUID::new, throwing)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> V7_ONLY.parse((CharSequence) null, 0, 0, null, null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> V7_ONLY.parse((byte[]) null, 0, 0, null, null)).getMessage());
        assertEquals("value", assertThrows(NullPointerException.class,
                () -> Uuids.parse(V7, null, throwing)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> V7_ONLY.parse(V7, 0, 36, UUID::new, null)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> Uuids.parse("not a uuid", UUID::new, null)).getMessage());
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.parse(V7, -1, 36, UUID::new, throwing));
    }

    @Test
    void theThrowingRefusalIsOneInstanceForEveryValue() {
        UuidRefusal<UUID> uuids = UuidRefusal.throwing();
        UuidRefusal<String> strings = UuidRefusal.throwing();
        assertSame(uuids, strings);
        UuidSyntaxException e = assertThrows(UuidSyntaxException.class,
                () -> Uuids.parse("1-2-3-4-5", (most, least) -> "a", strings));
        assertEquals(Reason.DIGIT + " 1", e.reason() + " " + e.index());
    }

    private static Outcome outcome(Supplier<Object> parse) {
        try {
            return new Outcome(parse.get(), null, null, 0, null, null);
        } catch (UuidSyntaxException e) {
            return new Outcome(null, e.getClass(), e.reason(), e.index(), e.getMessage(), null);
        } catch (UuidConstraintException e) {
            return new Outcome(null, e.getClass(), e.constraint(), 0, e.getMessage(), e.uuid());
        }
    }

    /** A refusal that answers every refusal with the one value it holds. */
    private record Sentinel<T>(T answer) implements UuidRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
            return answer;
        }
    }

    /** Both functions, recording each call's arguments and answering with a marker of which was called. */
    private static final class Recording implements UuidValue<Object>, UuidRefusal<Object> {

        static final Object VALUE = new Object();
        static final Object SYNTAX = new Object();
        static final Object CONSTRAINT = new Object();

        final List<String> calls = new ArrayList<>();
        final List<CharSequence> texts = new ArrayList<>();

        @Override
        public Object of(long most, long least) {
            calls.add("value " + most + " " + least);
            return VALUE;
        }

        @Override
        public Object syntax(CharSequence text, int from, int to, Reason reason, int index) {
            texts.add(text);
            calls.add("syntax " + from + " " + to + " " + reason + " " + index);
            return SYNTAX;
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
            texts.add(text);
            calls.add("constraint " + from + " " + to + " " + constraint + " " + most + " " + least);
            return CONSTRAINT;
        }
    }
}
