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
package io.ltr8.jsonpointer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every row of RFC 6901 §5's and §6's tables, as the tokens each pointer names: what a document holds at them is
 * evaluation, which this library does not do. §5's strings are written here as Java strings, whose escaping stands
 * in for JSON's.
 */
class Rfc6901ExamplesTest {

    record Row(String written, List<String> tokens) {
        @Override
        public String toString() {
            return "\"" + written + "\"";
        }
    }

    static List<Row> section5() {
        return List.of(
                new Row("", List.of()),
                new Row("/foo", List.of("foo")),
                new Row("/foo/0", List.of("foo", "0")),
                new Row("/", List.of("")),
                new Row("/a~1b", List.of("a/b")),
                new Row("/c%d", List.of("c%d")),
                new Row("/e^f", List.of("e^f")),
                new Row("/g|h", List.of("g|h")),
                new Row("/i\\j", List.of("i\\j")),
                new Row("/k\"l", List.of("k\"l")),
                new Row("/ ", List.of(" ")),
                new Row("/m~0n", List.of("m~n")));
    }

    /** §6's rows without the {@code #}, which separates the fragment from the rest of a URI and is not part of it. */
    static List<Row> section6() {
        return List.of(
                new Row("", List.of()),
                new Row("/foo", List.of("foo")),
                new Row("/foo/0", List.of("foo", "0")),
                new Row("/", List.of("")),
                new Row("/a~1b", List.of("a/b")),
                new Row("/c%25d", List.of("c%d")),
                new Row("/e%5Ef", List.of("e^f")),
                new Row("/g%7Ch", List.of("g|h")),
                new Row("/i%5Cj", List.of("i\\j")),
                new Row("/k%22l", List.of("k\"l")),
                new Row("/%20", List.of(" ")),
                new Row("/m~0n", List.of("m~n")));
    }

    @ParameterizedTest
    @MethodSource("section5")
    void theTextReadsToTheTokensAndIsWrittenBackTheSame(Row row) {
        JsonPointer pointer = JsonPointer.parse(row.written());
        assertEquals(row.tokens(), pointer.tokens());
        assertEquals(JsonPointer.of(row.tokens()), pointer);
        assertEquals(row.written(), JsonPointer.of(row.tokens()).text());
        byte[] utf8 = row.written().getBytes(StandardCharsets.UTF_8);
        assertEquals(pointer, JsonPointer.parse(utf8, 0, utf8.length));
    }

    @ParameterizedTest
    @MethodSource("section6")
    void theFragmentReadsToTheTokensAndIsWrittenBackTheSame(Row row) {
        JsonPointer pointer = JsonPointer.parseFragment(row.written());
        assertEquals(row.tokens(), pointer.tokens());
        assertEquals(row.written(), JsonPointer.of(row.tokens()).fragment());
        byte[] ascii = row.written().getBytes(StandardCharsets.US_ASCII);
        assertEquals(pointer, JsonPointer.parseFragment(ascii, 0, ascii.length));
    }

    @ParameterizedTest
    @MethodSource("section5")
    void eachRowOfTheTwoTablesNamesTheSameTokens(Row row) {
        Row fragment = section6().get(section5().indexOf(row));
        assertEquals(JsonPointer.parse(row.written()), JsonPointer.parseFragment(fragment.written()));
    }
}
