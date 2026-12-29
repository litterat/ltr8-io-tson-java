package io.ltr8.tson.uuid.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.uuid.schema.UuidType.Form;
import io.ltr8.tson.uuid.schema.UuidType.Variant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@link UuidType}'s coherence ([TSON-SCHEMA] §7.4) and its refinement rule (§5.7). */
class UuidTypeTest {

    private static UuidType variants(Variant... variants) {
        return new UuidType(Optional.of(List.of(variants)), Optional.empty(), Form.HYPHENATED);
    }

    private static UuidType of(List<Variant> variants, List<Long> versions) {
        return new UuidType(Optional.of(variants), Optional.of(versions), Form.HYPHENATED);
    }

    private static UuidType form(Form form) {
        return new UuidType(Optional.empty(), Optional.empty(), form);
    }

    @Test
    void aVersionLiesInTheFourBitField() {
        assertEquals(List.of("versions holds 16, outside 0-15, the versions a UUID can have"),
                UuidType.ofVersions(16).coherenceCheck());
        assertEquals(List.of("versions holds 99, outside 0-15, the versions a UUID can have",
                        "versions holds -1, outside 0-15, the versions a UUID can have"),
                UuidType.ofVersions(4, 99, -1).coherenceCheck());
        assertEquals(List.of(), UuidType.UNCONSTRAINED.coherenceCheck());
        assertEquals(List.of(), UuidType.ofVersions(0, 4, 15).coherenceCheck());
    }

    @Test
    void versionsBesideVariantsWithoutIetfAdmitNothing() {
        assertEquals(List.of("versions is set and variants [NCS_COMPATIBLE, RESERVED_FUTURE] does not hold IETF, the "
                        + "only variant in which a UUID has a version, so the body admits no UUID"),
                of(List.of(Variant.NCS_COMPATIBLE, Variant.RESERVED_FUTURE), List.of(4L)).coherenceCheck());
        assertEquals(List.of(), of(List.of(Variant.IETF, Variant.NCS_COMPATIBLE), List.of(4L)).coherenceCheck());
        assertEquals(List.of(), variants(Variant.MICROSOFT_COMPATIBLE).coherenceCheck());
    }

    @Test
    void anEmptySetAdmitsNothing() {
        assertEquals(List.of("variants is empty, so the body admits no UUID"), variants().coherenceCheck());
        assertEquals(List.of("versions is empty, so the body admits no UUID"), UuidType.ofVersions().coherenceCheck());
    }

    @Test
    void variantsAndVersionsNarrowToASubset() {
        assertEquals(List.of(), UuidType.UNCONSTRAINED.constraintsCheck(UuidType.ofVersions(4, 7)));
        assertEquals(List.of(), UuidType.ofVersions(4, 7).constraintsCheck(UuidType.ofVersions(7)));
        assertEquals(List.of("versions adds [1], which the source does not admit"),
                UuidType.ofVersions(4, 7).constraintsCheck(UuidType.ofVersions(4, 1)));
        assertEquals(List.of(), UuidType.UNCONSTRAINED.constraintsCheck(variants(Variant.IETF)));
        assertEquals(List.of(), variants(Variant.IETF, Variant.NCS_COMPATIBLE).constraintsCheck(variants(Variant.IETF)));
        assertEquals(List.of("variants adds [MICROSOFT_COMPATIBLE], which the source does not admit"),
                variants(Variant.IETF).constraintsCheck(variants(Variant.IETF, Variant.MICROSOFT_COMPATIBLE)));
    }

    /** A form is a spelling and narrows nothing, so another form is another instance, never a refinement. */
    @Test
    void aFormIsNoRefinement() {
        assertEquals(List.of("form COMPACT replaces the source's own HYPHENATED; a form is a spelling and not a "
                        + "narrowing, so it is not refinable -- declare a new type instead (!uuid_type { form: COMPACT })"),
                UuidType.UNCONSTRAINED.constraintsCheck(form(Form.COMPACT)));
        assertEquals(List.of(), form(Form.BRACED).constraintsCheck(form(Form.BRACED)));
    }
}
