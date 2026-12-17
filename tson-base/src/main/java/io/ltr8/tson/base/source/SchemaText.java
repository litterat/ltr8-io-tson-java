package io.ltr8.tson.base.source;

import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.unicode.units.Utf8;
import io.ltr8.unicode.units.Utf8Refusal;
import io.ltr8.unicode.units.Utf8SyntaxException;
import io.ltr8.unicode.units.Utf8Value;
import java.nio.charset.StandardCharsets;

/** A fetched schema document's octets read as its text, shared by every source that reads octets. */
final class SchemaText {

    private SchemaText() {
    }

    /**
     * The text {@code octets} encode, refused where they are not UTF-8: [TSON-DATA] §7.1 forbids decoding them to
     * U+FFFD and continuing. A document was obtained and is not one, so the refusal is a verdict on the schema, a
     * {@link SchemaValidationException}, and no {@code SchemaFetchException}, whose reasons a retry or another
     * deployment could change.
     */
    static String of(String reference, byte[] octets) {
        String text = Utf8.read(octets, TEXT, REFUSED);
        if (text == null) {
            throw new SchemaValidationException("the schema document '" + reference + "' is "
                    + Utf8.read(octets, NONE, DETAIL) + " ([TSON-DATA] §7.1)");
        }
        return text;
    }

    // Capturing nothing, so that a document read allocates no function; the refused one is read twice, for its words.
    private static final Utf8Value<byte[], String> TEXT =
            (octets, from, to) -> new String(octets, from, to - from, StandardCharsets.UTF_8);

    private static final Utf8Refusal<byte[], String> REFUSED = (octets, from, to, reason, index, length) -> null;

    private static final Utf8Value<byte[], String> NONE = (octets, from, to) -> null;

    private static final Utf8Refusal<byte[], String> DETAIL = (octets, from, to, reason, index, length) ->
            detail(reason, index, length, octets[index] & 0xFF, index + length < to ? octets[index + length] & 0xFF : -1);

    /**
     * The refusal in TSON's words, naming the octets: {@code lead} the one at the index, and {@code next} the one after
     * the maximal subpart, or -1 where there is none.
     */
    private static String detail(Utf8SyntaxException.Reason reason, int index, int length, int lead, int next) {
        String octet = "not UTF-8: 0x%02X at index %d".formatted(lead, index);
        return switch (reason) {
            case INVALID_START -> octet + (lead < 0xC0 ? " continues a sequence, and none begins before it"
                    : lead < 0xC2 ? " can begin only an overlong form, longer than its value needs"
                    : lead < 0xF8 ? " can begin only a value past U+10FFFF, the last code point"
                    : " is never in UTF-8");
            // The second octet within 0x80 to 0xBF and still refused: the lead's narrower range is the reason.
            case INVALID_CONTINUATION -> length == 1 && next >= 0x80 && next <= 0xBF
                    ? octet + switch (lead) {
                        case 0xE0, 0xF0 -> " begins an overlong form, longer than its value needs";
                        case 0xED -> " begins a surrogate code point, which UTF-8 does not encode";
                        default -> " begins a value past U+10FFFF, the last code point";
                    }
                    : octet + " begins a sequence that 0x%02X at index %d does not continue".formatted(next,
                            index + length);
            case TRUNCATED -> octet + " begins a sequence the input ends inside";
        };
    }
}
