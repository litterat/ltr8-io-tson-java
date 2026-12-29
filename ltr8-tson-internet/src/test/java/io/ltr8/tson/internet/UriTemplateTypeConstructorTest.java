package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.UriTemplate;
import io.ltr8.internet.UriTemplateFormat;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.UriTemplateTypeConstructor.UriTemplateAtom;
import io.ltr8.tson.internet.schema.UriTemplateType;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.unicode.identifier.Normalization;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UriTemplateTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final UriTemplateAtom UNCONSTRAINED = (UriTemplateAtom) ATOMS.instance("uri_template");

    private static final String LEVEL_1 = "https://example.com/users/{id}";
    private static final String LEVEL_2 = "https://example.com/{+path}";
    private static final String LEVEL_3 = "https://example.com/search{?q,lang}";
    private static final String LEVEL_4 = "https://example.com/{/segments*}{?fields:3}";

    private static UriTemplateType facets(Long minLength, Long maxLength, Long length, String pattern,
            Long maxLevel) {
        return new UriTemplateType(UriTemplateType.SPEC, Optional.ofNullable(minLength),
                Optional.ofNullable(maxLength), Optional.ofNullable(length), Optional.ofNullable(pattern),
                Optional.empty(), Optional.ofNullable(maxLevel), Normalization.NONE);
    }

    private static UriTemplateAtom atom(UriTemplateType definition) {
        return (UriTemplateAtom) ATOMS.construct(definition);
    }

    private static UriTemplate template(String text) {
        return UriTemplateFormat.STANDARD.readUriTemplate(text);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, UriTemplateType definition, String text) {
        return assertThrows(type, () -> atom(definition).read(text), text);
    }

    private static final String NO_MODIFIER = "which cannot continue a modifier: a prefix length is 1 to 9999 with "
            + "no leading zero, and ',' or '}' follows a modifier";

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void uriTemplateIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(UriTemplateAtom.class, ATOMS.instance("uri_template").getClass());
        assertSame(UriTemplateType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(UriTemplateType.class, UriTemplateTypeConstructor.builder().build().definitionClass());
        assertSame(UriTemplate.class, UNCONSTRAINED.naturalType());
        assertEquals(AtomCarriage.STRING, UNCONSTRAINED.carriage());
    }

    @Test
    void theNaturalReadIsTheTemplateAndTheWriteItsText() {
        Map<String, Integer> levels = Map.of(LEVEL_1, 1, LEVEL_2, 2, LEVEL_3, 3, LEVEL_4, 4, "no/expression", 1,
                "/caf\u00E9/{x}", 1, "", 1);
        levels.forEach((text, level) -> {
            UriTemplate read = UNCONSTRAINED.read(text);
            assertEquals(template(text), read);
            assertEquals(level, read.level(), text);
            StringBuilder sink = new StringBuilder();
            UNCONSTRAINED.write(sink, read);
            assertEquals(text, sink.toString());
        });
        assertEquals(List.of("segments", "fields"), UNCONSTRAINED.read(LEVEL_4).variables());
    }

    /** A template is its text: two that expand alike are still two values. */
    @Test
    void twoTemplatesAreOneValueOnlyWhereTheirTextsAre() {
        assertEquals(UNCONSTRAINED.read("/{a}"), UNCONSTRAINED.read("/{a}"));
        assertNotEquals(UNCONSTRAINED.read("/{a}"), UNCONSTRAINED.read("/{A}"));
        assertNotEquals(UNCONSTRAINED.read("/%7e{a}"), UNCONSTRAINED.read("/~{a}"));
        assertNotEquals(UNCONSTRAINED.identity(UNCONSTRAINED.read("{a,b}")),
                UNCONSTRAINED.identity(UNCONSTRAINED.read("{a}{b}")));
    }

    @Test
    void aTemplatePositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, UriTemplate.class);
        assertEquals(MethodType.methodType(UriTemplate.class, CharSequence.class), read.type());
        assertEquals(template(LEVEL_3), (UriTemplate) read.invokeExact((CharSequence) LEVEL_3));
        assertEquals(template(LEVEL_1), (Object) TextReads.bind(UNCONSTRAINED, Object.class)
                .invokeExact((CharSequence) LEVEL_1));
        StringBuilder sink = new StringBuilder();
        UNCONSTRAINED.bindWriterTo(UriTemplate.class).invokeExact(sink, template("{a}"));
        UNCONSTRAINED.bindWriterTo(Object.class).invokeExact(sink, (Object) template("/b"));
        assertEquals("{a}/b", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of(LEVEL_1, LEVEL_4, "/%7e/{x}")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        StringBuilder refused = new StringBuilder("t=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "/{unclosed"); });
        assertEquals("t=", refused.toString());
    }

    @Test
    void aMalformedTextIsAParseErrorOnReadAndOnTheTextWrite() throws Throwable {
        Map<String, String> refused = Map.ofEntries(
                Map.entry("/a b", "has U+0020 at index 2, which no literal holds: write it percent-encoded"),
                Map.entry("/a}", "has '}' at index 2, which no literal holds: write it percent-encoded"),
                Map.entry("/\uFDD0", "has U+FDD0 at index 1, which RFC 3987 admits in no IRI"),
                Map.entry("/%zz", "has '%' at index 1 without two hexadecimal digits after it"),
                Map.entry("/{a", "has '{' at index 1 and no '}' to close it"),
                Map.entry("/{=a}", "has the operator '=' at index 2, which RFC 6570 reserves for future extension"),
                Map.entry("/{}", "has '}' at index 2, where a variable name or what may follow one is due"),
                Map.entry("/{a-b}", "has '-' at index 3, where a variable name or what may follow one is due"),
                Map.entry("/{a.}", "has '.' at index 3, where a variable name or what may follow one is due"),
                Map.entry("/{a:0}", "has '0' at index 4, " + NO_MODIFIER),
                Map.entry("/{a:03}", "has '0' at index 4, " + NO_MODIFIER),
                Map.entry("/{a:3*}", "has '*' at index 5, " + NO_MODIFIER),
                Map.entry("/{a:}", "has '}' at index 4, " + NO_MODIFIER));
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        refused.forEach((text, detail) -> {
            AtomParseException read = readRefusal(AtomParseException.class, UriTemplateType.UNCONSTRAINED, text);
            assertEquals("an RFC 6570 URI Template", read.expected());
            assertTrue(read.getMessage().endsWith(" is not a URI Template (RFC 6570): it " + detail),
                    read.getMessage());
            assertSameRefusal(read, assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        });
    }

    @Test
    void maxLevelAdmitsTheLevelsUpToItAndRefusesTheRest() {
        List<String> templates = List.of(LEVEL_1, LEVEL_2, LEVEL_3, LEVEL_4);
        for (int maxLevel = 1; maxLevel <= 4; maxLevel++) {
            UriTemplateType bounded = facets(null, null, null, null, (long) maxLevel);
            for (int level = 1; level <= 4; level++) {
                String text = templates.get(level - 1);
                if (level <= maxLevel) {
                    assertEquals(template(text), atom(bounded).read(text));
                } else {
                    AtomValidationException refused = readRefusal(AtomValidationException.class, bounded, text);
                    assertTrue(refused.getMessage().endsWith(" is a level " + level + " template, and this type "
                            + "admits levels up to " + maxLevel + " (max_level: " + maxLevel + ")"),
                            refused.getMessage());
                    assertEquals("a URI Template of level at most " + maxLevel, refused.expected());
                }
            }
        }
    }

    @Test
    void theTextFacetsAdmitWhatTheyShouldAndRefuseTheRest() {
        UriTemplateType bounded = facets(3L, 12L, null, null, null);
        assertEquals(template("/{a}"), atom(bounded).read("/{a}"));
        readRefusal(AtomValidationException.class, bounded, "/a");
        readRefusal(AtomValidationException.class, bounded, "/{abcdefghij}");
        UriTemplateType exact = facets(null, null, 4L, null, null);
        assertEquals(template("/{a}"), atom(exact).read("/{a}"));
        readRefusal(AtomValidationException.class, exact, "/{ab}");
        UriTemplateType rooted = facets(null, null, null, "/.*", null);
        assertEquals(template("/{a}"), atom(rooted).read("/{a}"));
        AtomValidationException unrooted = readRefusal(AtomValidationException.class, rooted, "{a}");
        assertTrue(unrooted.getMessage().contains("does not match the required pattern /.*"), unrooted.getMessage());
    }

    /** A template's lengths count code points, as the {@code text_type} facets it composes say. */
    @Test
    void aTemplatesLengthCountsCodePoints() {
        String text = "/\uD83D\uDE00{a}";
        UriTemplateType upTo5 = facets(null, 5L, null, null, null);
        assertEquals(template(text), atom(upTo5).read(text));
        readRefusal(AtomValidationException.class, upTo5, text + "x");
    }

    @Test
    void aTextPastTheLibrarysLengthIsALimit() {
        readRefusal(LimitExceededException.class, UriTemplateType.UNCONSTRAINED, "/" + "a".repeat(9_000));
    }

    @Test
    void eachFacetIsRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        Map<UriTemplateType, String> refused = Map.of(facets(null, null, null, null, 2L), LEVEL_3,
                facets(null, 10L, null, null, null), LEVEL_1, facets(null, null, null, "/.*", null), "{a}");
        for (Map.Entry<UriTemplateType, String> each : refused.entrySet()) {
            UriTemplateAtom templates = atom(each.getKey());
            String text = each.getValue();
            AtomValidationException read = readRefusal(AtomValidationException.class, each.getKey(), text);
            StringBuilder sink = new StringBuilder("t=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> templates.write(sink, template(text))));
            MethodHandle write = templates.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals("t=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> templates.validate(template(text))));
            assertFalse(templates.contains(template(text)));
        }
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(UriTemplate.class, String.class), UNCONSTRAINED.readTypes());
        assertEquals(Set.of(UriTemplate.class, String.class), UNCONSTRAINED.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(UNCONSTRAINED, java.net.URI.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(UNCONSTRAINED, Integer.class))
                .getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.UriTemplate") && refusal.contains("java.lang.String"), refusal);
    }

    /** A level past RFC 6570's reaches no reader: coherence refuses it at the schema first. */
    @Test
    void anIncoherentLevelIsABrokenInvariantAtConstruction() {
        for (long level : new long[] {0, 5, (long) Integer.MAX_VALUE + 1}) {
            assertThrows(IllegalStateException.class, () -> atom(facets(null, null, null, null, level)));
        }
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(UriTemplateTypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "uri_template",
                UriTemplateType.UNCONSTRAINED, LEVEL_3, "/{a");
    }
}
