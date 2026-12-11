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

import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.CHARACTER;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.ENCODING;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.ESCAPE;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.PERCENT;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The scanner against a recogniser written from RFC 6901's ABNF and RFC 3986's {@code fragment}, sharing no code with
 * it: the JDK's UTF-8 decoder judges octets, a regular expression the fragment's characters, and a descent one
 * production at a time the pointer. Over valid pointers and their single mutations, as a {@code String}, a
 * {@code StringBuilder}, a range of a larger buffer and octets, every form agrees on the verdict, the reason, the
 * index and the tokens.
 */
class OracleFuzzTest {

    private static final int CASES = 20_000;

    /** The tokens of an admitted text, or the reason and index of a refused one. */
    record Verdict(List<String> tokens, Reason reason, int index) {

        static Verdict accepted(List<String> tokens) {
            return new Verdict(tokens, null, -1);
        }

        static Verdict refused(Reason reason, int index) {
            return new Verdict(null, reason, index);
        }
    }

    /** A code point and the index of the first unit or octet it is written in. */
    record CodePoint(int value, int at) {
    }

    // ---- The recogniser ----

    /** {@code json-pointer = *( "/" reference-token )} over code points; {@code start} is the text's first index. */
    static Verdict pointer(List<CodePoint> text, int start) {
        List<String> tokens = new ArrayList<>();
        int p = 0;
        while (p < text.size()) {
            if (text.get(p).value() != '/') {
                return Verdict.refused(START, start);
            }
            p++;
            StringBuilder token = new StringBuilder();
            while (p < text.size() && text.get(p).value() != '/') {
                int c = text.get(p).value();
                if (c == '~') {
                    int next = p + 1 < text.size() ? text.get(p + 1).value() : -1;
                    if (next == '0') {
                        token.append('~');
                    } else if (next == '1') {
                        token.append('/');
                    } else {
                        return Verdict.refused(ESCAPE, text.get(p).at());
                    }
                    p += 2;
                } else {
                    assertTrue(c <= 0x2E || c >= 0x30 && c <= 0x7D || c >= 0x7F && c <= 0x10FFFF);
                    token.appendCodePoint(c);
                    p++;
                }
            }
            tokens.add(token.toString());
        }
        return Verdict.accepted(tokens);
    }

    static Verdict oracleText(CharSequence buffer, int from, int to) {
        List<CodePoint> text = new ArrayList<>();
        char[] chars = buffer.toString().toCharArray();
        for (int i = from; i < to; ) {
            int c = Character.codePointAt(chars, i, to);
            if (c >= 0xD800 && c <= 0xDFFF) {
                return Verdict.refused(ENCODING, i);
            }
            text.add(new CodePoint(c, i));
            i += Character.charCount(c);
        }
        return pointer(text, from);
    }

    /** The code points UTF-8 octets hold, each at the index {@code at} gives its first octet, or a refusal. */
    static Object utf8(byte[] octets, int[] at) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer in = ByteBuffer.wrap(octets);
        CharBuffer out = CharBuffer.allocate(octets.length + 1);
        CoderResult result = decoder.decode(in, out, true);
        if (result.isError()) {
            return Verdict.refused(ENCODING, at[in.position()]);
        }
        String decoded = out.flip().toString();
        List<CodePoint> text = new ArrayList<>();
        int octet = 0;
        for (int i = 0; i < decoded.length(); ) {
            int c = decoded.codePointAt(i);
            text.add(new CodePoint(c, at[octet]));
            octet += new String(Character.toChars(c)).getBytes(StandardCharsets.UTF_8).length;
            i += Character.charCount(c);
        }
        return text;
    }

    @SuppressWarnings("unchecked")
    static Verdict oracleOctets(byte[] buffer, int from, int to) {
        byte[] octets = new byte[to - from];
        int[] at = new int[to - from];
        for (int i = from; i < to; i++) {
            octets[i - from] = buffer[i];
            at[i - from] = i;
        }
        Object decoded = utf8(octets, at);
        return decoded instanceof Verdict refused ? refused : pointer((List<CodePoint>) decoded, from);
    }

    /** {@code fragment = *( pchar / "/" / "?" )}, its characters as RFC 3986 lists them. */
    private static final Pattern FRAGMENT_CHARACTER = Pattern.compile("[A-Za-z0-9._~!$&'()*+,;=:@/?-]");
    private static final Pattern PCT_ENCODED = Pattern.compile("%[0-9A-Fa-f]{2}");

    @SuppressWarnings("unchecked")
    static Verdict oracleFragment(CharSequence buffer, int from, int to) {
        ByteArrayOutputStream octets = new ByteArrayOutputStream();
        List<Integer> at = new ArrayList<>();
        String s = buffer.toString();
        for (int i = from; i < to; ) {
            if (s.charAt(i) == '%') {
                if (!PCT_ENCODED.matcher(s).region(i, to).lookingAt()) {
                    return Verdict.refused(PERCENT, i);
                }
                octets.write(Integer.parseInt(s.substring(i + 1, i + 3), 16));
                at.add(i);
                i += 3;
            } else if (FRAGMENT_CHARACTER.matcher(s.substring(i, i + 1)).matches()) {
                octets.write(s.charAt(i));
                at.add(i);
                i++;
            } else {
                return Verdict.refused(CHARACTER, i);
            }
        }
        Object decoded = utf8(octets.toByteArray(), at.stream().mapToInt(Integer::intValue).toArray());
        return decoded instanceof Verdict refused ? refused : pointer((List<CodePoint>) decoded, from);
    }

    // ---- The library, every form ----

    static Verdict verdict(Supplier<JsonPointer> parse) {
        try {
            return Verdict.accepted(parse.get().tokens());
        } catch (JsonPointerSyntaxException refused) {
            return Verdict.refused(refused.reason(), refused.index());
        }
    }

    private static final JsonPointerValue<List<String>> COLLECT = (tokens, token, from, to) -> {
        tokens.add(token.subSequence(from, to).toString());
        return tokens;
    };
    private static final JsonPointerRefusal<List<String>> REFUSED = (text, from, to, reason, index) ->
            List.of("refused", reason.name(), Integer.toString(index));

    static List<String> folded(Verdict verdict) {
        return verdict.tokens() != null ? verdict.tokens()
                : List.of("refused", verdict.reason().name(), Integer.toString(verdict.index()));
    }

    static void agreeOnText(CharSequence buffer, int from, int to) {
        Verdict expected = oracleText(buffer, from, to);
        String label = describe(buffer.subSequence(from, to));
        assertEquals(expected, verdict(() -> JsonPointer.parse(buffer, from, to)), label);
        assertEquals(expected.tokens() != null, JsonPointer.isValid(buffer, from, to), label);
        assertEquals(Optional.ofNullable(expected.tokens()).map(JsonPointer::of), JsonPointer.tryParse(buffer, from, to),
                label);
        assertEquals(folded(expected), JsonPointer.parse(buffer, from, to, new ArrayList<>(), COLLECT, REFUSED), label);
    }

    static void agreeOnOctets(byte[] buffer, int from, int to) {
        Verdict expected = oracleOctets(buffer, from, to);
        String label = HexFormat.ofDelimiter(" ").formatHex(buffer, from, to);
        assertEquals(expected, verdict(() -> JsonPointer.parse(buffer, from, to)), label);
        assertEquals(expected.tokens() != null, JsonPointer.isValid(buffer, from, to), label);
        assertEquals(folded(expected), JsonPointer.parse(buffer, from, to, new ArrayList<>(), COLLECT, REFUSED), label);
    }

    static void agreeOnFragment(CharSequence buffer, int from, int to) {
        Verdict expected = oracleFragment(buffer, from, to);
        String label = describe(buffer.subSequence(from, to));
        assertEquals(expected, verdict(() -> JsonPointer.parseFragment(buffer, from, to)), label);
        assertEquals(expected.tokens() != null, JsonPointer.isValidFragment(buffer, from, to), label);
        assertEquals(folded(expected),
                JsonPointer.parseFragment(buffer, from, to, new ArrayList<>(), COLLECT, REFUSED), label);
    }

    static void agreeOnFragmentOctets(byte[] buffer, int from, int to) {
        Verdict expected = oracleFragment(new String(buffer, StandardCharsets.ISO_8859_1), from, to);
        String label = HexFormat.ofDelimiter(" ").formatHex(buffer, from, to);
        assertEquals(expected, verdict(() -> JsonPointer.parseFragment(buffer, from, to)), label);
        assertEquals(expected.tokens() != null, JsonPointer.isValidFragment(buffer, from, to), label);
        assertEquals(folded(expected),
                JsonPointer.parseFragment(buffer, from, to, new ArrayList<>(), COLLECT, REFUSED), label);
    }

    // ---- The cases ----

    private static final String[] TOKEN_PARTS = {"a", "0", "1", "-", "~", "/", " ", "%", "#", "é", "€",
            "😀", "\u0000", "\u007F", "?", ":", "01", "~1", "~0"};
    private static final String[] TEXT_MUTATIONS = {"~", "/", "0", "1", "2", "a", "\uD800", "\uDC00", "é", "%",
            "#", " ", "😀"};
    private static final int[] OCTET_MUTATIONS = {'/', '~', '0', '1', '2', 'a', 0x80, 0x8F, 0x90, 0x9F, 0xA0, 0xBF,
            0xC0, 0xC1, 0xC2, 0xDF, 0xE0, 0xE2, 0xED, 0xEF, 0xF0, 0xF4, 0xF5, 0xFF};
    private static final String[] FRAGMENT_MUTATIONS = {"%", "2", "F", "f", "G", "7", "E", "~", "0", "1", "/", "#",
            " ", "é", "a", "%2F", "%2f", "%E2", "%80", "%7E", "%7e", "%C3", "%ED%A0", "%F4%90", "%30", "%31",
            "^", "["};

    static List<String> tokens(Random random) {
        List<String> tokens = new ArrayList<>();
        for (int count = random.nextInt(5); count > 0; count--) {
            StringBuilder token = new StringBuilder();
            for (int parts = random.nextInt(5); parts > 0; parts--) {
                token.append(TOKEN_PARTS[random.nextInt(TOKEN_PARTS.length)]);
            }
            tokens.add(token.toString());
        }
        return tokens;
    }

    /** RFC 6901 §3's escaping, {@code ~} first so that a {@code ~1} it writes is not read again. */
    static String text(List<String> tokens) {
        StringBuilder text = new StringBuilder();
        for (String token : tokens) {
            text.append('/').append(token.replace("~", "~0").replace("/", "~1"));
        }
        return text.toString();
    }

    /** A spelling of the fragment: every octet the fragment does not admit encoded, and some that it does. */
    static String fragment(String text, Random random) {
        StringBuilder fragment = new StringBuilder();
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            int octet = b & 0xFF;
            boolean admitted = octet < 0x80 && FRAGMENT_CHARACTER.matcher(String.valueOf((char) octet)).matches();
            if (admitted && random.nextInt(5) != 0) {
                fragment.append((char) octet);
            } else {
                String hex = String.format("%02X", octet);
                fragment.append('%').append(random.nextBoolean() ? hex : hex.toLowerCase());
            }
        }
        return fragment.toString();
    }

    static String mutate(String text, String[] mutations, Random random) {
        int at = random.nextInt(text.length() + 1);
        String piece = mutations[random.nextInt(mutations.length)];
        return switch (random.nextInt(4)) {
            case 0 -> text;
            case 1 -> text.substring(0, at) + piece + text.substring(at);
            case 2 -> at == text.length() ? text : text.substring(0, at) + text.substring(at + 1);
            default -> at == text.length() ? text + piece : text.substring(0, at) + piece + text.substring(at + 1);
        };
    }

    static byte[] mutate(byte[] octets, Random random) {
        int at = random.nextInt(octets.length + 1);
        byte piece = (byte) OCTET_MUTATIONS[random.nextInt(OCTET_MUTATIONS.length)];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(octets, 0, at);
        switch (random.nextInt(4)) {
            case 0 -> out.write(octets, at, octets.length - at);
            case 1 -> {
                out.write(piece);
                out.write(octets, at, octets.length - at);
            }
            case 2 -> out.write(octets, Math.min(at + 1, octets.length), octets.length - Math.min(at + 1, octets.length));
            default -> {
                out.write(piece);
                out.write(octets, Math.min(at + 1, octets.length), octets.length - Math.min(at + 1, octets.length));
            }
        }
        return out.toByteArray();
    }

    @Test
    void theTextAgreesWithTheRecogniserAsAStringABuilderAndARange() {
        Random random = new Random(6901);
        for (int i = 0; i < CASES; i++) {
            String text = mutate(text(tokens(random)), TEXT_MUTATIONS, random);
            agreeOnText(text, 0, text.length());
            agreeOnText(new StringBuilder(text), 0, text.length());
            String buffer = "x\uD83D" + text + "\uDE00";
            agreeOnText(buffer, 2, 2 + text.length());
        }
    }

    @Test
    void theTextAgreesWithTheRecogniserAsOctets() {
        Random random = new Random(3629);
        for (int i = 0; i < CASES; i++) {
            byte[] octets = mutate(text(tokens(random)).getBytes(StandardCharsets.UTF_8), random);
            agreeOnOctets(octets, 0, octets.length);
            byte[] buffer = new byte[octets.length + 3];
            buffer[0] = (byte) 0xE2;
            buffer[1] = '/';
            System.arraycopy(octets, 0, buffer, 2, octets.length);
            buffer[buffer.length - 1] = (byte) 0x80;
            agreeOnOctets(buffer, 2, 2 + octets.length);
        }
    }

    @Test
    void theFragmentAgreesWithTheRecogniserAsAStringABuilderARangeAndOctets() {
        Random random = new Random(3986);
        for (int i = 0; i < CASES; i++) {
            String fragment = mutate(fragment(text(tokens(random)), random), FRAGMENT_MUTATIONS, random);
            agreeOnFragment(fragment, 0, fragment.length());
            agreeOnFragment(new StringBuilder(fragment), 0, fragment.length());
            String buffer = "#%" + fragment + "%";
            agreeOnFragment(buffer, 2, 2 + fragment.length());
            byte[] octets = buffer.getBytes(StandardCharsets.UTF_8);
            if (octets.length == buffer.length()) {
                agreeOnFragmentOctets(octets, 2, 2 + fragment.length());
            }
            byte[] latin1 = buffer.getBytes(StandardCharsets.ISO_8859_1);
            agreeOnFragmentOctets(latin1, 2, latin1.length - 1);
        }
    }

    @Test
    void theMutationsReachEveryReason() {
        Random random = new Random(6901);
        java.util.Set<Reason> seen = java.util.EnumSet.noneOf(Reason.class);
        for (int i = 0; i < CASES; i++) {
            String text = mutate(text(tokens(random)), TEXT_MUTATIONS, random);
            Optional.ofNullable(oracleText(text, 0, text.length()).reason()).ifPresent(seen::add);
            String fragment = mutate(fragment(text(tokens(random)), random), FRAGMENT_MUTATIONS, random);
            Optional.ofNullable(oracleFragment(fragment, 0, fragment.length()).reason()).ifPresent(seen::add);
        }
        assertEquals(java.util.EnumSet.allOf(Reason.class), seen);
    }

    private static String describe(CharSequence text) {
        StringBuilder out = new StringBuilder("\"");
        text.chars().forEach(c -> out.append(c >= 0x20 && c < 0x7F ? String.valueOf((char) c)
                : String.format("\\u%04X", c)));
        return out.append('"').toString();
    }
}
