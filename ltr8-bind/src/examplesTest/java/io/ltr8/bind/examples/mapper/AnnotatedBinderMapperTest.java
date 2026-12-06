/*
 * Copyright (c) 2020, Litterat Pty Ltd. All Rights Reserved.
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
package io.ltr8.bind.examples.mapper;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.test.bind.AnnotatedBinderTest.Boxed;
import io.ltr8.test.bind.AnnotatedBinderTest.BoxedRows;
import io.ltr8.test.bind.AnnotatedBinderTest.BoxedVariable;
import io.ltr8.test.bind.AnnotatedBinderTest.BoxedVariableArray;
import io.ltr8.test.bind.AnnotatedBinderTest.HoldsBoxedVariables;
import io.ltr8.test.bind.AnnotatedBinderTest.HoldsInside;
import io.ltr8.test.bind.AnnotatedBinderTest.Inside;
import io.ltr8.test.bind.AnnotatedBinderTest.Item;

/**
 * Neither mapper's form has a place for annotations: a box is written as its value and read back holding none, and
 * a record's {@code Annotations} carrier takes no place and reads back empty.
 */
class AnnotatedBinderMapperTest {

	private static final Annotations NOTE = Annotations.of(List.of(Annotation.of("doc", "x")));

	private final DataBindContext context = DataBindContext.builder().build();

	private final ArrayMapper arrays = new ArrayMapper(context);

	private final MapMapper maps = new MapMapper(context);

	@Test
	void aBoxedFieldIsWrittenAsItsValueAndReadBackWithoutAnnotations() throws Throwable {
		Boxed boxed = new Boxed(Annotated.of("n", NOTE), 2);
		Boxed absent = new Boxed(null, 2);
		Boxed fromArray = arrays.toObject(Boxed.class, arrays.toArray(boxed));
		Boxed fromMap = (Boxed) maps.toObject(Boxed.class, maps.toMap(boxed));
		Assertions.assertAll(
				() -> Assertions.assertArrayEquals(new Object[] { "n", 2 }, arrays.toArray(boxed)),
				() -> Assertions.assertEquals(Map.of("name", "n", "count", 2), maps.toMap(boxed)),
				() -> Assertions.assertEquals(Annotated.of("n"), fromArray.name()),
				() -> Assertions.assertEquals(Annotated.of("n"), fromMap.name()),
				() -> Assertions.assertTrue(fromArray.name().annotations().isEmpty()),
				() -> Assertions.assertTrue(fromMap.name().annotations().isEmpty()),
				() -> Assertions.assertEquals(absent, arrays.toObject(Boxed.class, arrays.toArray(absent))),
				() -> Assertions.assertEquals(absent, maps.toObject(Boxed.class, maps.toMap(absent))));
	}

	@Test
	void aCarrierIsLeftOutOfBothMappersForms() {
		Assertions.assertAll(
				() -> Assertions.assertArrayEquals(new Object[] { "n" }, arrays.toArray(new Item(NOTE, "n"))),
				() -> Assertions.assertArrayEquals(new Object[] { "a", 2 }, arrays.toArray(new Inside("a", NOTE, 2))),
				() -> Assertions.assertArrayEquals(new Object[] { new Object[] { "a", 2 } },
						arrays.toArray(new HoldsInside(new Inside("a", NOTE, 2)))),
				() -> Assertions.assertEquals(Map.of("name", "n"), maps.toMap(new Item(NOTE, "n"))),
				() -> Assertions.assertEquals(Map.of("a", "a", "b", 2), maps.toMap(new Inside("a", NOTE, 2))),
				() -> Assertions.assertEquals(Map.of("inside", Map.of("a", "a", "b", 2)),
						maps.toMap(new HoldsInside(new Inside("a", NOTE, 2)))));
	}

	@Test
	void aCarrierReadsBackEmptyFromBothMappers() {
		Item item = new Item(Annotations.empty(), "n");
		Inside inside = new Inside("a", Annotations.empty(), 2);
		HoldsInside holds = new HoldsInside(inside);
		Assertions.assertAll(
				() -> Assertions.assertEquals(item, arrays.toObject(Item.class, arrays.toArray(new Item(NOTE, "n")))),
				() -> Assertions.assertEquals(inside,
						arrays.toObject(Inside.class, arrays.toArray(new Inside("a", NOTE, 2)))),
				() -> Assertions.assertEquals(holds,
						arrays.toObject(HoldsInside.class, arrays.toArray(new HoldsInside(new Inside("a", NOTE, 2))))),
				() -> Assertions.assertEquals(item, maps.toObject(Item.class, maps.toMap(new Item(NOTE, "n")))),
				() -> Assertions.assertEquals(inside, maps.toObject(Inside.class, maps.toMap(new Inside("a", NOTE, 2)))),
				() -> Assertions.assertEquals(holds,
						maps.toObject(HoldsInside.class, maps.toMap(new HoldsInside(new Inside("a", NOTE, 2))))),
				() -> Assertions.assertEquals(item,
						maps.toObject(Item.class, Map.of("name", "n", "meta", "matched against nothing"))));
	}

	/** An array holds one value per field on the wire, so its length leaves the carrier out. */
	@Test
	void anArrayHoldingAValueForTheCarrierIsRefused() {
		DataBindException refused = Assertions.assertThrows(DataBindException.class,
				() -> arrays.toObject(Inside.class, new Object[] { "a", null, 2 }));
		Assertions.assertEquals(Inside.class.getName() + " has 2 fields but the array has length 3",
				refused.getMessage());
	}

	@Test
	void aBoxedArrayOfAParameterizedTypeCarriesItsValueThroughBothMappers() throws Throwable {
		BoxedRows boxed = new BoxedRows(Annotated.of(rows("r0", "r1")), Annotated.of(new String[] { "c0" }));
		Assertions.assertAll(
				() -> Assertions.assertEquals("[[r0], [r1]] [c0]",
						values(arrays.toObject(BoxedRows.class, arrays.toArray(boxed)))),
				() -> Assertions.assertEquals("[[r0], [r1]] [c0]",
						values((BoxedRows) maps.toObject(BoxedRows.class, maps.toMap(boxed)))));
	}

	@Test
	void aBoxedTypeVariableCarriesTheArgumentThroughBothMappers() throws Throwable {
		HoldsBoxedVariables held = new HoldsBoxedVariables(new BoxedVariable<>(Annotated.of("t")),
				new BoxedVariable<>(Annotated.of(rows("r0"))), new BoxedVariableArray<>(Annotated.of(rows("a0", "a1"))));
		Assertions.assertAll(
				() -> Assertions.assertEquals("t [[r0]] [[a0], [a1]]",
						values(arrays.toObject(HoldsBoxedVariables.class, arrays.toArray(held)))),
				() -> Assertions.assertEquals("t [[r0]] [[a0], [a1]]",
						values((HoldsBoxedVariables) maps.toObject(HoldsBoxedVariables.class, maps.toMap(held)))));
	}

	@SuppressWarnings("unchecked")
	private static List<String>[] rows(String... rows) {
		return Arrays.stream(rows).map(List::of).toArray(List[]::new);
	}

	private static String values(BoxedRows boxed) {
		return Arrays.deepToString(boxed.rows().value()) + " " + Arrays.toString(boxed.cells().value());
	}

	private static String values(HoldsBoxedVariables held) {
		return held.text().value().value() + " " + Arrays.deepToString(held.rows().value().value()) + " "
				+ Arrays.deepToString(held.rowsAt().value().value());
	}
}
