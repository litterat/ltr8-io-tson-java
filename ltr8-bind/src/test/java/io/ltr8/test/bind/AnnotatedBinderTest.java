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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.examples.mapper.ArrayMapper;
import io.ltr8.bind.examples.mapper.MapMapper;

public class AnnotatedBinderTest {

	// Declaring a component of type Annotations is the whole opt-in -- no marker, and nothing to
	// register. Annotations is not a resolvable atom/record/etc., which is fine: RecordBinder
	// never calls context.getDescriptor() for a carrier.
	public record Item(Annotations meta, String name) {
	}

	public record TwoCarriers(Annotations a, Annotations b, String name) {
	}

	public record NoCarrier(String name) {
	}

	/** A carrier between two fields, so a value's position in an array differs from its field's index. */
	public record Inside(String a, Annotations meta, int b) {
	}

	public record HoldsInside(Inside inside) {
	}

	/** A boxed position: the annotations ride with the value, since a String has nowhere to hold them. */
	public record Boxed(Annotated<String> name, int count) {
	}

	public record BoxedRows(Annotated<List<String>[]> rows, Annotated<String[]> cells) {
	}

	public record BoxedWildcard(Annotated<? extends Number> value) {
	}

	public record BoxedAny(Annotated<?> value) {
	}

	public record BoxedVariable<T>(Annotated<T> value) {
	}

	public record BoxedVariableArray<T>(Annotated<T[]> value) {
	}

	public record HoldsBoxedVariables(BoxedVariable<String> text, BoxedVariable<List<String>[]> rows,
			BoxedVariableArray<List<String>> rowsAt) {
	}

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void theCarrierIsInferredFromItsDeclaredTypeAndSkipsDescriptorResolution() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(Item.class);

		DataClassField[] fields = descriptor.fields();
		Assertions.assertEquals(2, fields.length);

		// The record names its own carrier, so a reader asks once rather than testing every field.
		DataClassField meta = descriptor.annotationsCarrier().orElseThrow();
		Assertions.assertSame(fields[0], meta);
		Assertions.assertEquals("meta", meta.name());

		// Never bound from an authored value, so no descriptor was resolved for it -- which is what
		// lets the carrier type be one ltr8-bind knows nothing about beyond its identity.
		Assertions.assertNull(meta.dataClass());
	}

	@Test
	public void aRecordWithoutACarrierHasNone() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(NoCarrier.class);

		Assertions.assertTrue(descriptor.annotationsCarrier().isEmpty());
	}

	@Test
	public void aBoxedFieldResolvesToItsValuesDescriptor() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(Boxed.class);

		DataClassField name = descriptor.fields()[0];
		DataClassAnnotated boxed = Assertions.assertInstanceOf(DataClassAnnotated.class, name.dataClass());
		Assertions.assertEquals(String.class, boxed.valueClass().typeClass());

		// A box is not a carrier: it annotates one position, not the whole record.
		Assertions.assertTrue(descriptor.annotationsCarrier().isEmpty());
	}

	/**
	 * Metadata does not change what a value is, so two boxes holding the same value are equal however they
	 * are annotated. The map here exercises the hash contract alongside equals -- not a recommendation to key
	 * a map by a box, which {@code AnnotatedMap} exists to avoid.
	 */
	@Test
	public void aBoxProxiesEqualityAndHashToItsValue() {
		Annotations note = Annotations.of(java.util.List.of(Annotation.of("doc", "x")));

		Assertions.assertEquals(Annotated.of("a"), Annotated.of("a", note));
		Assertions.assertEquals(Annotated.of("a").hashCode(), Annotated.of("a", note).hashCode());

		java.util.Map<Annotated<String>, Integer> byName = java.util.Map.of(Annotated.of("a", note), 1);
		Assertions.assertEquals(1, byName.get(Annotated.of("a")));
	}

	/** A box is written as its value, so a read gives the value back with no annotations. */
	@Test
	public void aBoxedFieldCarriesItsValueThroughBothMappers() throws Throwable {
		Annotations note = Annotations.of(java.util.List.of(Annotation.of("doc", "x")));
		Boxed boxed = new Boxed(Annotated.of("n", note), 2);
		Boxed absent = new Boxed(null, 2);
		ArrayMapper arrays = new ArrayMapper(context);
		MapMapper maps = new MapMapper(context);
		Boxed fromArray = arrays.toObject(Boxed.class, arrays.toArray(boxed));
		Boxed fromMap = (Boxed) maps.toObject(Boxed.class, maps.toMap(boxed));
		Assertions.assertAll(
				() -> Assertions.assertArrayEquals(new Object[] { "n", 2 }, arrays.toArray(boxed)),
				() -> Assertions.assertEquals(java.util.Map.of("name", "n", "count", 2), maps.toMap(boxed)),
				() -> Assertions.assertEquals(Annotated.of("n"), fromArray.name()),
				() -> Assertions.assertEquals(Annotated.of("n"), fromMap.name()),
				() -> Assertions.assertTrue(fromArray.name().annotations().isEmpty()),
				() -> Assertions.assertTrue(fromMap.name().annotations().isEmpty()),
				() -> Assertions.assertEquals(absent, arrays.toObject(Boxed.class, arrays.toArray(absent))),
				() -> Assertions.assertEquals(absent, maps.toObject(Boxed.class, maps.toMap(absent))));
	}

	/** The carrier is not on the wire: both mappers write the record without it and read it back empty. */
	@Test
	public void aCarrierIsLeftOutOfBothMappersForms() throws Throwable {
		Annotations note = Annotations.of(java.util.List.of(Annotation.of("doc", "x")));
		ArrayMapper arrays = new ArrayMapper(context);
		MapMapper maps = new MapMapper(context);
		Assertions.assertAll(
				() -> Assertions.assertArrayEquals(new Object[] { "n" }, arrays.toArray(new Item(note, "n"))),
				() -> Assertions.assertArrayEquals(new Object[] { "a", 2 }, arrays.toArray(new Inside("a", note, 2))),
				() -> Assertions.assertArrayEquals(new Object[] { new Object[] { "a", 2 } },
						arrays.toArray(new HoldsInside(new Inside("a", note, 2)))),
				() -> Assertions.assertEquals(java.util.Map.of("name", "n"), maps.toMap(new Item(note, "n"))),
				() -> Assertions.assertEquals(java.util.Map.of("a", "a", "b", 2), maps.toMap(new Inside("a", note, 2))),
				() -> Assertions.assertEquals(java.util.Map.of("inside", java.util.Map.of("a", "a", "b", 2)),
						maps.toMap(new HoldsInside(new Inside("a", note, 2)))));
	}

	@Test
	public void aCarrierReadsBackEmptyFromBothMappers() throws Throwable {
		Annotations note = Annotations.of(java.util.List.of(Annotation.of("doc", "x")));
		ArrayMapper arrays = new ArrayMapper(context);
		MapMapper maps = new MapMapper(context);
		Item item = new Item(Annotations.empty(), "n");
		Inside inside = new Inside("a", Annotations.empty(), 2);
		HoldsInside holds = new HoldsInside(inside);
		Assertions.assertAll(
				() -> Assertions.assertEquals(item, arrays.toObject(Item.class, arrays.toArray(new Item(note, "n")))),
				() -> Assertions.assertEquals(inside,
						arrays.toObject(Inside.class, arrays.toArray(new Inside("a", note, 2)))),
				() -> Assertions.assertEquals(holds,
						arrays.toObject(HoldsInside.class, arrays.toArray(new HoldsInside(new Inside("a", note, 2))))),
				() -> Assertions.assertEquals(item, maps.toObject(Item.class, maps.toMap(new Item(note, "n")))),
				() -> Assertions.assertEquals(inside, maps.toObject(Inside.class, maps.toMap(new Inside("a", note, 2)))),
				() -> Assertions.assertEquals(holds,
						maps.toObject(HoldsInside.class, maps.toMap(new HoldsInside(new Inside("a", note, 2))))),
				() -> Assertions.assertEquals(item,
						maps.toObject(Item.class, java.util.Map.of("name", "n", "meta", "matched against nothing"))));
	}

	/** An array holds one value per field on the wire, so its length leaves the carrier out. */
	@Test
	public void anArrayHoldingAValueForTheCarrierIsRefused() {
		ArrayMapper arrays = new ArrayMapper(context);
		DataBindException refused = Assertions.assertThrows(DataBindException.class,
				() -> arrays.toObject(Inside.class, new Object[] { "a", null, 2 }));
		Assertions.assertEquals(Inside.class.getName() + " has 2 fields but the array has length 3",
				refused.getMessage());
	}

	/** A box holds a generic array as a component does, and carries it through both mappers. */
	@Test
	public void aBoxedArrayOfAParameterizedTypeCarriesItsValueThroughBothMappers() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(BoxedRows.class);
		DataClassAnnotated rows = Assertions.assertInstanceOf(DataClassAnnotated.class,
				descriptor.fields()[0].dataClass());
		DataClassArray array = Assertions.assertInstanceOf(DataClassArray.class, rows.valueClass());
		Assertions.assertEquals(List[].class, array.typeClass());
		Assertions.assertEquals(List.class, array.arrayDataClass().typeClass());
		BoxedRows boxed = new BoxedRows(Annotated.of(rows("r0", "r1")), Annotated.of(new String[] { "c0" }));
		ArrayMapper arrays = new ArrayMapper(context);
		MapMapper maps = new MapMapper(context);
		Assertions.assertAll(
				() -> Assertions.assertEquals("[[r0], [r1]] [c0]", values(boxed)),
				() -> Assertions.assertEquals("[[r0], [r1]] [c0]", values(arrays.toObject(BoxedRows.class,
						arrays.toArray(boxed)))),
				() -> Assertions.assertEquals("[[r0], [r1]] [c0]", values((BoxedRows) maps.toObject(BoxedRows.class,
						maps.toMap(boxed)))));
	}

	/** A variable bound by the class's description boxes the argument, an array of one included. */
	@Test
	public void aBoxedTypeVariableCarriesTheArgumentThroughBothMappers() throws Throwable {
		HoldsBoxedVariables held = new HoldsBoxedVariables(new BoxedVariable<>(Annotated.of("t")),
				new BoxedVariable<>(Annotated.of(rows("r0"))), new BoxedVariableArray<>(Annotated.of(rows("a0", "a1"))));
		ArrayMapper arrays = new ArrayMapper(context);
		MapMapper maps = new MapMapper(context);
		Assertions.assertAll(
				() -> Assertions.assertEquals("t [[r0]] [[a0], [a1]]", values(held)),
				() -> Assertions.assertEquals("t [[r0]] [[a0], [a1]]", values(arrays.toObject(HoldsBoxedVariables.class,
						arrays.toArray(held)))),
				() -> Assertions.assertEquals("t [[r0]] [[a0], [a1]]",
						values((HoldsBoxedVariables) maps.toObject(HoldsBoxedVariables.class, maps.toMap(held)))));
	}

	@Test
	public void aBoxOfAWildcardOrAnUnboundVariableIsRefusedNamingItsType() {
		Assertions.assertAll(
				() -> assertRefused("io.ltr8.bind.annotation.Annotated<? extends java.lang.Number>", BoxedWildcard.class),
				() -> assertRefused("io.ltr8.bind.annotation.Annotated<?>", BoxedAny.class),
				() -> assertRefused("io.ltr8.bind.annotation.Annotated<T>", BoxedVariable.class),
				() -> assertRefused("io.ltr8.bind.annotation.Annotated<T[]>", BoxedVariableArray.class));
	}

	private void assertRefused(String type, Class<?> holder) {
		DataBindException refused = Assertions.assertThrows(DataBindException.class,
				() -> context.getDescriptor(holder));
		Assertions.assertEquals("Annotated must be declared with a class, a parameterized type or an array of one as "
				+ "its value type, found " + type, refused.getMessage());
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

	@Test
	public void atMostOneCarrierIsAllowed() {
		Assertions.assertThrows(DataBindException.class, () -> context.getDescriptor(TwoCarriers.class));
	}
}
