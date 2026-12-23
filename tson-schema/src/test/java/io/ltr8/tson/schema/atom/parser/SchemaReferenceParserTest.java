package io.ltr8.tson.schema.atom.parser;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.atom.AtomParseException;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The kernel's {@code meta.schema_reference} reads a text as {@link SchemaReference} reads every reference.
 */
class SchemaReferenceParserTest {

    private static final String PIN = "a".repeat(64);

    @Test
    void everySpellingOfOneReferenceReadsToOneValue() {
        SchemaReference canonical = SchemaReferenceParser.INSTANCE.read("https://example.com/order.tn");
        for (String spelling : List.of("http://Example.COM/order.tn", "HTTPS://example.com/order.tn",
                "https://EXAMPLE.com/order.tn")) {
            assertEquals(canonical, SchemaReferenceParser.INSTANCE.read(spelling), spelling);
        }
        assertEquals("/m/order.tn", SchemaReferenceParser.INSTANCE.read("file:///m/order.tn").toString());
    }

    @Test
    void thePinIsPartOfTheValueAndWrittenBack() {
        SchemaReference pinned = SchemaReferenceParser.INSTANCE.read("http://example.com/order.tn?sha256=" + PIN);
        assertEquals("https://example.com/order.tn?sha256=" + PIN, SchemaReferenceParser.INSTANCE.write(pinned));
        assertFalse(pinned.equals(SchemaReferenceParser.INSTANCE.read("https://example.com/order.tn")));
    }

    /** What an IRI-reference admits and no schema reference is: outside the family's grammar, a parse failure. */
    @Test
    void aTextNoImportMayBeIsOutsideTheGrammar() {
        for (String text : List.of("mailto:a@example.com", "ftp://example.com/order.tn", "order.tn",
                "//example.com/order.tn", "https://example.com/order.tn#order", "https://example.com:8443/order.tn",
                "https://example.com/order.tn?v=1", "https://example.com/order.tn?sha256=" + PIN.toUpperCase())) {
            AtomParseException refused = assertThrows(AtomParseException.class,
                    () -> SchemaReferenceParser.INSTANCE.read(text), text);
            assertEquals("a schema reference", refused.expected(), text);
            assertTrue(refused.getMessage().contains("no schema reference"), refused.getMessage());
        }
    }

    @Test
    void aTextTargetReceivesTheCanonicalText() {
        assertEquals("https://example.com/order.tn",
                SchemaReferenceParser.INSTANCE.boundTo(String.class).orElseThrow().read("http://Example.COM/order.tn"));
        assertTrue(SchemaReferenceParser.INSTANCE.boundTo(URI.class).isEmpty());
    }
}
