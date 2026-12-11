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

import static io.ltr8.jsonpointer.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a pointer allocates: on success, beyond the {@link JsonPointer} it returns, its array and its
 * tokens; on a refusal, by the throwing form and by the forms that do not throw. The README's tables state these
 * figures, and this test holds each.
 *
 * <p>The value is built directly by the constructor over fresh copies of the same tokens, and with the same text
 * held, so what is left is what the parse allocates and drops.
 */
class JsonPointerParseAllocationTest {

    private static final String TEXT = "/foo/0";
    private static final String IN_BUFFER = "ref=/foo/0;";
    private static final int FROM = 4;
    private static final int TO = 10;
    private static final StringBuilder BUILDER = new StringBuilder(TEXT);
    private static final byte[] OCTETS = IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final String ESCAPED = "/a~1b/0";
    private static final String REFUSED = "/foo/~2";
    private static final String REFUSED_IN_BUFFER = "ref=/foo/~2;";
    private static final byte[] REFUSED_OCTETS = REFUSED_IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final int REFUSED_TO = 11;
    private static final String ENCODED = "/c%25d/0";
    private static final String FRAGMENT_REFUSED = "/foo/%2";

    private static final byte[] FOO = {'f', 'o', 'o'};
    private static final byte[] ZERO = {'0'};
    private static final byte[] A_B = {'a', '/', 'b'};
    private static final byte[] C_D = {'c', '%', 'd'};

    /** A value function that captures nothing and returns the value it is given, and a refusal returning one held. */
    private static final Object HELD = new Object();
    private static final JsonPointerValue<Object> SAME = (value, token, from, to) -> value;
    private static final JsonPointerRefusal<Object> SENTINEL = (text, from, to, reason, index) -> HELD;
    private static final JsonPointerReader<Object> READER = JsonPointer.reader(SAME, SENTINEL);
    private static final JsonPointerReader<Object> FRAGMENT_READER = JsonPointer.fragmentReader(SAME, SENTINEL);

    private static final JsonPointer POINTER = JsonPointer.parse(TEXT);
    private static final JsonPointer UNHELD = JsonPointer.of("foo", "a/b", "é");
    private static final byte[] WRITTEN = new byte[64];
    private static final StringBuilder WRITTEN_BUILDER = new StringBuilder(64);

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    private static String fresh(byte[] latin1) {
        return new String(latin1, 0, latin1.length, StandardCharsets.ISO_8859_1);
    }

    private static Runnable value(byte[] first, byte[] second, String text) {
        return () -> sink = new JsonPointer(new String[] {fresh(first), fresh(second)}, text);
    }

    @Test
    void text() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("JSON Pointer, the text");
        Runnable held = value(FOO, ZERO, TEXT);
        Runnable unheld = value(FOO, ZERO, null);
        ledger.noneBeyond("JsonPointer.parse \"" + TEXT + "\"", () -> sink = JsonPointer.parse(TEXT), held);
        ledger.noneBeyond("JsonPointer.parse ranged", () -> sink = JsonPointer.parse(IN_BUFFER, FROM, TO), unheld);
        ledger.noneBeyond("JsonPointer.parse StringBuilder", () -> sink = JsonPointer.parse(BUILDER), unheld);
        ledger.beyondAtMost("JsonPointer.tryParse", () -> sink = JsonPointer.tryParse(TEXT), held, 20);
        ledger.beyondAtMost("JsonPointer.tryParse ranged", () -> sink = JsonPointer.tryParse(IN_BUFFER, FROM, TO),
                unheld, 20);
        ledger.none("JsonPointer.isValid", () -> sink = JsonPointer.isValid(TEXT));
        ledger.none("JsonPointer.isValid ranged", () -> sink = JsonPointer.isValid(IN_BUFFER, FROM, TO));
        ledger.beyondAtMost("JsonPointer.parse \"" + ESCAPED + "\"", () -> sink = JsonPointer.parse(ESCAPED),
                value(A_B, ZERO, ESCAPED), 60);
        ledger.throwsAtMost("JsonPointer.parse refused \"" + REFUSED + "\"", JsonPointerSyntaxException.class,
                () -> sink = JsonPointer.parse(REFUSED), 3820);
        ledger.none("JsonPointer.tryParse refused", () -> sink = JsonPointer.tryParse(REFUSED));
        ledger.none("JsonPointer.isValid refused", () -> sink = JsonPointer.isValid(REFUSED));
        ledger.none("the empty pointer", () -> sink = JsonPointer.parse(""));
    }

    @Test
    void octets() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("JSON Pointer, the text in octets");
        Runnable unheld = value(FOO, ZERO, null);
        ledger.noneBeyond("JsonPointer.parse byte[]", () -> sink = JsonPointer.parse(OCTETS, FROM, TO), unheld);
        ledger.beyondAtMost("JsonPointer.tryParse byte[]", () -> sink = JsonPointer.tryParse(OCTETS, FROM, TO),
                unheld, 20);
        ledger.none("JsonPointer.isValid byte[]", () -> sink = JsonPointer.isValid(OCTETS, FROM, TO));
        ledger.throwsAtMost("JsonPointer.parse byte[] refused", JsonPointerSyntaxException.class,
                () -> sink = JsonPointer.parse(REFUSED_OCTETS, FROM, REFUSED_TO), 3840);
        ledger.none("JsonPointer.tryParse byte[] refused",
                () -> sink = JsonPointer.tryParse(REFUSED_OCTETS, FROM, REFUSED_TO));
        ledger.none("JsonPointer.isValid byte[] refused",
                () -> sink = JsonPointer.isValid(REFUSED_OCTETS, FROM, REFUSED_TO));
    }

    @Test
    void fragment() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("JSON Pointer, the fragment");
        Runnable unheld = value(FOO, ZERO, null);
        ledger.noneBeyond("JsonPointer.parseFragment \"" + TEXT + "\"", () -> sink = JsonPointer.parseFragment(TEXT),
                unheld);
        ledger.noneBeyond("JsonPointer.parseFragment byte[]",
                () -> sink = JsonPointer.parseFragment(OCTETS, FROM, TO), unheld);
        ledger.beyondAtMost("JsonPointer.tryParseFragment", () -> sink = JsonPointer.tryParseFragment(TEXT), unheld,
                20);
        ledger.none("JsonPointer.isValidFragment", () -> sink = JsonPointer.isValidFragment(TEXT));
        ledger.none("JsonPointer.isValidFragment byte[]", () -> sink = JsonPointer.isValidFragment(OCTETS, FROM, TO));
        ledger.beyondAtMost("JsonPointer.parseFragment \"" + ENCODED + "\"",
                () -> sink = JsonPointer.parseFragment(ENCODED), value(C_D, ZERO, null), 30);
        ledger.throwsAtMost("JsonPointer.parseFragment refused \"" + FRAGMENT_REFUSED + "\"",
                JsonPointerSyntaxException.class, () -> sink = JsonPointer.parseFragment(FRAGMENT_REFUSED), 3840);
        ledger.none("JsonPointer.tryParseFragment refused",
                () -> sink = JsonPointer.tryParseFragment(FRAGMENT_REFUSED));
        ledger.none("JsonPointer.isValidFragment refused", () -> sink = JsonPointer.isValidFragment(FRAGMENT_REFUSED));
    }

    /**
     * With functions that capture nothing and return what they hold, a parse of tokens handed in place allocates
     * nothing over a {@link CharSequence}, and over octets the one view it hands them in.
     */
    @Test
    void callerFunctions() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("JSON Pointer, the caller's functions");
        ledger.none("JsonPointer.parse, a fold", () -> sink = JsonPointer.parse(TEXT, HELD, SAME, SENTINEL));
        ledger.none("JsonPointer.parse ranged, a fold",
                () -> sink = JsonPointer.parse(IN_BUFFER, FROM, TO, HELD, SAME, SENTINEL));
        ledger.none("JsonPointer.parse StringBuilder, a fold",
                () -> sink = JsonPointer.parse(BUILDER, HELD, SAME, SENTINEL));
        ledger.none("bound reader .read, a fold", () -> sink = READER.read(TEXT, HELD));
        ledger.none("JsonPointer.parseFragment, a fold",
                () -> sink = JsonPointer.parseFragment(TEXT, HELD, SAME, SENTINEL));
        ledger.none("bound fragment reader .read, a fold", () -> sink = FRAGMENT_READER.read(TEXT, HELD));
        ledger.atMost("JsonPointer.parse byte[], a fold",
                () -> sink = JsonPointer.parse(OCTETS, FROM, TO, HELD, SAME, SENTINEL), 20);
        ledger.atMost("bound reader .read byte[], a fold", () -> sink = READER.read(OCTETS, FROM, TO, HELD), 20);
        ledger.none("JsonPointer.parse refused, a held sentinel",
                () -> sink = JsonPointer.parse(REFUSED, HELD, SAME, SENTINEL));
        ledger.none("bound reader .read refused, a held sentinel", () -> sink = READER.read(REFUSED, HELD));
        ledger.atMost("JsonPointer.parse byte[] refused, a held sentinel",
                () -> sink = JsonPointer.parse(REFUSED_OCTETS, FROM, REFUSED_TO, HELD, SAME, SENTINEL), 20);
        ledger.throwsAtMost("JsonPointer.parse refused, throwing()", JsonPointerSyntaxException.class,
                () -> sink = JsonPointer.parse(REFUSED, HELD, SAME, JsonPointerRefusal.throwing()), 3820);
    }

    /** What is written into the caller's buffer, and what is read off the value, allocates nothing. */
    @Test
    void writersAndTheValue() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("JSON Pointer, written and read off");
        ledger.none("writeText byte[]", () -> sink = UNHELD.writeText(WRITTEN, 1));
        ledger.none("writeFragment byte[]", () -> sink = UNHELD.writeFragment(WRITTEN, 1));
        ledger.none("writeText StringBuilder with room", () -> {
            WRITTEN_BUILDER.setLength(0);
            UNHELD.writeText(WRITTEN_BUILDER);
        });
        ledger.none("textOctets", () -> sink = UNHELD.textOctets());
        ledger.none("fragmentOctets", () -> sink = UNHELD.fragmentOctets());
        ledger.none("text() held", () -> sink = POINTER.text());
        ledger.none("size, token", () -> sink = POINTER.token(POINTER.size() - 1));
        ledger.none("arrayIndex", () -> sink = JsonPointer.arrayIndex(TEXT, 5, 6) + 0);
    }
}
