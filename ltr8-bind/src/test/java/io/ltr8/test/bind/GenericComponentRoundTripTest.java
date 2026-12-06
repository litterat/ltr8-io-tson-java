/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.test.bind;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.examples.mapper.ArrayMapper;
import io.ltr8.bind.examples.mapper.MapMapper;
import io.ltr8.test.data.GenericComponents.CtorArray;
import io.ltr8.test.data.GenericComponents.CtorBare;
import io.ltr8.test.data.GenericComponents.CtorList;
import io.ltr8.test.data.GenericComponents.CtorListArray;
import io.ltr8.test.data.GenericComponents.FieldAccessorBare;
import io.ltr8.test.data.GenericComponents.HoldsAllNamed;
import io.ltr8.test.data.GenericComponents.HoldsArrayElements;
import io.ltr8.test.data.GenericComponents.HoldsBares;
import io.ltr8.test.data.GenericComponents.HoldsExtending;
import io.ltr8.test.data.GenericComponents.HoldsListArrays;
import io.ltr8.test.data.GenericComponents.HoldsProfBares;
import io.ltr8.test.data.GenericComponents.HoldsProfExtending;
import io.ltr8.test.data.GenericComponents.HoldsProfListArray;
import io.ltr8.test.data.GenericComponents.ListPairArray;
import io.ltr8.test.data.GenericComponents.ListPubArray;
import io.ltr8.test.data.GenericComponents.MergedArray;
import io.ltr8.test.data.GenericComponents.MergedBare;
import io.ltr8.test.data.GenericComponents.MergedList;
import io.ltr8.test.data.GenericComponents.NamedBare;
import io.ltr8.test.data.GenericComponents.NamedList;
import io.ltr8.test.data.GenericComponents.NamedMap;
import io.ltr8.test.data.GenericComponents.NamedOpt;
import io.ltr8.test.data.GenericComponents.PairArray;
import io.ltr8.test.data.GenericComponents.PairBare;
import io.ltr8.test.data.GenericComponents.PairList;
import io.ltr8.test.data.GenericComponents.PairListArray;
import io.ltr8.test.data.GenericComponents.PlainNamedList;
import io.ltr8.test.data.GenericComponents.ProfArray;
import io.ltr8.test.data.GenericComponents.ProfBare;
import io.ltr8.test.data.GenericComponents.ProfList;
import io.ltr8.test.data.GenericComponents.ProfMap;
import io.ltr8.test.data.GenericComponents.PubArray;
import io.ltr8.test.data.GenericComponents.PubListOfVarArrays;
import io.ltr8.test.data.GenericComponents.PubBare;
import io.ltr8.test.data.GenericComponents.PubList;
import io.ltr8.test.data.GenericComponents.PubListArray;
import io.ltr8.test.data.GenericComponents.RecArray;
import io.ltr8.test.data.GenericComponents.RecArrayOfListsOfListArrays;
import io.ltr8.test.data.GenericComponents.RecBare;
import io.ltr8.test.data.GenericComponents.RecBridged;
import io.ltr8.test.data.GenericComponents.RecGridArray;
import io.ltr8.test.data.GenericComponents.RecList;
import io.ltr8.test.data.GenericComponents.RecListArray;
import io.ltr8.test.data.GenericComponents.RecListOfListArrays;
import io.ltr8.test.data.GenericComponents.RecListOfVarArrays;
import io.ltr8.test.data.GenericComponents.RecMap;
import io.ltr8.test.data.GenericComponents.RecMapArray;
import io.ltr8.test.data.GenericComponents.RecMapKeyedByArrays;
import io.ltr8.test.data.GenericComponents.RecMapKeyedByListArrays;
import io.ltr8.test.data.GenericComponents.RecMapOfListArrays;
import io.ltr8.test.data.GenericComponents.RecMapOfVarArrays;
import io.ltr8.test.data.GenericComponents.RecNested;
import io.ltr8.test.data.GenericComponents.RecNestedArray;
import io.ltr8.test.data.GenericComponents.RecOpt;
import io.ltr8.test.data.GenericComponents.RecOptArray;
import io.ltr8.test.data.GenericComponents.RecOptList;
import io.ltr8.test.data.GenericComponents.RecOptListArray;
import io.ltr8.test.data.GenericComponents.RecOptListOfArrays;
import io.ltr8.test.data.GenericComponents.RecOptListOfListArrays;
import io.ltr8.test.data.GenericComponents.RecSetOfListArrays;
import io.ltr8.test.data.GenericComponents.TupleListArray;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A generic class held at an argument carries each component through both mappers at that argument, on every finder
 * path.
 */
class GenericComponentRoundTripTest {

	private final DataBindContext context = DataBindContext.builder().build();

	private final MapMapper maps = new MapMapper(context);

	private final ArrayMapper arrays = new ArrayMapper(context);

	@Test
	void aBareVariableAndAnArrayOfOneRoundTripAtTheArgument() {
		PubBare<String> pub = new PubBare<>();
		pub.value = "pub";
		PubArray<String> pubArray = new PubArray<>();
		pubArray.value = new String[] { "pub0", "pub1" };
		PairBare<String> pair = new PairBare<>();
		pair.setValue("pair");
		PairArray<String> pairArray = new PairArray<>();
		pairArray.setValue(new String[] { "pair0" });
		PubBare<List<String>> pubList = new PubBare<>();
		pubList.value = List.of("l0", "l1");
		HoldsBares bares = new HoldsBares(new RecBare<>("rec"), new RecArray<>(new String[] { "rec0", "rec1" }),
				new CtorBare<>("ctor"), new CtorArray<>(new String[] { "ctor0" }), new FieldAccessorBare<>("field"),
				pub, pubArray, pair, pairArray, new MergedBare<>("merged"), new MergedArray<>(new String[] { "m0" }),
				pubList);
		String expected = "rec [rec0, rec1] ctor [ctor0] field pub [pub0, pub1] pair [pair0] merged [m0] [l0, l1]";
		assertAll(() -> assertEquals(expected, values(bares)),
				() -> assertEquals(expected, values((HoldsBares) maps.toObject(HoldsBares.class, maps.toMap(bares)))),
				() -> assertEquals(expected, values(arrays.toObject(HoldsBares.class, arrays.toArray(bares)))));
	}

	@Test
	void aProfileConstructorTakesABareVariableAndAnArrayOfOneAtTheArgument() {
		DataBindContext profiled = DataBindContext.builder().profile("p").build();
		MapMapper maps = new MapMapper(profiled);
		ArrayMapper arrays = new ArrayMapper(profiled);
		HoldsProfBares bares = new HoldsProfBares(new ProfBare<>("one"), new ProfArray<>(new String[] { "two" }));
		assertAll(
				() -> assertEquals("one [two]", values((HoldsProfBares) maps.toObject(HoldsProfBares.class, maps.toMap(bares)))),
				() -> assertEquals("one [two]",
						values(arrays.toObject(HoldsProfBares.class, arrays.toArray(bares)))));
	}

	@Test
	void aParameterOnlyFieldNamesRoundTripsAtItsGenericType() {
		HoldsAllNamed named = new HoldsAllNamed(new NamedList<>(List.of("l0", "l1")), new NamedMap<>(Map.of("k", "v")),
				new NamedBare<>("bare"), new NamedOpt<>(Optional.of("opt")), new PlainNamedList(List.of("p0")));
		String expected = "[l0, l1] {k=v} bare Optional[opt] [p0]";
		assertAll(() -> assertEquals(expected, values(named)),
				() -> assertEquals(expected, values((HoldsAllNamed) maps.toObject(HoldsAllNamed.class,
						maps.toMap(named)))),
				() -> assertEquals(expected, values(arrays.toObject(HoldsAllNamed.class, arrays.toArray(named)))));
	}

	@Test
	void eachShapeRoundTripsAtAnUpperBoundedWildcardArgument() {
		PubList<String> pub = new PubList<>();
		pub.value = List.of("pub");
		PairList<String> pair = new PairList<>();
		pair.setValue(List.of("pair"));
		HoldsExtending extending = new HoldsExtending(new RecList<>(List.of("l0", "l1")), new RecMap<>(Map.of("k", "v")),
				new RecNested<>(List.of(List.of("n0"), List.of())), new RecBare<>("bare"),
				new RecArray<>(new String[] { "a0" }), new RecOpt<>(Optional.of("opt")),
				new RecOptList<>(Optional.of(List.of("o0"))), new RecBridged<>("bridged"), new CtorList<>(List.of("ctor")),
				new NamedList<>(List.of("named")), pub, pair, new MergedList<>(List.of("merged")));
		String expected = "[l0, l1] {k=v} [[n0], []] bare [a0] Optional[opt] Optional[[o0]] bridged [ctor] [named] [pub] "
				+ "[pair] [merged]";
		assertAll(() -> assertEquals(expected, values(extending)),
				() -> assertEquals(expected,
						values((HoldsExtending) maps.toObject(HoldsExtending.class, maps.toMap(extending)))),
				() -> assertEquals(expected, values(arrays.toObject(HoldsExtending.class, arrays.toArray(extending)))));
	}

	@Test
	void aProfileConstructorTakesEachShapeAtAnUpperBoundedWildcardArgument() {
		DataBindContext profiled = DataBindContext.builder().profile("p").build();
		MapMapper maps = new MapMapper(profiled);
		ArrayMapper arrays = new ArrayMapper(profiled);
		HoldsProfExtending extending = new HoldsProfExtending(new ProfList<>(List.of("l0")),
				new ProfMap<>(Map.of("k", "v")));
		assertAll(
				() -> assertEquals("[l0] {k=v}", values((HoldsProfExtending) maps.toObject(HoldsProfExtending.class,
						maps.toMap(extending)))),
				() -> assertEquals("[l0] {k=v}",
						values(arrays.toObject(HoldsProfExtending.class, arrays.toArray(extending)))));
	}

	@Test
	void anArrayOfAParameterizedTypeRoundTripsDeclaredAndAtAnArgument() {
		PubListArray pub = new PubListArray();
		pub.value = rows("pub");
		PairListArray pair = new PairListArray();
		pair.setValue(rows("pair"));
		PubArray<List<String>> pubAt = new PubArray<>();
		pubAt.value = rows("pubAt");
		PairArray<List<String>> pairAt = new PairArray<>();
		pairAt.setValue(rows("pairAt"));
		ListPubArray pubInherited = new ListPubArray();
		pubInherited.value = rows("pubInherited");
		ListPairArray pairInherited = new ListPairArray();
		pairInherited.setValue(rows("pairInherited"));
		@SuppressWarnings("unchecked")
		List<List<String>>[] nested = new List[] { List.of(List.of("n0"), List.of()), List.of() };
		@SuppressWarnings("unchecked")
		Map<String, String>[] entries = new Map[] { Map.of("k", "v"), Map.of() };
		@SuppressWarnings("unchecked")
		List<String>[][] grid = new List[][] { rows("g0", "g1"), {} };
		HoldsListArrays held = new HoldsListArrays(new RecListArray(rows("rec", "")), new RecNestedArray(nested),
				new RecMapArray(entries), new RecGridArray(grid), new RecOptListArray(Optional.of(rows("opt"))),
				new CtorListArray(rows("ctor")), pub, pair, new RecArray<>(rows("recAt")), new CtorArray<>(rows("ctorAt")),
				pubAt, pairAt, new MergedArray<>(rows("mergedAt")), new RecOptArray<>(Optional.of(rows("optAt"))),
				pubInherited, pairInherited, new TupleListArray(rows("tuple"), 1));
		String expected = "[[rec], []] [[[n0], []], []] [{k=v}, {}] [[[g0], [g1]], []] [[opt]] [[ctor]] [[pub]] [[pair]] "
				+ "[[recAt]] [[ctorAt]] [[pubAt]] [[pairAt]] [[mergedAt]] [[optAt]] [[pubInherited]] [[pairInherited]] "
				+ "[[tuple]]";
		assertAll(() -> assertEquals(expected, values(held)),
				() -> assertEquals(expected,
						values((HoldsListArrays) maps.toObject(HoldsListArrays.class, maps.toMap(held)))),
				() -> assertEquals(expected, values(arrays.toObject(HoldsListArrays.class, arrays.toArray(held)))));
	}

	@Test
	void aProfileConstructorTakesAnArrayOfAParameterizedTypeAtTheArgument() {
		DataBindContext profiled = DataBindContext.builder().profile("p").build();
		MapMapper maps = new MapMapper(profiled);
		ArrayMapper arrays = new ArrayMapper(profiled);
		HoldsProfListArray held = new HoldsProfListArray(new ProfArray<>(rows("a", "b")));
		assertAll(
				() -> assertEquals("[[a], [b]]", Arrays.deepToString(((HoldsProfListArray) maps.toObject(
						HoldsProfListArray.class, maps.toMap(held))).array().value())),
				() -> assertEquals("[[a], [b]]", Arrays.deepToString(arrays.toObject(HoldsProfListArray.class,
						arrays.toArray(held)).array().value())));
	}

	@Test
	void anArrayOfAParameterizedTypeRoundTripsAsAnElementAKeyAndAValue() {
		PubListOfVarArrays<List<String>> pubAt = new PubListOfVarArrays<>();
		pubAt.value = Collections.singletonList(rows("pubAt"));
		@SuppressWarnings("unchecked")
		List<List<String>[]>[] grid = new List[] { List.of(rows("g0", "g1"), rows()), List.of() };
		HoldsArrayElements held = new HoldsArrayElements(new RecListOfListArrays(List.of(rows("l0", ""), rows())),
				new RecSetOfListArrays(Collections.singleton(rows("s0"))), new RecArrayOfListsOfListArrays(grid),
				new RecMapOfListArrays(Map.of("k", rows("v"))),
				new RecMapKeyedByListArrays(Map.of(rows("k0", ""), "v0")),
				new RecOptListOfListArrays(Optional.of(Collections.singletonList(rows("opt")))),
				new RecOptListOfArrays(Optional.of(List.<String[]>of(new String[] { "oa0", "oa1" }))),
				new RecListOfVarArrays<>(Collections.singletonList(rows("listAt"))),
				new RecMapOfVarArrays<>(Map.of("k", rows("mapAt"))),
				pubAt, new RecList<>(Collections.singletonList(rows("listOf"))),
				new RecList<>(List.<String[]>of(new String[] { "a0", "a1" })), new RecMap<>(Map.of("k", rows("mapOf"))));
		String expected = "[List[[l0], []], List[]] [List[[s0]]] List[[List[[g0], [g1]], List[]], []] {k=List[[v]]} "
				+ "{List[[k0], []]=v0} [List[[opt]]] [String[oa0, oa1]] [List[[listAt]]] {k=List[[mapAt]]} "
				+ "[List[[pubAt]]] [List[[listOf]]] [String[a0, a1]] {k=List[[mapOf]]}";
		assertAll(() -> assertEquals(expected, values(held)),
				() -> assertEquals(expected,
						values((HoldsArrayElements) maps.toObject(HoldsArrayElements.class, maps.toMap(held)))),
				() -> assertEquals(expected, values(arrays.toObject(HoldsArrayElements.class, arrays.toArray(held)))));
	}

	/** An array key is hashed by its identity, so the map read back is compared by its entries. */
	@Test
	void aMapKeyedByAnArrayRoundTripsThroughBothMappers() {
		RecMapKeyedByArrays keyed = new RecMapKeyedByArrays(Map.of(new String[] { "k0", "k1" }, "v"));
		assertAll(() -> assertEquals("{String[k0, k1]=v}", deep(keyed.value())),
				() -> assertEquals("{String[k0, k1]=v}", deep(((RecMapKeyedByArrays) maps.toObject(RecMapKeyedByArrays.class,
						maps.toMap(keyed))).value())),
				() -> assertEquals("{String[k0, k1]=v}",
						deep(arrays.toObject(RecMapKeyedByArrays.class, arrays.toArray(keyed)).value())));
	}

	/** Each value of {@code held}, with every array spelled out at any depth after its component class. */
	private static String values(HoldsArrayElements held) {
		return Stream.of(held.list().value(), held.set().value(), held.grid().value(), held.values().value(),
				held.keys().value(), held.opt().value().orElseThrow(), held.optArrays().value().orElseThrow(),
				held.listAt().value(), held.mapAt().value(), held.pubAt().value, held.listOfArgument().value(),
				held.listOfArrayArgument().value(), held.mapOfArgument().value())
				.map(GenericComponentRoundTripTest::deep).collect(Collectors.joining(" "));
	}

	private static String deep(Object value) {
		return switch (value) {
			case Object[] array -> Arrays.stream(array).map(GenericComponentRoundTripTest::deep)
					.collect(Collectors.joining(", ", array.getClass().getComponentType().getSimpleName() + "[", "]"));
			case Collection<?> collection -> collection.stream().map(GenericComponentRoundTripTest::deep)
					.collect(Collectors.joining(", ", "[", "]"));
			case Map<?, ?> map -> map.entrySet().stream()
					.map(entry -> deep(entry.getKey()) + "=" + deep(entry.getValue()))
					.collect(Collectors.joining(", ", "{", "}"));
			default -> String.valueOf(value);
		};
	}

	/** A one-element list of each of {@code rows}, or an empty list where one is empty. */
	@SuppressWarnings("unchecked")
	private static List<String>[] rows(String... rows) {
		return Arrays.stream(rows).map(row -> row.isEmpty() ? List.of() : List.of(row)).toArray(List[]::new);
	}

	private static String values(HoldsListArrays held) {
		return Arrays.stream(new Object[][] { held.rec().value(), held.nested().value(), held.maps().value(),
				held.grid().value(), held.opt().value().orElseThrow(), held.ctor().getValue(), held.pub().value,
				held.pair().getValue(), held.recAt().value(), held.ctorAt().getValue(), held.pubAt().value,
				held.pairAt().getValue(), held.mergedAt().getValue(), held.optAt().value().orElseThrow(),
				held.pubInherited().value, held.pairInherited().getValue(), held.tuple().value() })
				.map(Arrays::deepToString).collect(Collectors.joining(" "));
	}

	private static String values(HoldsExtending held) {
		return String.join(" ", held.list().value().toString(), held.map().value().toString(),
				held.nested().value().toString(), held.bare().value(), Arrays.toString(held.array().value()),
				held.opt().value().toString(), held.optList().value().toString(), held.bridged().value(),
				held.ctor().getValue().toString(), held.named().getValue().toString(), held.pub().value.toString(),
				held.pair().getValue().toString(), held.merged().getValue().toString());
	}

	private static String values(HoldsProfExtending held) {
		return held.list().value() + " " + held.map().value();
	}

	private static String values(HoldsAllNamed named) {
		return String.join(" ", named.list().getValue().toString(), named.map().getValue().toString(),
				named.bare().getValue(), named.opt().getValue().toString(), named.plain().getValue().toString());
	}

	private static String values(HoldsBares bares) {
		return String.join(" ", bares.rec().value(), Arrays.toString(bares.recArray().value()),
				bares.ctor().getValue(), Arrays.toString(bares.ctorArray().getValue()), bares.fieldAccessor().value(),
				bares.pub().value, Arrays.toString(bares.pubArray().value), bares.pair().getValue(),
				Arrays.toString(bares.pairArray().getValue()), bares.merged().getValue(),
				Arrays.toString(bares.mergedArray().getValue()), bares.pubList().value.toString());
	}

	private static String values(HoldsProfBares bares) {
		return bares.bare().value() + " " + Arrays.toString(bares.array().value());
	}
}
