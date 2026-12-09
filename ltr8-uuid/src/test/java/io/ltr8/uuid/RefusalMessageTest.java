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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * A refusal's message can be logged whatever the text: it quotes at most the first 40 characters, and shows each
 * character outside printable ASCII, and the quote and backslash, as its escape.
 */
class RefusalMessageTest {

    static Stream<Arguments> messages() {
        return Stream.of(
                arguments("f81d4fae7dec-11d0-a765-00a0c91e6bf6",
                        "expected '-' at index 8 in \"f81d4fae7dec-11d0-a765-00a0c91e6bf6\""),
                arguments("{f81d4fae-7dec-11d0-a765-00a0c91e6bf6}",
                        "expected a hexadecimal digit at index 0 in \"{f81d4fae-7dec-11d0-a765-00a0c91e6bf6}\""),
                arguments("f81d4fae", "expected 36 characters, found 8 in \"f81d4fae\""),
                arguments("", "expected 36 characters, found 0 in \"\""),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6bf6" + "0".repeat(1000),
                        "expected 36 characters, found 1036 in \"f81d4fae-7dec-11d0-a765-00a0c91e6bf60000...\""),
                arguments("x".repeat(40), "expected a hexadecimal digit at index 0 in \"" + "x".repeat(40) + "\""),
                arguments("x".repeat(41), "expected a hexadecimal digit at index 0 in \"" + "x".repeat(40) + "...\""),
                arguments("f81d4fae\n[INFO] forged", "expected '-' at index 8 in \"f81d4fae\\u000A[INFO] forged\""),
                arguments("\u202Ef81d4fae", "expected a hexadecimal digit at index 0 in \"\\u202Ef81d4fae\""),
                arguments("\"\\", "expected a hexadecimal digit at index 0 in \"\\u0022\\u005C\""),
                arguments("\uD835\uDFCF", "expected a hexadecimal digit at index 0 in \"\\uD835\\uDFCF\""));
    }

    @ParameterizedTest
    @MethodSource("messages")
    void theMessageNamesTheFaultAndQuotesTheTextSafely(String text, String message) {
        assertEquals(message, assertThrows(UuidSyntaxException.class, () -> Uuids.parse(text)).getMessage());
    }
}
