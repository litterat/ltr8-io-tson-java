package io.ltr8.tson.jsonpointer.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.jsonpointer.JsonPointerFormat;
import io.ltr8.tson.jsonpointer.schema.JsonPointerType.Form;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@link JsonPointerType}'s coherence ([TSON-SCHEMA] §7.4) and its refinement rule (§5.7). */
class JsonPointerTypeTest {

    private static JsonPointerType of(Form form, Long min, Long max) {
        return new JsonPointerType(JsonPointerType.SPEC, form, Optional.ofNullable(min), Optional.ofNullable(max));
    }

    private static JsonPointerType text(Long min, Long max) {
        return of(Form.TEXT, min, max);
    }

    @Test
    void aBoundIsNotNegativeAndTheMinimumIsNotAboveTheMaximum() {
        assertEquals(List.of(), JsonPointerType.UNCONSTRAINED.coherenceCheck());
        assertEquals(List.of(), text(0L, 0L).coherenceCheck());
        assertEquals(List.of(), text(4L, 4L).coherenceCheck());
        assertEquals(List.of("min_length -1 is negative"), text(-1L, null).coherenceCheck());
        assertEquals(List.of("max_length -1 is negative", "min_length 2 is above max_length -1"),
                text(2L, -1L).coherenceCheck());
        assertEquals(List.of("min_length 5 is above max_length 4"), text(5L, 4L).coherenceCheck());
    }

    @Test
    void theMaximumIsAtMostTheFormsGreatest() {
        assertEquals(List.of(), text(null, 8_192L).coherenceCheck());
        assertEquals(List.of("max_length 8193 is above 8192, the most code points a TEXT pointer is read in"),
                text(null, 8_193L).coherenceCheck());
        assertEquals(List.of(), of(Form.FRAGMENT, null, 65_536L).coherenceCheck());
        assertEquals(List.of("max_length 65537 is above 65536, the most code points a FRAGMENT pointer is read in"),
                of(Form.FRAGMENT, null, 65_537L).coherenceCheck());
    }

    @Test
    void theMinimumIsAtMostTheFormsDefaultWhereNoMaximumIsGiven() {
        assertEquals(List.of(), text(1_024L, null).coherenceCheck());
        assertEquals(List.of("min_length 1025 is above 1024, the most code points a TEXT pointer is read in where "
                + "max_length is unset"), text(1_025L, null).coherenceCheck());
        assertEquals(List.of(), text(1_025L, 2_000L).coherenceCheck());
        assertEquals(List.of(), of(Form.FRAGMENT, 8_192L, null).coherenceCheck());
        assertEquals(List.of("min_length 8193 is above 8192, the most code points a FRAGMENT pointer is read in where "
                + "max_length is unset"), of(Form.FRAGMENT, 8_193L, null).coherenceCheck());
    }

    /** Coherence refuses exactly what the format's builder refuses, so an atom is built from every coherent body. */
    @Test
    void coherenceAgreesWithTheFormatsBuilder() {
        List<Long> bounds = List.of(-1L, 0L, 1L, 1_024L, 1_025L, 8_192L, 8_193L, 65_536L, 65_537L);
        for (Form form : Form.values()) {
            for (Long min : withAbsent(bounds)) {
                for (Long max : withAbsent(bounds)) {
                    JsonPointerFormat.Builder builder = JsonPointerFormat.builder().form(form.form());
                    if (min != null) {
                        builder.minLength(min);
                    }
                    if (max != null) {
                        builder.maxLength(max);
                    }
                    boolean built;
                    try {
                        builder.build();
                        built = true;
                    } catch (IllegalArgumentException refused) {
                        built = false;
                    }
                    assertEquals(built, of(form, min, max).coherenceCheck().isEmpty(), form + " " + min + " " + max);
                }
            }
        }
    }

    @Test
    void theDefaultsAreTheFormats() {
        assertEquals(JsonPointerFormat.STANDARD.maxLength(), Form.TEXT.defaultLength());
        assertEquals(JsonPointerFormat.FRAGMENT.maxLength(), Form.FRAGMENT.defaultLength());
        assertEquals(1_024, Form.TEXT.defaultLength());
        assertEquals(8_192, Form.FRAGMENT.defaultLength());
    }

    @Test
    void theMinimumOnlyRisesAndTheMaximumOnlyFalls() {
        assertEquals(List.of(), JsonPointerType.UNCONSTRAINED.constraintsCheck(text(2L, 100L)));
        assertEquals(List.of(), text(2L, 100L).constraintsCheck(text(3L, 99L)));
        assertEquals(List.of(), text(2L, 100L).constraintsCheck(text(2L, 100L)));
        assertEquals(List.of("min_length 1 is below the source's own 2", "max_length 101 is above the source's own 100"),
                text(2L, 100L).constraintsCheck(text(1L, 101L)));
    }

    /** The forms are two value sets of text, neither inside the other, so another form is another instance. */
    @Test
    void aFormIsNoRefinement() {
        assertEquals(List.of("form FRAGMENT replaces the source's own TEXT; a form picks the type and is not a "
                        + "narrowing, so it is not refinable -- declare a new type instead "
                        + "(!jsonpointer.json_pointer_type { form: FRAGMENT })"),
                JsonPointerType.UNCONSTRAINED.constraintsCheck(of(Form.FRAGMENT, null, null)));
        assertEquals(List.of("form TEXT replaces the source's own FRAGMENT; a form picks the type and is not a "
                        + "narrowing, so it is not refinable -- declare a new type instead "
                        + "(!jsonpointer.json_pointer_type { form: TEXT })"),
                of(Form.FRAGMENT, null, null).constraintsCheck(JsonPointerType.UNCONSTRAINED));
        assertEquals(List.of(), of(Form.FRAGMENT, null, null).constraintsCheck(of(Form.FRAGMENT, 1L, null)));
    }

    private static List<Long> withAbsent(List<Long> bounds) {
        List<Long> all = new ArrayList<>(bounds);
        all.add(null);
        return all;
    }
}
