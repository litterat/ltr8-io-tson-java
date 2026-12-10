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
package io.ltr8.internet;

import io.ltr8.internet.Idna.Violation;
import io.ltr8.internet.Idna.Violation.Rule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one rule for invalid input, over every public method of {@link Idna} and {@link Violation}'s constructor:
 * input that is data never throws, and where a rule cannot hold, the answer is the refusing one; a caller's error
 * throws at once. Characters beyond ASCII are escapes.
 */
class IdnaInvalidInputTest {

    private static final int[] NO_CODE_POINTS = {Integer.MIN_VALUE, -1, Character.MAX_CODE_POINT + 1,
            Integer.MAX_VALUE};

    private static Arguments call(String method, Executable call) {
        return Arguments.of(method, call);
    }

    static Stream<Arguments> nullArguments() {
        return Stream.of(
                call("Idna.permitted", () -> Idna.permitted(null, 0)),
                call("Idna.characterViolation", () -> Idna.characterViolation(null)),
                call("Idna.hasRightToLeft", () -> Idna.hasRightToLeft(null)),
                call("Idna.bidiViolation", () -> Idna.bidiViolation(null)),
                call("Idna.encodePunycode", () -> Idna.encodePunycode(null)),
                call("Idna.decodePunycode", () -> Idna.decodePunycode(null)),
                call("Idna.Violation, rule", () -> new Violation(null, -1, -1, "refused")),
                call("Idna.Violation, message", () -> new Violation(Rule.BIDI_RULE_1, -1, -1, null)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullArguments")
    void nullIsANullPointerException(String method, Executable call) {
        assertThrows(NullPointerException.class, call);
    }

    /** {@code UNASSIGNED} would say a later version may assign it, which no version can. */
    @Test
    void anIntThatIsNoCodePointIsDisallowedInALabel() {
        for (int cp : NO_CODE_POINTS) {
            assertEquals(Idna.Property.DISALLOWED, Idna.property(cp), Integer.toString(cp));
        }
    }

    @Test
    void emptyTextHasAnAnswer() {
        assertEquals(Optional.empty(), Idna.characterViolation(""));
        assertFalse(Idna.hasRightToLeft(""));
        assertEquals(Optional.of(""), Idna.encodePunycode(""));
        assertEquals(Optional.of(""), Idna.decodePunycode(""));
    }

    /** Rule 1 is about the first character, which an empty label lacks, so the refusal points at nothing. */
    @Test
    void anEmptyLabelBreaksBidiRuleOneWithNoPlace() {
        Violation violation = Idna.bidiViolation("").orElseThrow();
        assertEquals(List.of(Rule.BIDI_RULE_1, -1, -1),
                List.of(violation.rule(), violation.index(), violation.codePoint()));
        assertTrue(violation.message().contains("RFC 5893 \u00A72 rule 1"), violation.message());
    }

    static Stream<Arguments> indicesOutOfBounds() {
        String text = "a\u200Cb";
        Stream<Arguments> indices = Stream.of(-1, text.length(), Integer.MIN_VALUE, Integer.MAX_VALUE)
                .map(index -> call("Idna.permitted at " + index, () -> Idna.permitted(text, index)));
        return Stream.concat(indices, Stream.of(call("Idna.permitted on an empty label", () -> Idna.permitted("", 0))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("indicesOutOfBounds")
    void anIndexOutOfBoundsIsAnIndexOutOfBoundsException(String method, Executable call) {
        assertThrows(IndexOutOfBoundsException.class, call);
    }

    /** The low half of a surrogate pair is at no code point; read alone, it is a surrogate, which is DISALLOWED. */
    @Test
    void aLabelIndexInsideASurrogatePairAnswersFalse() {
        assertTrue(Idna.permitted("a\uD83D\uDE00", 0));
        assertFalse(Idna.permitted("a\uD83D\uDE00", 2));
        assertFalse(Idna.permitted("\u00E9\uD800\uDF80", 2));
    }

    /**
     * Each text is not in NFC -- a decomposed letter, marks out of canonical order, conjoining jamo, a lone
     * surrogate -- with a joiner or a contextual code point in it. The answer is unspecified; it is no exception.
     */
    @Test
    void textNotInNfcGetsAnAnswerAndNoException() {
        List<String> texts = List.of("e\u0301\u200Cx", "a\u0301\u0316\u200D", "\u1100\u1161\u200C\u1100\u1161",
                "\u0915\u094D\u200C\u0937\u0301\u0316", "l\u0301\u00B7l", "\u0375\u03B1\u0301", "\uDC00\u200C\uD800",
                "\u30FB\u0301\u30A2", "\u0660\u06F0\u0301", "\u200C", "\u200D\u0301");
        for (String text : texts) {
            for (int i = 0; i < text.length(); i++) {
                int index = i;
                assertDoesNotThrow(() -> Idna.permitted(text, index));
            }
            assertDoesNotThrow(() -> Idna.characterViolation(text));
            assertDoesNotThrow(() -> Idna.bidiViolation(text));
        }
    }
}
