package io.ltr8.tson.base.source;

import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.unicode.units.Utf8;
import io.ltr8.unicode.units.Utf8SyntaxException;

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
        try {
            return Utf8.decode(octets);
        } catch (Utf8SyntaxException e) {
            throw new SchemaValidationException("the schema document '" + reference + "' is " + e.getMessage()
                    + " ([TSON-DATA] §7.1)", e);
        }
    }
}
