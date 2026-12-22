package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.internet.schema.MediaTypeType;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Each refusal of {@code media_type}, by its exception class, its message and its {@code expected}: the sentence the
 * library words, quoted after the engine's own subject, for a few of its reasons, and each facet's, whose lists are
 * quoted as the schema wrote them.
 */
class MediaTypeRefusalTextTest {

    private static final AtomType<?> ANY = MediaTypeParser.UNCONSTRAINED;
    private static final AtomType<?> TYPES = parser(true, List.of("Application", "text"), null);
    private static final AtomType<?> SUFFIXES = parser(true, null, List.of("JSON", "xml"));
    private static final AtomType<?> ALL = parser(false, List.of("application"), List.of("json"));

    private static AtomType<?> parser(boolean allowParameters, List<String> types, List<String> suffixes) {
        return new MediaTypeParser(new MediaTypeType(MediaTypeType.SPEC, allowParameters, Optional.ofNullable(types),
                Optional.ofNullable(suffixes)));
    }

    private record Refusal(AtomType<?> type, String text, Class<? extends AtomTypeException> kind, String message,
            String expected) {
    }

    private static final List<Refusal> REFUSALS = List.of(
            new Refusal(ANY, "texthtml", AtomParseException.class,
                    "\"texthtml\" is not a media type: it has no '/', and a media type is a type and a subtype",
                    "a media type"),
            new Refusal(ANY, "text/*", AtomParseException.class,
                    "\"text/*\" is not a media type: it is a media range, Accept's pattern over media types, and not a "
                    + "media type",
                    "a media type"),
            new Refusal(ANY, "text/hétml", AtomParseException.class,
                    "\"text/hétml\" is not a media type: it has U+00E9 in its subtype, and a subtype is letters, "
                    + "digits and ! # $ & - ^ _ . + (RFC 6838 §4.2)",
                    "a media type"),
            new Refusal(ANY, "text/html;a=1;A=2", AtomParseException.class,
                    "\"text/html;a=1;A=2\" is not a media type: it has the parameter \"a\" twice, and parameters are a map",
                    "a media type"),
            new Refusal(ANY, "text/plain;charset=utf-8", AtomValidationException.class,
                    "\"text/plain;charset=utf-8\" carries parameters, and this type admits a media type without them "
                    + "(allow_parameters: false)",
                    "a media type without parameters"),
            new Refusal(TYPES, "Image/PNG", AtomValidationException.class,
                    "\"Image/PNG\" has the type \"image\", which is not one of [Application, text]",
                    "a media type of type Application, text"),
            new Refusal(SUFFIXES, "Application/LD+YAML", AtomValidationException.class,
                    "\"Application/LD+YAML\" has the subtype \"ld+yaml\", which is none of [JSON, xml] and has none of "
                    + "them as its suffix",
                    "a media type with the suffix JSON, xml"),
            new Refusal(ALL, "text/plain;a=b", AtomValidationException.class,
                    "\"text/plain;a=b\" carries parameters, and this type admits a media type without them "
                    + "(allow_parameters: false)",
                    "a media type without parameters"),
            new Refusal(ALL, "text/json", AtomValidationException.class,
                    "\"text/json\" has the type \"text\", which is not one of [application]",
                    "a media type of type application"),
            new Refusal(ALL, "application/xml", AtomValidationException.class,
                    "\"application/xml\" has the subtype \"xml\", which is none of [json] and has none of them as its "
                    + "suffix",
                    "a media type with the suffix json"));

    @Test
    void eachRefusalIsWordedAsPinned() {
        assertAll(REFUSALS.stream().map(r -> () -> {
            AtomTypeException thrown = assertThrows(r.kind(), () -> r.type().read(r.text()), r.text());
            assertEquals(r.message(), thrown.getMessage(), r.text());
            assertEquals(r.expected(), thrown.expected(), r.text());
        }));
    }

    @Test
    void eachFacetAdmitsWithoutCase() {
        assertEquals("application/ld+json", ALL.read("APPLICATION/LD+JSON").toString());
        assertEquals("application/json", ALL.read("application/json").toString());
        assertEquals("text/html;charset=utf-8", TYPES.read("TEXT/html; Charset=UTF-8").toString());
        assertEquals("application/xml", SUFFIXES.read("application/xml").toString());
    }
}
