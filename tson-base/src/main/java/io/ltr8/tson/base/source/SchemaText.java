package io.ltr8.tson.base.source;

import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.unicode.units.Utf8;
import io.ltr8.unicode.units.Utf8Refusal;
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

    private static final Utf8Refusal<byte[], String> DETAIL = Utf8Refusal::detail;
}
