package io.ltr8.tson.compiler;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.meta.ChoiceBody;
import io.ltr8.tson.numeric.schema.ComplexType;
import io.ltr8.tson.numeric.schema.DecimalType;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.numeric.schema.FloatType;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.meta.MapBody;
import io.ltr8.tson.numeric.schema.RationalType;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TupleBody;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.meta.VoidType;
import io.ltr8.tson.uuid.schema.UuidType;
import io.ltr8.tson.schema.meta.Type;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ChoiceDisjointness#derive}: the §5.4 disjointness derivation over choice variants -- total and
 * two-valued. {@code true} exactly when every variant has a discrimination class (boolean / number / string /
 * brace / bracket) and no class appears twice; {@code false} otherwise, with no third state.
 *
 * <p>Alongside the rules, this pins the deliberate losses: value-set facts the class model does not consult
 * (separated numeric bounds, disjoint I-Regexp patterns, disjoint enum member sets, records separated by a
 * required field) all derive {@code false}, because no single form-resolution pass can act on them and the
 * labelled form (§5.11) is the recommended spelling where they arise.
 */
class ChoiceDisjointnessTest {

    private final Map<String, Top> namespace = new LinkedHashMap<>();

    private TypeRef atom(String name, Top body, String... supertypes) {
        namespace.put(name, ((Type) (body)).withSupertypes(List.of(supertypes)));
        return TypeRef.of(name);
    }

    private TypeRef product(String name, Top body) {
        namespace.put(name, body);
        return TypeRef.of(name);
    }

    private boolean disjoint(TypeRef... variants) {
        return ChoiceDisjointness.derive(new ChoiceBody(List.of(variants)), namespace,
                new ExternHops(namespace, name -> "",
                        new TsonSchemaRegistry(ProcessorConfig.defaults(), BundledLibraries.LIBRARIES)));
    }

    private static FloatType float64(boolean allowNan, boolean allowInfinity) {
        return new FloatType(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), allowNan, allowInfinity, true, true);
    }

    private TypeRef mapKeyedBy(String name, TypeRef key) {
        return product(name, new MapBody(key, TypeRef.of("text"), false, false, Optional.empty(), Optional.empty()));
    }

    private static IntegerType boundedInteger(Long min, Long max) {
        return new IntegerType(Optional.empty(), Optional.ofNullable(min).map(BigInteger::valueOf),
                Optional.empty(), Optional.ofNullable(max).map(BigInteger::valueOf), Optional.empty(),
                Optional.empty());
    }

    // ---------------------------------------------------------------- distinct classes

    @Test
    void scalarsOfDistinctClassesAreDisjoint() {
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        assertTrue(disjoint(i, t));
    }

    @Test
    void aContainerAndAScalarAreDisjoint() {
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef p = product("point", RecordBody.of(RecordBody.fieldMap()));
        assertTrue(disjoint(i, p));
    }

    @Test
    void aBraceAndABracketVariantAreDisjoint() {
        atom("text", TextType.UNCONSTRAINED);
        TypeRef record = product("point", RecordBody.of(RecordBody.fieldMap()));
        TypeRef array = product("names", new ArrayBody(TypeRef.of("text"), false, true, false,
                Optional.empty(), Optional.empty()));
        assertTrue(disjoint(record, array));
    }

    /** An enum's class is its members' shared base-type class, so {@code [true false]} occupies boolean. */
    @Test
    void aBooleanMemberedEnumOccupiesTheBooleanClass() {
        TypeRef flag = atom("flag", new EnumBody(List.of("true", "false")));
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        assertTrue(disjoint(flag, i, t));
    }

    @Test
    void oneSameClassPairMakesTheWholeChoiceNotDisjoint() {
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        TypeRef u = atom("id", new UuidType(Optional.empty()));
        // integer vs text: distinct; but uuid and text are both string-class -> whole choice false.
        assertFalse(disjoint(i, t, u));
    }

    // ---------------------------------------------------------------- one number class

    /**
     * The headline rule: every numeric family is one class, so separated bounds prove nothing -- recovering
     * positive from negative would take the type-directed second inspection [TSON-DATA] §2.4 forbids.
     */
    @Test
    void sameFamilyNumericsWithSeparatedBoundsAreNotDisjoint() {
        atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef positive = atom("positive_integer", boundedInteger(1L, null), "integer");
        TypeRef negative = atom("negative_integer", boundedInteger(null, -1L), "integer");
        assertFalse(disjoint(positive, negative));
    }

    @Test
    void differentNumericFamiliesShareTheNumberClass() {
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef d = atom("decimal", new DecimalType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
        assertFalse(disjoint(i, d));
    }

    /** IS-A needs no rule of its own: a subtype shares its supertype's class, so same-class catches it. */
    @Test
    void isaVariantsAreNotDisjoint() {
        atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef positive = atom("positive_integer", boundedInteger(1L, null), "integer");
        assertFalse(disjoint(positive, TypeRef.of("integer")));
    }

    // ---------------------------------------------------------------- one string class

    @Test
    void stringFormAtomFamiliesShareTheStringClass() {
        TypeRef u = atom("id", new UuidType(Optional.empty()));
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        assertFalse(disjoint(u, t));
    }

    /** Pattern-separated texts are a value-set fact the class model deliberately does not consult. */
    @Test
    void textAtomsWithDisjointPatternsAreNotDisjoint() {
        TypeRef letters = atom("code", new TextType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of("[a-z]+")));
        TypeRef digits = atom("tag", new TextType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of("[0-9]+")));
        assertFalse(disjoint(letters, digits));
    }

    /** Disjoint member sets are equally out of reach: two name-membered enums are both string-class. */
    @Test
    void enumsWithDisjointMemberSetsAreNotDisjoint() {
        TypeRef warm = atom("warm", new EnumBody(List.of("red", "orange")));
        TypeRef cool = atom("cool", new EnumBody(List.of("blue", "green")));
        assertFalse(disjoint(warm, cool));
    }

    // ---------------------------------------------------------------- one brace class, one bracket class

    /** Records separated by a required field are separated as value sets, but not by their wire form. */
    @Test
    void twoRecordsAreNotDisjointHoweverTheirFieldsDiffer() {
        atom("text", TextType.UNCONSTRAINED);
        TypeRef circle = product("circle", RecordBody.of(RecordBody.fieldMap(
                Map.entry("radius", RecordField.required(TypeRef.of("text"))))));
        TypeRef square = product("square", RecordBody.of(RecordBody.fieldMap(
                Map.entry("side", RecordField.required(TypeRef.of("text"))))));
        assertFalse(disjoint(circle, square));
    }

    /** {@code {}} is an empty record and an empty map alike, so the two share the brace class. */
    @Test
    void aRecordAndAMapAreNotDisjoint() {
        atom("text", TextType.UNCONSTRAINED);
        TypeRef record = product("point", RecordBody.of(RecordBody.fieldMap()));
        TypeRef map = product("lookup", new MapBody(TypeRef.of("text"), TypeRef.of("text"), false, false,
                Optional.empty(), Optional.empty()));
        assertFalse(disjoint(record, map));
    }

    @Test
    void anArrayAndATupleAreNotDisjoint() {
        atom("text", TextType.UNCONSTRAINED);
        TypeRef array = product("names", new ArrayBody(TypeRef.of("text"), false, true, false,
                Optional.empty(), Optional.empty()));
        TypeRef tuple = product("pair", new TupleBody(List.of()));
        assertFalse(disjoint(array, tuple));
    }

    /** A rational and a complex are carried as strings, so each is string-class beside a number and beside a text. */
    @Test
    void aRationalAndAComplexAreStringClass() {
        TypeRef i = atom("int32", boundedInteger(-2_147_483_648L, 2_147_483_647L));
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        TypeRef r = atom("rational", RationalType.UNCONSTRAINED);
        TypeRef c = atom("complex", ComplexType.UNCONSTRAINED);
        assertTrue(disjoint(r, i));
        assertTrue(disjoint(c, i));
        assertFalse(disjoint(r, t));
        assertFalse(disjoint(c, t));
        assertFalse(disjoint(r, c));
    }

    // ---------------------------------------------------------------- classless variants

    /** A float is carried as a number or a string whatever its facets, so it has no class, narrowed or not. */
    @Test
    void anApproximateAtomHasNoClassWhateverItsFacets() {
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        assertFalse(disjoint(atom("float64", float64(true, true)), t));
        assertFalse(disjoint(atom("strict", float64(false, false)), t));
        assertFalse(disjoint(atom("strict", float64(false, false)), i));
        assertFalse(disjoint(atom("nan_only", float64(true, false)), t));
        assertFalse(disjoint(atom("inf_only", float64(false, true)), t));
    }

    /**
     * [TSON-SCHEMA] §5.4: a map has the brace class only when its key type is one a single scalar token denotes
     * -- an atom or an enum, {@code value} and {@code void} excepted. A compound key has no single-token spelling.
     */
    @Test
    void aMapKeyedByACompoundTypeHasNoClass() {
        atom("text", TextType.UNCONSTRAINED);
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef point = product("point", RecordBody.of(RecordBody.fieldMap()));
        TypeRef colour = atom("colour", new EnumBody(List.of("red", "green")));
        TypeRef nothing = atom("void", new VoidType());
        namespace.put("text_alias", new io.ltr8.tson.schema.meta.Alias(TypeRef.of("text")));
        assertFalse(disjoint(mapKeyedBy("by_point", point), i));
        assertTrue(disjoint(mapKeyedBy("by_text", TypeRef.of("text")), i));
        assertTrue(disjoint(mapKeyedBy("by_alias", TypeRef.of("text_alias")), i));
        assertTrue(disjoint(mapKeyedBy("by_colour", colour), i));
        assertFalse(disjoint(mapKeyedBy("by_void", nothing), i));
    }

    /** An identifier is a text family, so it is string-class and apart from a number. */
    @Test
    void anIdentifierVariantIsStringClass() {
        TypeRef id = atom("meta.identifier", IdentifierType.IDENTIFIER);
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        assertTrue(disjoint(id, i));
        assertFalse(disjoint(id, t));
    }

    @Test
    void aMixedClassEnumMakesTheChoiceNotDisjoint() {
        TypeRef mixed = atom("mixed", new EnumBody(List.of("true", "red")));
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        assertFalse(disjoint(mixed, i));
    }

    @Test
    void anUnresolvedVariantMakesTheChoiceNotDisjoint() {
        TypeRef i = atom("integer", IntegerType.UNCONSTRAINED);
        assertFalse(disjoint(i, TypeRef.of("missing")));
    }

    /** A nested choice spans classes, so it has none of its own -- the outer tag stays required. */
    @Test
    void aNestedChoiceVariantMakesTheChoiceNotDisjoint() {
        atom("integer", IntegerType.UNCONSTRAINED);
        atom("text", TextType.UNCONSTRAINED);
        namespace.put("inner", new ChoiceBody(List.of(TypeRef.of("integer"), TypeRef.of("text"))));
        TypeRef record = product("point", RecordBody.of(RecordBody.fieldMap()));
        assertFalse(disjoint(TypeRef.of("inner"), record));
    }

    // ---------------------------------------------------------------- references

    /** §8.3 makes an alias and its target one type, so a variant classifies through its alias chain. */
    @Test
    void anAliasVariantClassifiesAsItsTarget() {
        atom("integer", IntegerType.UNCONSTRAINED);
        namespace.put("my_int", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("integer")));
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        assertTrue(disjoint(TypeRef.of("my_int"), t));
        assertFalse(disjoint(TypeRef.of("my_int"), TypeRef.of("integer")));
    }

    @Test
    void anAliasCycleHasNoClassSoItsChoiceIsNotDisjoint() {
        namespace.put("a", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("b")));
        namespace.put("b", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("a")));
        TypeRef t = atom("text", TextType.UNCONSTRAINED);
        assertFalse(disjoint(TypeRef.of("a"), t));
    }
}
