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
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassTuple;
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
import io.ltr8.test.data.GenericComponents.PubBare;
import io.ltr8.test.data.GenericComponents.PubList;
import io.ltr8.test.data.GenericComponents.PubListArray;
import io.ltr8.test.data.GenericComponents.PubListOfVarArrays;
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
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A generic class held at an argument has handles at that argument on every finder path: its accessor reads a value
 * of the argument's type and its constructor, through a setter where the class has one, takes that value as it is.
 * The type each path describes is {@link GenericComponentTypeTest}'s.
 */
class GenericComponentHandleTest {

	private final DataBindContext context = DataBindContext.builder().build();

	private final DataBindContext profiled = DataBindContext.builder().profile("p").build();

	@Test
	void aBareVariableAndAnArrayOfOneAreCarriedAtTheArgument() throws Throwable {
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
		MergedArray<String> merged = new MergedArray<>(new String[] { "m0" });

		assertEachCarries(context, HoldsBares.class,
				new RecBare<>("rec"), "rec",
				new RecArray<>(new String[] { "rec0", "rec1" }), new String[] { "rec0", "rec1" },
				new CtorBare<>("ctor"), "ctor",
				new CtorArray<>(new String[] { "ctor0" }), new String[] { "ctor0" },
				new FieldAccessorBare<>("field"), "field",
				pub, "pub",
				pubArray, pubArray.value,
				pair, "pair",
				pairArray, pairArray.getValue(),
				new MergedBare<>("merged"), "merged",
				merged, merged.getValue(),
				pubList, pubList.value);
	}

	@Test
	void aProfileConstructorTakesABareVariableAndAnArrayOfOneAtTheArgument() throws Throwable {
		assertEachCarries(profiled, HoldsProfBares.class,
				new ProfBare<>("one"), "one",
				new ProfArray<>(new String[] { "two" }), new String[] { "two" });
	}

	@Test
	void aParameterOnlyFieldNamesItsComponentAtItsGenericType() throws Throwable {
		assertEachCarries(context, HoldsAllNamed.class,
				new NamedList<>(List.of("l0", "l1")), List.of("l0", "l1"),
				new NamedMap<>(Map.of("k", "v")), Map.of("k", "v"),
				new NamedBare<>("bare"), "bare",
				new NamedOpt<>(Optional.of("opt")), "opt",
				new PlainNamedList(List.of("p0")), List.of("p0"));
	}

	@Test
	void eachShapeIsCarriedAtAnUpperBoundedWildcardArgument() throws Throwable {
		PubList<String> pub = new PubList<>();
		pub.value = List.of("pub");
		PairList<String> pair = new PairList<>();
		pair.setValue(List.of("pair"));

		assertEachCarries(context, HoldsExtending.class,
				new RecList<>(List.of("l0", "l1")), List.of("l0", "l1"),
				new RecMap<>(Map.of("k", "v")), Map.of("k", "v"),
				new RecNested<>(List.of(List.of("n0"), List.of())), List.of(List.of("n0"), List.of()),
				new RecBare<>("bare"), "bare",
				new RecArray<>(new String[] { "a0" }), new String[] { "a0" },
				new RecOpt<>(Optional.of("opt")), "opt",
				new RecOptList<>(Optional.of(List.of("o0"))), List.of("o0"),
				new RecBridged<>("bridged"), "bridged",
				new CtorList<>(List.of("ctor")), List.of("ctor"),
				new NamedList<>(List.of("named")), List.of("named"),
				pub, pub.value,
				pair, pair.getValue(),
				new MergedList<>(List.of("merged")), List.of("merged"));
	}

	@Test
	void aProfileConstructorTakesEachShapeAtAnUpperBoundedWildcardArgument() throws Throwable {
		assertEachCarries(profiled, HoldsProfExtending.class,
				new ProfList<>(List.of("l0")), List.of("l0"),
				new ProfMap<>(Map.of("k", "v")), Map.of("k", "v"));
	}

	@Test
	void anArrayOfAParameterizedTypeIsCarriedDeclaredAndAtAnArgument() throws Throwable {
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
		List<String>[] rec = rows("rec", "");
		List<String>[] opt = rows("opt");
		List<String>[] ctor = rows("ctor");
		List<String>[] recAt = rows("recAt");
		List<String>[] ctorAt = rows("ctorAt");
		List<String>[] mergedAt = rows("mergedAt");
		List<String>[] optAt = rows("optAt");
		List<String>[] tuple = rows("tuple");
		TupleListArray tupled = new TupleListArray(tuple, 1);

		DataClassRecord holder = assertEachCarries(context, HoldsListArrays.class,
				new RecListArray(rec), rec,
				new RecNestedArray(nested), nested,
				new RecMapArray(entries), entries,
				new RecGridArray(grid), grid,
				new RecOptListArray(Optional.of(opt)), opt,
				new CtorListArray(ctor), ctor,
				pub, pub.value,
				pair, pair.getValue(),
				new RecArray<>(recAt), recAt,
				new CtorArray<>(ctorAt), ctorAt,
				pubAt, pubAt.value,
				pairAt, pairAt.getValue(),
				new MergedArray<>(mergedAt), mergedAt,
				new RecOptArray<>(Optional.of(optAt)), optAt,
				pubInherited, pubInherited.value,
				pairInherited, pairInherited.getValue(),
				tupled, tuple);

		DataClassTuple described = assertInstanceOf(DataClassTuple.class, holder.fields()[16].dataClass());
		assertAll(
				() -> assertEquals(List[].class, described.elements()[0].dataClass().typeClass()),
				() -> assertSame(tuple, described.elements()[0].accessor().invoke(tupled)),
				() -> assertEquals(tupled, described.constructor().invoke(new Object[] { tuple, 1 })));
	}

	@Test
	void aProfileConstructorTakesAnArrayOfAParameterizedTypeAtTheArgument() throws Throwable {
		List<String>[] value = rows("a", "b");
		assertEachCarries(profiled, HoldsProfListArray.class, new ProfArray<>(value), value);
	}

	/**
	 * An array of a parameterized type held as a collection's element, a map's key or value, or a variable's argument
	 * is an array of its own class, so its handles build one of that class and not of its erasure's component.
	 */
	@Test
	void anArrayOfAParameterizedTypeIsDescribedAsItsOwnClassAsAnElementAKeyAndAValue() throws Throwable {
		DataClassField[] held = ((DataClassRecord) context.getDescriptor(HoldsArrayElements.class)).fields();
		Function<DataClass, DataClass> element = array -> ((DataClassArray) array).arrayDataClass();
		Function<DataClass, DataClass> key = map -> ((DataClassMap) map).keyDataClass();
		Function<DataClass, DataClass> value = map -> ((DataClassMap) map).valueDataClass();

		assertAll(
				builds(List[].class, element, held, "list"),
				builds(List[].class, element, held, "set"),
				builds(List[].class, element.andThen(element), held, "grid"),
				builds(List[].class, value, held, "values"),
				builds(List[].class, key, held, "keys"),
				builds(List[].class, element, held, "opt"),
				builds(String[].class, element, held, "optArrays"),
				builds(List[].class, element, held, "listAt"),
				builds(List[].class, value, held, "mapAt"),
				builds(List[].class, element, held, "pubAt"),
				builds(List[].class, element, held, "listOfArgument"),
				builds(String[].class, element, held, "listOfArrayArgument"),
				builds(List[].class, value, held, "mapOfArgument"));
	}

	@Test
	void aComponentHoldingAnArrayOfAParameterizedTypeAsAnElementIsCarriedAsItIs() throws Throwable {
		PubListOfVarArrays<List<String>> pubAt = new PubListOfVarArrays<>();
		pubAt.value = Collections.singletonList(rows("pubAt"));
		@SuppressWarnings("unchecked")
		List<List<String>[]>[] grid = new List[] { List.of(rows("g0", "g1"), rows()), List.of() };
		List<List<String>[]> list = List.of(rows("l0", ""), rows());
		List<List<String>[]> opt = Collections.singletonList(rows("opt"));
		List<String[]> optArrays = List.<String[]>of(new String[] { "oa0", "oa1" });

		assertEachCarries(context, HoldsArrayElements.class,
				new RecListOfListArrays(list), list,
				new RecSetOfListArrays(Collections.singleton(rows("s0"))), null,
				new RecArrayOfListsOfListArrays(grid), grid,
				new RecMapOfListArrays(Map.of("k", rows("v"))), null,
				new RecMapKeyedByListArrays(Map.of(rows("k0", ""), "v0")), null,
				new RecOptListOfListArrays(Optional.of(opt)), opt,
				new RecOptListOfArrays(Optional.of(optArrays)), optArrays,
				new RecListOfVarArrays<>(Collections.singletonList(rows("listAt"))), null,
				new RecMapOfVarArrays<>(Map.of("k", rows("mapAt"))), null,
				pubAt, pubAt.value,
				new RecList<>(Collections.singletonList(rows("listOf"))), null,
				new RecList<>(List.<String[]>of(new String[] { "a0", "a1" })), null,
				new RecMap<>(Map.of("k", rows("mapOf"))), null);
	}

	/** An array key is hashed by its identity, so the key handle must give back the very array put. */
	@Test
	void aMapKeyedByAnArrayKeepsEachKeyAsItIs() throws Throwable {
		DataClassMap map = assertInstanceOf(DataClassMap.class,
				((DataClassRecord) context.getDescriptor(RecMapKeyedByArrays.class)).fields()[0].dataClass());
		String[] key = { "k0", "k1" };

		Object built = map.constructor().invoke(1);
		map.put().invoke(built, key, "v");
		Object entry = map.next().invoke(map.iterator().invoke(built));
		assertAll(
				() -> assertEquals(String[].class, map.keyDataClass().typeClass()),
				() -> assertSame(key, map.key().invoke(entry)),
				() -> assertEquals("v", map.value().invoke(entry)));
	}

	/**
	 * {@code holderClass} built through its constructor from {@code pairs}' components, each followed by the value
	 * its one field holds, or {@code null} where the value is the one read from the component itself. Each holder
	 * field reads its component back, and each component's field reads its value and its constructor takes it back as
	 * it is. A tuple component is carried by its first element.
	 */
	private static DataClassRecord assertEachCarries(DataBindContext context, Class<?> holderClass, Object... pairs)
			throws Throwable {
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(holderClass);
		Object[] components = new Object[pairs.length / 2];
		for (int x = 0; x < components.length; x++) {
			components[x] = pairs[2 * x];
		}
		Object held = holder.constructor().invoke(components);

		List<Executable> checks = new ArrayList<>();
		for (int x = 0; x < components.length; x++) {
			DataClassField field = holder.fields()[x];
			Object component = components[x];
			Object value = pairs[2 * x + 1];
			checks.add(() -> assertSame(component, field.get(held), field.name()));
			if (field.dataClass() instanceof DataClassRecord record) {
				checks.add(() -> assertCarries(record, component, value));
			}
		}
		assertAll(checks);
		return holder;
	}

	/** The record's one field reads {@code value} from {@code component}, and its constructor takes it back. */
	private static void assertCarries(DataClassRecord record, Object component, Object value) throws Throwable {
		DataClassField field = record.fields()[0];
		Object read = field.get(component);
		Object expected = value != null ? value : read;
		String name = record.typeClass().getSimpleName();

		assertNotEquals(Object.class, field.dataClass().typeClass(), name);
		assertTrue(field.dataClass().typeClass().isInstance(read), name);
		assertTrue(Objects.deepEquals(expected, read), name);
		Object rebuilt = record.constructor().invoke(new Object[] { read });
		assertTrue(Objects.deepEquals(expected, field.get(rebuilt)), name);
	}

	/** The descriptor {@code path} reaches from {@code name}'s value field is an array of {@code arrayClass}. */
	private static Executable builds(Class<?> arrayClass, Function<DataClass, DataClass> path, DataClassField[] held,
			String name) {
		return () -> {
			DataClassField field = Arrays.stream(held).filter(at -> at.name().equals(name)).findFirst().orElseThrow();
			DataClass component = ((DataClassRecord) field.dataClass()).fields()[0].dataClass();
			DataClassArray array = assertInstanceOf(DataClassArray.class, path.apply(component), name);
			assertEquals(arrayClass, array.typeClass(), name);
			assertEquals(arrayClass, array.constructor().invoke(0).getClass(), name);
		};
	}

	/** A one-element list of each of {@code rows}, or an empty list where one is empty. */
	@SuppressWarnings("unchecked")
	private static List<String>[] rows(String... rows) {
		return Arrays.stream(rows).map(row -> row.isEmpty() ? List.of() : List.of(row)).toArray(List[]::new);
	}
}
