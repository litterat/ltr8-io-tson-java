package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledTson;

import org.junit.jupiter.api.Test;

import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * binary.tn's {@code binary.bytes_type.encoding} selector: which RFC 4648 alphabet the text class of encodings spells
 * a {@code bytes} value in.
 *
 * <p><b>It is a facet, and that is a claim about types rather than about values.</b> The value is the octets
 * — the same four are {@code "3q2+7w=="}, {@code "deadbeef"} and {@code "32W353Y="} — and §5.7 makes a
 * selector one that picks a spelling and never changes what two values compare as. But a type does two jobs:
 * it names a value space, <em>and</em> it says which documents are valid. In a text encoding the alphabet
 * changes the second, so it belongs to the type.
 *
 * <p><b>The argument that settles it is the container element.</b> {@code [hexdigest]} can only work if the
 * element's own type carries the alphabet — an element has no annotation position of its own — so an
 * annotation could never express "an array of hex-spelled digests" without new syntax at every container.
 * Carried as a facet it costs nothing: {@code hexdigest} is a type, and a type is what an element names.
 *
 * <p><b>And it is not refinable</b>, which is what keeps the facet from rebuilding the defect that removed
 * the four sibling {@code base64}/{@code hex} types. An alphabet narrows nothing — every octet string is
 * writable in every one of them — so {@code hexbytes ^ bytes} would claim an IS-A carrying no narrowing, and
 * a hex-spelled document is not readable at a base64 position. Another alphabet is another <em>type</em>,
 * declared as its own instance of the constructor. Refining for length is unaffected and inherits the
 * alphabet.
 *
 * <p>This is what tells {@code encoding} from {@link io.ltr8.tson.numeric.schema.ComplexType}'s {@code
 * component}, also a selector and refinable: {@code component} narrows the value space, and this does not.
 */
class BytesEncodingSelectorTest {

    private static final String ID = "https://example.test/bytes-encoding.tn";

    private static final String SCHEMA = """
            !!id:"%s"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              hexdigest => !binary.bytes_type { encoding: BASE16  length: 4 }
              b32       => !binary.bytes_type { encoding: BASE32 }
              aliased   => hexdigest
              box => <T> { value: T }
              hex_box => box<hexdigest>

              holder => {
                plain:     bytes
                hex:       hexdigest
                b32:       b32
                via_alias: aliased
                in_array:  [hexdigest]
                in_map:    {text => hexdigest}
                in_tuple:  [hexdigest, text]
                boxed:     hex_box
              }
            }
            """.formatted(ID);

    private static final byte[] DEADBEEF = HexFormat.of().parseHex("deadbeef");

    private static Tson tson() {
        Tson tson = BundledTson.of();
        tson.resolve(SCHEMA);
        return tson;
    }

    private static final String DOCUMENT = """
            {
              plain:     "3q2+7w=="
              hex:       "deadbeef"
              b32:       "32W353Y="
              via_alias: "deadbeef"
              in_array:  [ "deadbeef" ]
              in_map:    { k => "deadbeef" }
              in_tuple:  [ "deadbeef" "x" ]
              boxed:     { value: "deadbeef" }
            }""";

    private static TsonValue read() {
        return tson().treeReader().withSchema(ID).readAs("!holder " + DOCUMENT, "holder");
    }

    private static byte[] at(TsonValue read, String pointer) {
        return read.at(pointer).as(byte[].class).orElseThrow();
    }

    /** Four octets, spelled three ways, one value -- which is the claim the whole design rests on. */
    @Test
    void oneValueSpelledByWhicheverAlphabetTheTypeSelects() {
        TsonValue read = read();
        for (String field : List.of("/plain", "/hex", "/b32")) {
            assertArrayEquals(DEADBEEF, at(read, field), field);
        }
    }

    /**
     * <b>Every position the type reaches, including the two an annotation could not.</b> A container element
     * and a map value have no annotation position of their own, and an application's argument is normalised by
     * §8.2's identity -- so all three work here only because the alphabet travels as part of the type.
     */
    @Test
    void everyPositionTypedByItReadsInItsAlphabet() {
        TsonValue read = read();
        for (String pointer : List.of("/hex", "/via_alias", "/in_array/0", "/in_map/k", "/in_tuple/0",
                "/boxed/value")) {
            assertArrayEquals(DEADBEEF, at(read, pointer), pointer);
        }
    }

    /**
     * An unrefined position is base64 -- §4, padded, and what every neighbouring format chose.
     *
     * <p>The counter-example has to be chosen with care: hex's alphabet is a subset of base64's, so any
     * even-length hex string is also well-formed base64 (and decodes to different octets, which is the
     * ambiguity the selector exists to settle). {@code "deadbe"} is six characters -- valid hex, and invalid
     * base64, whose input must be a multiple of four.
     */
    @Test
    void theDefaultIsBase64() {
        assertTrue(problems(DOCUMENT).isEmpty(), problems(DOCUMENT).toString());
        assertTrue(hasProblem(DOCUMENT.replace("plain:     \"3q2+7w==\"", "plain:     deadbe")));
    }

    /** Two types differing only in alphabet are two types, which is what a reader of either needs. */
    @Test
    void twoAlphabetsAreTwoTypes() {
        var entries = BundledTson.of().resolve(SCHEMA).asSchemaValue();
        assertNotEquals(entries.get("hexdigest"), entries.get("b32"));
    }

    /**
     * And an application of each is its own entry, which is what an annotation could not deliver: §8.2
     * dereferences a pure rename in an argument, so an alphabet carried outside the type would be normalised
     * away exactly here.
     */
    @Test
    void anApplicationCarriesTheAlphabetOfItsArgument() {
        assertArrayEquals(DEADBEEF, at(read(), "/boxed/value"));
    }

    /** An alias of a refined type is a pure rename of it, and reads in the alphabet its target selects. */
    @Test
    void anAliasOfARefinedTypeKeepsItsAlphabet() {
        assertArrayEquals(DEADBEEF, at(read(), "/via_alias"));
    }

    /** The selector is on the type, so a length facet counts decoded octets whatever spells them. */
    @Test
    void lengthCountsDecodedOctets() {
        assertEquals(4, at(read(), "/hex").length);
        assertTrue(hasProblem(DOCUMENT.replace("hex:       \"deadbeef\"", "hex:       \"deadbeefaa\"")));
    }

    /**
     * The rule the facet needs: a refinement may not respell. Without it an author rebuilds by hand the
     * degenerate IS-A that four sibling types were removed for -- every hexbytes claimed to be a bytes, at a
     * position no base64 reader can honour.
     */
    @Test
    void encodingCannotBeRefined() {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> BundledTson.of().resolve("""
                        !!id:"https://example.test/refine-encoding.tn"
                        !!import:"https://tson.io/2027/41/m/meta.tn"
                        !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                        !schema { hexbytes => !bytes ^ { encoding: BASE16 } }
                        """));

        assertTrue(thrown.getMessage().contains("not refinable"), thrown.getMessage());
        assertTrue(thrown.getMessage().contains("!bytes_type { encoding: BASE16 }"), thrown.getMessage());
    }

    @Test
    void hexIsNoLongerAMemberOfTheEncodings() {
        assertThrows(SchemaValidationException.class, () -> BundledTson.of().resolve(schema("old-hex",
                "h => !binary.bytes_type { encoding: HEX }")));
    }

    @Test
    void missingPaddingIsReadOnlyWhereTheTypeAllowsIt() {
        String id = "https://example.test/unpadded.tn";
        Tson tson = BundledTson.of();
        tson.resolve(schema("unpadded", """
                unpadded => !binary.bytes_type { allow_missing_padding: true }
                  urlsafe => !binary.bytes_type { encoding: BASE64URL  allow_missing_padding: true }
                  holder => { u?: unpadded  w?: urlsafe  p?: bytes }"""));
        String document = "!!import:\"" + id + "\"\n";

        assertArrayEquals(new byte[] {'M', 'a'}, tson.treeReader().withSchema(id).readAs("!holder { u: \"TWE\" }", "holder")
                .at("/u").as(byte[].class).orElseThrow());
        assertTrue(tson.validate(document + "!holder { u: \"TWE=\"  w: \"TWE\" }").isEmpty());
        assertTrue(hasProblem(tson, document + "!holder { p: \"TWE\" }"));
    }

    @Test
    void missingPaddingBesideAnAlphabetThatDoesNotTakeItIsRefusedAtSchemaLoad() {
        for (String encoding : List.of("BASE16", "BASE32")) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> BundledTson.of().resolve(schema("padding-" + encoding,
                            "h => !binary.bytes_type { encoding: " + encoding + "  allow_missing_padding: true }")));
            assertTrue(thrown.getMessage().contains("allow_missing_padding is an option of BASE64 and BASE64URL"),
                    thrown.getMessage());
        }
    }

    @Test
    void aRefinementMayWithdrawMissingPaddingButNeverGrantIt() {
        assertTrue(BundledTson.of().validateSchema(schema("padding-withdrawn", """
                unpadded => !binary.bytes_type { allow_missing_padding: true }
                  padded => !unpadded ^ { allow_missing_padding: false }""")).isEmpty());
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("padding-granted",
                        "unpadded => !bytes ^ { allow_missing_padding: true }")));
        assertTrue(thrown.getMessage().contains("allow_missing_padding re-enables what the source forbids"),
                thrown.getMessage());
    }

    private static String schema(String name, String body) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { %s }
                """.formatted(name, body);
    }

    private static boolean hasProblem(Tson tson, String document) {
        return !tson.validate(document).isEmpty();
    }

    /** Refining for length is a real narrowing and unaffected -- it inherits the source's alphabet. */
    @Test
    void refiningForLengthKeepsTheSourcesAlphabet() {
        String id = "https://example.test/refine-length.tn";
        Tson tson = BundledTson.of();
        tson.resolve("""
                !!id:"%s"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { sha4 => !bytes ^ { length: 4 }  holder => { d: sha4 } }
                """.formatted(id));

        assertArrayEquals(DEADBEEF, tson.treeReader().withSchema(id)
                .readAs("!holder { d: \"3q2+7w==\" }", "holder")
                .at("/d").as(byte[].class).orElseThrow(), "base64, inherited from bytes");
    }

    private static List<Diagnostic> problems(String body) {
        return tson().validate("!!import:\"" + ID + "\"\n!holder " + body);
    }

    private static boolean hasProblem(String body) {
        return !problems(body).isEmpty();
    }
}
