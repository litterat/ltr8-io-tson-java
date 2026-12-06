package io.ltr8.tson.schema.meta;

import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.tson.schema.numeric.IntegerType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A type carries its own IS-A chain ([TSON-SCHEMA] §4.1): {@code type}'s one field on every type body, a
 * parametric record's included, and the constructor test, judged by where {@code top} is defined.
 */
class TypeChainTest {

    @Test
    void anAbsentChainIsAnEmptyOne() {
        IntegerType bound = new IntegerType(null, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

        assertEquals(TypeChain.EMPTY, bound.chain());
        assertEquals(List.of(), bound.supertypes());
        assertEquals(IntegerType.UNCONSTRAINED, bound);
    }

    @Test
    void withChainKeepsEveryFacetAndTheChainIsPartOfTheValue() {
        IntegerType age = IntegerType.ofMin(java.math.BigInteger.ZERO);
        IntegerType placed = age.withChain(TypeChain.of(List.of("integer")).withSubtypes(List.of("adult_age")));

        assertEquals(age.min(), placed.min());
        assertEquals(List.of("integer"), placed.supertypes());
        assertEquals(List.of("adult_age"), placed.subtypes());
        assertNotEquals(age, placed);
        assertEquals(age, TypeChain.withoutChain(placed));
    }

    @Test
    void supertypesAreSortedAndWithoutRepeats() {
        assertEquals(List.of("atom", "top", "type"), TypeChain.of(List.of("type", "atom", "top", "atom")).supertypes());
    }

    @Test
    void aConstructorIsWhatIsATheKernelsTopAndTheKernelsTopItself() {
        RecordBody constructor = RecordBody.of(RecordBody.fieldMap())
                .withSupertypes(List.of("meta.atom", "meta.top", "meta.type"));
        RecordBody parametric = emptyParametricRecord(List.of(new Param("T")))
                .withSupertypes(List.of("meta.namespace", "meta.top"));

        assertTrue(TypeChain.isConstructor("numeric.integer_type", constructor, n -> true));
        assertTrue(TypeChain.isConstructor("op", parametric, n -> true), "a parametric record answers as its closed form");
        assertTrue(TypeChain.isConstructor("meta.top", RecordBody.of(RecordBody.fieldMap()), n -> true));
        assertFalse(TypeChain.isConstructor("numeric.integer_type", constructor, n -> false), "a schema's own top");
        assertFalse(TypeChain.isConstructor("person", RecordBody.of(RecordBody.fieldMap()), n -> true));
    }

    @Test
    void aParametricRecordCarriesAChainAsAnyTypeDoes() {
        RecordBody pet = emptyParametricRecord(List.of(new Param("T")));
        RecordBody placed = pet.withChain(TypeChain.of(List.of("animal")).withParents(List.of(TypeRef.of("animal")))
                .withSubtypes(List.of("dog")));

        assertEquals(List.of("animal"), TypeChain.supertypesOf(placed));
        assertEquals(List.of(TypeRef.of("animal")), TypeChain.parentsOf(placed));
        assertEquals(List.of("dog"), TypeChain.subtypesOf(placed));
        assertEquals(placed.parameterNames(), pet.parameterNames());
    }

    @Test
    void aParametricRecordHoldsItsParametersAsParameterReferences() {
        RecordBody record = new RecordBody(TypeChain.EMPTY.withParents(List.of(ApplyBody.of("base", "T").inPlace())),
                List.of(new Param("T")), RecordBody.fieldMap(
                Map.entry("v", RecordField.required(TypeRef.of("T"))),
                Map.entry("w", RecordField.required(ApplyBody.of("box", "T").inPlace())),
                Map.entry("x", RecordField.required(TypeRef.of("text")))),
                List.of(), RecordExtensionType.OPEN, List.of(), Optional.empty());

        assertTrue(record.isParametric());
        assertEquals(ParamRef.of("T"), record.fields().get("v").type());
        assertEquals(new ApplyBody(TypeRef.of("box"), List.of(ParamRef.of("T"))).inPlace(),
                record.fields().get("w").type());
        assertEquals(TypeRef.of("text"), record.fields().get("x").type());
        assertEquals(List.of(new ApplyBody(TypeRef.of("base"), List.of(ParamRef.of("T"))).inPlace()), record.parents());
    }

    /**
     * Inside a type written in place a parametric record's parameter is scoped at every slot, and one it does not declare is
     * refused there too; a closed record judges none, since one in place holds its parametric record's.
     */
    @Test
    void aParametricRecordScopesItsParametersInsideATypeWrittenInPlace() {
        TypeInline inPlace = new TypeInline(RecordBody.of(RecordBody.fieldMap(
                Map.entry("cursor", RecordField.required(TypeRef.of("T"))),
                Map.entry("all", RecordField.required(new TypeInline(ArrayBody.of(TypeRef.of("T"))))))));
        RecordBody record = new RecordBody(TypeChain.EMPTY, List.of(new Param("T")), RecordBody.fieldMap(
                Map.entry("meta", RecordField.required(inPlace))), List.of(), RecordExtensionType.OPEN, List.of(),
                Optional.empty());

        RecordBody meta = (RecordBody) ((TypeInline) record.fields().get("meta").type()).of();
        assertEquals(ParamRef.of("T"), meta.fields().get("cursor").type());
        assertEquals(new TypeInline(ArrayBody.of(ParamRef.of("T"))), meta.fields().get("all").type());
        assertThrows(IllegalArgumentException.class, () -> new RecordBody(TypeChain.EMPTY, List.of(new Param("U")),
                RecordBody.fieldMap(Map.entry("meta", RecordField.required(new TypeInline(meta)))), List.of(),
                RecordExtensionType.OPEN, List.of(), Optional.empty()), "T is not U's");
    }

    private static RecordBody emptyParametricRecord(List<Param> parameters) {
        return new RecordBody(TypeChain.EMPTY, parameters, new AnnotatedMap<>(), List.of(),
                RecordExtensionType.OPEN, List.of(), Optional.empty());
    }
}
