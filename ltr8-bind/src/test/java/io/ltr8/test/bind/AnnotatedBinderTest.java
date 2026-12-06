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

public class AnnotatedBinderTest {

	private static final Annotations NOTE = Annotations.of(List.of(Annotation.of("doc", "x")));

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

	/** A reader builds and reads a box through the handles alone, never naming the box's class. */
	@Test
	public void aBoxsHandlesJoinAndSplitItsValueAndAnnotations() throws Throwable {
		DataClassAnnotated boxed = (DataClassAnnotated) ((DataClassRecord) context.getDescriptor(Boxed.class))
				.fields()[0].dataClass();

		Annotated<?> built = (Annotated<?>) boxed.constructor().invoke("n", NOTE);
		Annotated<String> given = Annotated.of("n", NOTE);
		Assertions.assertAll(
				() -> Assertions.assertEquals("n", built.value()),
				() -> Assertions.assertSame(NOTE, built.annotations()),
				() -> Assertions.assertEquals("n", boxed.value().invoke(given)),
				() -> Assertions.assertSame(NOTE, boxed.annotations().invoke(given)));
	}

	/** The field holds the box itself, which carries the annotations; it is absent where the box is null. */
	@Test
	public void aBoxedFieldReadsAndTakesTheBoxItself() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(Boxed.class);
		DataClassField name = descriptor.fields()[0];
		Annotated<String> box = Annotated.of("n", NOTE);

		Boxed built = (Boxed) descriptor.constructor().invoke(new Object[] { box, 2 });
		Assertions.assertAll(
				() -> Assertions.assertSame(box, built.name()),
				() -> Assertions.assertSame(box, name.get(new Boxed(box, 2))),
				() -> Assertions.assertTrue(name.isPresent(new Boxed(box, 2))),
				() -> Assertions.assertFalse(name.isPresent(new Boxed(null, 2))),
				() -> Assertions.assertNull(((Boxed) descriptor.constructor().invoke(new Object[] { null, 2 })).name()));
	}

	/** A carrier between two fields keeps its constructor slot, and the name index leaves it out. */
	@Test
	public void aCarrierKeepsItsConstructorSlotAndIsLeftOutOfTheFieldIndex() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(Inside.class);
		DataClassField carrier = descriptor.annotationsCarrier().orElseThrow();

		Inside built = (Inside) descriptor.constructor().invoke(new Object[] { "a", NOTE, 2 });
		Assertions.assertAll(
				() -> Assertions.assertEquals(List.of("a", "meta", "b"),
						Arrays.stream(descriptor.fields()).map(DataClassField::name).toList()),
				() -> Assertions.assertSame(descriptor.fields()[1], carrier),
				() -> Assertions.assertEquals(java.util.Map.of("a", 0, "b", 2), descriptor.fieldIndex()),
				() -> Assertions.assertEquals(new Inside("a", NOTE, 2), built),
				() -> Assertions.assertSame(NOTE, built.meta()),
				() -> Assertions.assertSame(NOTE, carrier.get(built)),
				() -> Assertions.assertEquals(java.util.Map.of("name", 1),
						((DataClassRecord) context.getDescriptor(Item.class)).fieldIndex()));
	}

	@Test
	public void aRecordHoldingARecordWithACarrierDescribesItWithItsCarrier() throws Throwable {
		DataClassRecord holds = (DataClassRecord) context.getDescriptor(HoldsInside.class);

		DataClassRecord inside = Assertions.assertInstanceOf(DataClassRecord.class, holds.fields()[0].dataClass());
		Assertions.assertTrue(holds.annotationsCarrier().isEmpty());
		Assertions.assertSame(inside.fields()[1], inside.annotationsCarrier().orElseThrow());
	}

	/** A box holds a generic array as a component does, and its handles carry the array as it is. */
	@Test
	public void aBoxedArrayOfAParameterizedTypeIsDescribedAtItsArgument() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(BoxedRows.class);
		DataClassAnnotated rows = Assertions.assertInstanceOf(DataClassAnnotated.class,
				descriptor.fields()[0].dataClass());
		DataClassArray array = Assertions.assertInstanceOf(DataClassArray.class, rows.valueClass());
		Assertions.assertEquals(List[].class, array.typeClass());
		Assertions.assertEquals(List.class, array.arrayDataClass().typeClass());
		DataClassAnnotated cells = Assertions.assertInstanceOf(DataClassAnnotated.class,
				descriptor.fields()[1].dataClass());
		Assertions.assertEquals(String[].class, cells.valueClass().typeClass());
		Assertions.assertEquals(String.class, ((DataClassArray) cells.valueClass()).arrayDataClass().typeClass());

		List<String>[] value = rows("r0", "r1");
		Object box = rows.constructor().invoke(value, Annotations.empty());
		Assertions.assertSame(value, rows.value().invoke(box));
		Assertions.assertTrue(((Annotations) rows.annotations().invoke(box)).isEmpty());
	}

	/** A variable bound by the class's description boxes the argument, an array of one included. */
	@Test
	public void aBoxedTypeVariableIsDescribedAtTheArgument() throws Throwable {
		DataClassField[] held = ((DataClassRecord) context.getDescriptor(HoldsBoxedVariables.class)).fields();

		DataClassAnnotated text = boxIn(held[0]);
		DataClassAnnotated rows = boxIn(held[1]);
		DataClassAnnotated rowsAt = boxIn(held[2]);
		Assertions.assertAll(
				() -> Assertions.assertEquals(String.class, text.valueClass().typeClass()),
				() -> Assertions.assertEquals(List[].class, rows.valueClass().typeClass()),
				() -> Assertions.assertEquals(String.class, elementOfElement(rows).typeClass()),
				() -> Assertions.assertEquals(List[].class, rowsAt.valueClass().typeClass()),
				() -> Assertions.assertEquals(String.class, elementOfElement(rowsAt).typeClass()));
	}

	/** The box a field holding one of the generic box records declares at its one component. */
	private static DataClassAnnotated boxIn(DataClassField field) {
		DataClassRecord record = Assertions.assertInstanceOf(DataClassRecord.class, field.dataClass());
		return Assertions.assertInstanceOf(DataClassAnnotated.class, record.fields()[0].dataClass());
	}

	/** The element descriptor of a box holding an array of lists: the list's own element. */
	private static io.ltr8.bind.DataClass elementOfElement(DataClassAnnotated box) {
		DataClassArray array = Assertions.assertInstanceOf(DataClassArray.class, box.valueClass());
		return Assertions.assertInstanceOf(DataClassArray.class, array.arrayDataClass()).arrayDataClass();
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

	@Test
	public void atMostOneCarrierIsAllowed() {
		Assertions.assertThrows(DataBindException.class, () -> context.getDescriptor(TwoCarriers.class));
	}
}
