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
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An absent component -- an empty optional, or a {@code null} -- is not present, whatever its type, and the
 * constructor takes a {@code null} for it; an optional holding an empty list or array is present.
 */
class AbsentComponentTest {

	public sealed interface Shape permits Point {
	}

	public record Point(int x, int y) implements Shape {
	}

	public record OptionalList(Optional<List<String>> names) {
	}

	public record OptionalArray(Optional<String[]> names) {
	}

	public record OptionalRecord(Optional<Point> point) {
	}

	public record NullableComponents(List<String> names, int[] counts, Point point, Shape shape) {
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void anOptionalComponentIsDescribedAsItsContent() throws DataBindException {
		assertAll(
				() -> assertInstanceOf(DataClassArray.class, only(OptionalList.class).dataClass()),
				() -> assertInstanceOf(DataClassArray.class, only(OptionalArray.class).dataClass()),
				() -> assertSame(context.getDescriptor(Point.class), only(OptionalRecord.class).dataClass()),
				() -> assertFalse(only(OptionalList.class).isRequired()),
				() -> assertFalse(only(OptionalArray.class).isRequired()),
				() -> assertFalse(only(OptionalRecord.class).isRequired()));
	}

	@Test
	void anEmptyOptionalIsNotPresent() {
		assertAll(
				() -> assertFalse(only(OptionalList.class).isPresent(new OptionalList(Optional.empty()))),
				() -> assertFalse(only(OptionalArray.class).isPresent(new OptionalArray(Optional.empty()))),
				() -> assertFalse(only(OptionalRecord.class).isPresent(new OptionalRecord(Optional.empty()))));
	}

	@Test
	void aPresentOptionalIsReadAsItsContentEvenWhenThatIsEmpty() {
		String[] none = {};
		String[] names = { "a", "b" };
		assertAll(
				() -> assertTrue(only(OptionalList.class).isPresent(new OptionalList(Optional.of(List.of())))),
				() -> assertEquals(List.of(), only(OptionalList.class).get(new OptionalList(Optional.of(List.of())))),
				() -> assertEquals(List.of("a"), only(OptionalList.class).get(new OptionalList(Optional.of(List.of("a"))))),
				() -> assertTrue(only(OptionalArray.class).isPresent(new OptionalArray(Optional.of(none)))),
				() -> assertSame(names, only(OptionalArray.class).get(new OptionalArray(Optional.of(names)))),
				() -> assertEquals(new Point(1, 2),
						only(OptionalRecord.class).get(new OptionalRecord(Optional.of(new Point(1, 2))))));
	}

	@Test
	void theConstructorTakesANullForAnEmptyOptionalAndTheContentForAPresentOne() throws Throwable {
		String[] names = { "a" };
		assertAll(
				() -> assertEquals(new OptionalList(Optional.empty()), construct(OptionalList.class, (Object) null)),
				() -> assertEquals(new OptionalList(Optional.of(List.of("a"))), construct(OptionalList.class, List.of("a"))),
				() -> assertEquals(Optional.empty(), ((OptionalArray) construct(OptionalArray.class, (Object) null)).names()),
				() -> assertArrayEquals(names,
						((OptionalArray) construct(OptionalArray.class, (Object) names)).names().orElseThrow()),
				() -> assertEquals(new OptionalRecord(Optional.empty()), construct(OptionalRecord.class, (Object) null)),
				() -> assertEquals(new OptionalRecord(Optional.of(new Point(1, 2))),
						construct(OptionalRecord.class, new Point(1, 2))));
	}

	@Test
	void aNullReferenceIsNotPresentAndAValueIs() throws DataBindException {
		DataClassField[] fields = record(NullableComponents.class).fields();
		NullableComponents absent = new NullableComponents(null, null, null, null);
		NullableComponents present = new NullableComponents(List.of("a"), new int[] { 1 }, new Point(3, 4),
				new Point(5, 6));
		assertAll(
				() -> assertEquals(List.of(false, false, false, false),
						Arrays.stream(fields).map(field -> field.isPresent(absent)).toList()),
				() -> assertEquals(List.of(true, true, true, true),
						Arrays.stream(fields).map(field -> field.isPresent(present)).toList()),
				() -> assertEquals(List.of(false, false, false, false),
						Arrays.stream(fields).map(DataClassField::isRequired).toList()));
	}

	/** A union-typed component's member check passes a {@code null} through, as every other reference does. */
	@Test
	void theConstructorTakesANullForANullableReference() throws Throwable {
		NullableComponents built = (NullableComponents) construct(NullableComponents.class, null, null, null, null);
		assertAll(
				() -> assertEquals(null, built.names()),
				() -> assertEquals(null, built.counts()),
				() -> assertEquals(null, built.point()),
				() -> assertEquals(null, built.shape()));
	}

	private DataClassRecord record(Class<?> type) throws DataBindException {
		return (DataClassRecord) context.getDescriptor(type);
	}

	private DataClassField only(Class<?> type) throws DataBindException {
		DataClassField[] fields = record(type).fields();
		assertEquals(1, fields.length);
		return fields[0];
	}

	private Object construct(Class<?> type, Object... values) throws Throwable {
		return record(type).constructor().invoke(values);
	}
}
