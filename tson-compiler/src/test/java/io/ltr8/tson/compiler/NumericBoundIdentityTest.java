package io.ltr8.tson.compiler;

import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The numbers [TSON-SCHEMA] §8.2 compares where it compares a type written in place by its structure: the counts a
 * sugar form writes, each a {@code meta.count}, which has one spelling. Two forms stating one size are one
 * construction, and a size written in a radix, with a sign or with a separator is refused rather than compared.
 *
 * <p><b>The stake is a verdict.</b> §5.4 requires a choice's variants to be distinct types, so {@code ( [float32; 255]
 * | [float32; 255..255] )} is a choice between two identical variants that no untagged read could ever discriminate.
 */
class NumericBoundIdentityTest {

    private static final String ID = "https://example.test/numeric-identity.tn";

    private static TsonCompiledSchema compile(String declarations) {
        String schema = """
                !!id:"https://example.test/numeric-identity.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/m/core.tn"
                !schema {
                %s
                }
                """.formatted(declarations);
        SchemaSource source = uri -> {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(ID))) {
                return schema;
            }
            throw new IllegalStateException("unexpected fetch: " + uri);
        };
        return TsonCompiledSchemaRegistry.tree(TsonCompiledVocabularyRegistry
                .withStandardLibrary(SchemaModelNameBinder.defaultContext(), source)).get(ID);
    }

    /**
     * This schema's own entries named with a hash suffix, as an entry keyed by its content would be -- its closure's
     * left out.
     */
    private static List<String> derivedEntries(TsonCompiledSchema compiled) {
        String own = io.ltr8.tson.base.SchemaReference.parse(compiled.schema().id()).identity();
        return compiled.schema().entries().keySet().stream().filter(n -> n.matches(".*_[0-9a-f]{8}"))
                .filter(n -> compiled.schema().originOf(n).equals(own)).toList();
    }

    /**
     * <b>The verdict this exists for.</b> Two spellings of one size are one variant, so §5.4 refuses the choice -- as
     * it does for two spellings of one name, on the same footing.
     */
    @Test
    void aChoiceOfOneTypeSpelledTwoWaysIsRefusedLikeAnyOtherRepeat() {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> compile("  u => ( [float32; 255] | [float32; 255..255] )"));

        assertTrue(thrown.getMessage().contains("twice"), thrown.getMessage());
        assertTrue(thrown.getMessage().contains("§5.4"), thrown.getMessage());
    }

    /** A size is a {@code meta.count}, whose one spelling is decimal digits: another is refused at load. */
    @ParameterizedTest
    @ValueSource(strings = {"0xFF", "0b1111_1111", "0o377", "+255", "2_55"})
    void aSizeBoundInAnotherSpellingIsRefused(String spelling) {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> compile("  u => { b: [float32; %s] }".formatted(spelling)));

        assertTrue(thrown.getMessage().contains("is not a count"), thrown.getMessage());
    }
}
