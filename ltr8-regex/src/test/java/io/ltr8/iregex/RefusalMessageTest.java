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
package io.ltr8.iregex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link IRegexSyntaxException#getMessage()} and {@link IRegexSyntaxException#description()} can be logged whatever
 * the pattern: what they quote of it cannot break a line, and the message is of bounded length, while
 * {@link IRegexSyntaxException#pattern()} is the pattern whole.
 */
class RefusalMessageTest {

    static Stream<Arguments> messages() {
        return Stream.of(
                arguments("ok\n[INFO] forged log line\n\\d",
                        "'\\d' is not a valid I-Regexp escape (at position 26 in"
                                + " \"ok\\u000A[INFO] forged log line\\u000A\\d\")"),
                // RFC 9485's character ranges exclude the surrogates, so a lone one is no character of a pattern.
                arguments("\uD800",
                        "unexpected '\\uD800' where an atom was expected (at position 0 in \"\\uD800\")"),
                arguments("a\uDC00",
                        "unexpected '\\uDC00' where an atom was expected (at position 1 in \"a\\uDC00\")"),
                arguments("[\uD800]",
                        "'\\uD800' is not valid inside a character class (at position 1 in \"[\\uD800]\")"),
                arguments("\\\u2028",
                        "'\\\\u2028' is not a valid I-Regexp escape (at position 0 in \"\\\\u2028\")"),
                arguments("[\\t-\u0001]",
                        "character range '\\u0009-\\u0001' is out of order (at position 1 in \"[\\t-\\u0001]\")"),
                arguments("\\p{L\r}",
                        "'\\p{L\\u000D}' is not a valid I-Regexp Unicode category (at position 0 in \"\\p{L\\u000D}\")"),
                arguments("\\p{" + "X".repeat(1000) + "}",
                        "'\\p{" + "X".repeat(16) + "...}' is not a valid I-Regexp Unicode category (at position 0 in"
                                + " \"\\p{" + "X".repeat(61) + "...\")"),
                // Printable characters outside ASCII are shown as they are.
                arguments("\u00E9\u00A0\uD83D\uDE00\\d",
                        "'\\d' is not a valid I-Regexp escape (at position 3 in \"\u00E9\u00A0\uD83D\uDE00\\d\")"));
    }

    @ParameterizedTest
    @MethodSource("messages")
    void quotesThePatternShownSafely(String pattern, String message) {
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
        assertEquals(message, e.getMessage());
        assertSame(pattern, e.pattern());
    }

    /** Each code point that can end or forge a line of a log, in a pattern and in a description. */
    @ParameterizedTest
    @ValueSource(ints = {0x00, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x1B, 0x1F, 0x7F, 0x80, 0x85, 0x9F, 0x2028, 0x2029})
    void showsEachCharacterThatCanBreakALineAsItsEscape(int codePoint) {
        String c = Character.toString(codePoint);
        String shown = String.format("\\u%04X", codePoint);
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(c + "\\" + c));
        assertEquals("'\\" + shown + "' is not a valid I-Regexp escape", e.description());
        assertEquals(e.description() + " (at position 1 in \"" + shown + "\\" + shown + "\")", e.getMessage());
        assertFalse(e.getMessage().contains(c));
    }

    static Stream<Arguments> longPatterns() {
        String smile = "\uD83D\uDE00";
        return Stream.of(
                arguments("a".repeat(62) + "\\d", 62, "a".repeat(62) + "\\d"),
                arguments("a".repeat(63) + "\\d", 63, "..." + "a".repeat(62) + "\\d"),
                arguments("\\d" + "b".repeat(100), 0, "\\d" + "b".repeat(62) + "..."),
                arguments("a".repeat(100) + "\\d" + "b".repeat(100), 100,
                        "..." + "a".repeat(32) + "\\d" + "b".repeat(30) + "..."),
                arguments(smile.repeat(100) + "\\d", 100, "..." + smile.repeat(62) + "\\d"),
                arguments("a".repeat(1_000_000) + "\\d", 1_000_000, "..." + "a".repeat(62) + "\\d"));
    }

    /** A pattern longer than 64 code points is shown as 64 about the position, a cut end marked. */
    @ParameterizedTest
    @MethodSource("longPatterns")
    void showsALongPatternAboutThePosition(String pattern, int position, String shown) {
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
        assertEquals(position, e.position());
        assertEquals("'\\d' is not a valid I-Regexp escape (at position " + position + " in \"" + shown + "\")",
                e.getMessage());
        assertSame(pattern, e.pattern());
    }

    @Test
    void showsTheEndOfALongPatternRefusedForItsLength() {
        String pattern = "x".repeat(70) + "a{200000}";
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
        assertEquals("pattern expands to too many states to compile (at position 71 in \"..."
                + "x".repeat(55) + "a{200000}\")", e.getMessage());
    }
}
