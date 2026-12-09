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
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.annotation.Record;
import io.ltr8.test.data.ThrowingHosts;
import io.ltr8.test.data.ThrowingHosts.Bean;
import io.ltr8.test.data.ThrowingHosts.Rec;
import io.ltr8.test.data.ToDataBridges.SkuNotFound;
import io.ltr8.test.data.ToDataBridges.SkuNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.UndeclaredThrowableException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A record's and a field's plain methods return what the handles beside them return; an unchecked throwable the class
 * throws passes through as itself, a checked one arrives in an {@link UndeclaredThrowableException}, and an argument
 * of the wrong class is a {@link ClassCastException}.
 */
class DataClassRecordCallsTest {

	public record Point(int x, long y, double z, boolean flag, String name) {
	}

	@Record
	public static class Counter {

		private int count;
		private String label;

		public int getCount() {
			return count;
		}

		public void setCount(int count) {
			this.count = count;
		}

		public String getLabel() {
			return label;
		}

		public void setLabel(String label) {
			this.label = label;
		}
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@AfterEach
	void clearBean() {
		Bean.onCreate = null;
	}

	@Test
	void constructReturnsWhatTheConstructorHandleReturns() throws Throwable {
		DataClassRecord point = record(Point.class);
		Object[] values = { 100_000, 10_000_000_000L, 1.5, true, "p" };

		assertEquals(point.constructor().invoke(values), point.construct(values));
		assertEquals(new Point(100_000, 10_000_000_000L, 1.5, true, "p"), point.construct(values));
	}

	@Test
	void getAndIsPresentReturnWhatTheFieldsHandlesReturn() throws Throwable {
		DataClassRecord point = record(Point.class);
		Point present = new Point(1, 2, 3.0, true, "p");
		Point absent = new Point(1, 2, 3.0, false, null);

		for (DataClassField field : point.fields()) {
			for (Point value : new Point[] { present, absent }) {
				assertEquals(field.accessor().invoke(value), field.get(value), field.name());
				assertEquals((boolean) field.isPresent().invoke(value), field.isPresent(value), field.name());
			}
		}
		assertFalse(field(point, "name").isPresent(absent));
		assertNull(field(point, "name").get(absent));
	}

	@Test
	void eachPrimitiveGetterReadsAFieldOfItsOwnType() throws DataBindException {
		DataClassRecord point = record(Point.class);
		Point value = new Point(100_000, 10_000_000_000L, 1.5, true, "p");

		assertEquals(100_000, field(point, "x").getInt(value));
		assertEquals(10_000_000_000L, field(point, "y").getLong(value));
		assertEquals(1.5, field(point, "z").getDouble(value));
		assertTrue(field(point, "flag").getBoolean(value));
	}

	@Test
	void aPrimitiveGetterRefusesAFieldOfAnotherTypeNamingTheFieldAndItsType() throws DataBindException {
		DataClassRecord point = record(Point.class);
		Point value = new Point(1, 2, 3.0, true, "p");

		assertEquals("field 'name' has type java.lang.String, not int",
				assertThrows(IllegalArgumentException.class, () -> field(point, "name").getInt(value))
						.getMessage());
		assertEquals("field 'x' has type int, not long",
				assertThrows(IllegalArgumentException.class, () -> field(point, "x").getLong(value))
						.getMessage());
		assertEquals("field 'y' has type long, not double",
				assertThrows(IllegalArgumentException.class, () -> field(point, "y").getDouble(value))
						.getMessage());
		assertEquals("field 'z' has type double, not boolean",
				assertThrows(IllegalArgumentException.class, () -> field(point, "z").getBoolean(value))
						.getMessage());
	}

	@Test
	void createAndSetDoWhatTheCreatorAndSetterHandlesDo() throws Throwable {
		DataClassRecord counter = record(Counter.class);

		Counter byHandles = (Counter) counter.creator().invoke();
		field(counter, "count").setter().orElseThrow().invoke(byHandles, 100_000);
		field(counter, "label").setter().orElseThrow().invoke(byHandles, "c");

		Counter typed = assertInstanceOf(Counter.class, counter.create());
		field(counter, "count").set(typed, 100_000);
		field(counter, "label").set(typed, "c");

		assertEquals(byHandles.getCount(), typed.getCount());
		assertEquals(byHandles.getLabel(), typed.getLabel());
		assertEquals(100_000, field(counter, "count").getInt(typed));
		assertEquals("c", field(counter, "label").get(typed));
	}

	@Test
	void setOnAFieldWithNoSetterIsRefusedNamingTheField() throws DataBindException {
		DataClassRecord point = record(Point.class);

		assertEquals("field 'name' has no setter", assertThrows(IllegalStateException.class,
				() -> field(point, "name").set(new Point(1, 2, 3.0, true, "p"), "q")).getMessage());
	}

	@Test
	void createOnAClassWithNoNoArgumentConstructorIsRefusedNamingTheClass() throws DataBindException {
		DataClassRecord point = record(Point.class);

		assertEquals(Point.class.getName() + " has no public no-argument constructor",
				assertThrows(IllegalStateException.class, point::create).getMessage());
	}

	@Test
	void aBridgedClassConstructsItsDataRecordAsTheHandleDoes() throws Throwable {
		DataClassRecord bridged = record(SkuNotFoundException.class);
		Object[] values = { "A-1" };

		assertEquals(bridged.constructor().invoke(values), bridged.construct(values));
		assertEquals(new SkuNotFound("A-1"), bridged.construct(values));
		assertEquals("A-1", assertInstanceOf(SkuNotFoundException.class,
				bridged.bridge().orElseThrow().toObject(bridged.construct(values))).sku());
		assertEquals("A-1", field(bridged, "sku").get(new SkuNotFound("A-1")));
	}

	@Test
	void anUncheckedExceptionFromTheClassPassesThroughAsItself() throws DataBindException {
		DataClassRecord rec = record(Rec.class);
		DataClassRecord bean = record(Bean.class);

		assertSame(ThrowingHosts.UNCHECKED,
				assertThrows(IllegalStateException.class, () -> rec.construct(new Object[] { "unchecked" })));
		Bean.onCreate = "unchecked";
		assertSame(ThrowingHosts.UNCHECKED, assertThrows(IllegalStateException.class, bean::create));
	}

	@Test
	void aCheckedExceptionFromTheClassArrivesAsTheCauseOfAnUndeclaredThrowableException()
			throws DataBindException {
		DataClassRecord rec = record(Rec.class);
		DataClassRecord bean = record(Bean.class);

		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> rec.construct(new Object[] { "checked" })).getCause());
		Bean.onCreate = "checked";
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class, bean::create).getCause());
	}

	@Test
	void anArgumentOfTheWrongClassIsAClassCastException() throws DataBindException {
		DataClassRecord point = record(Point.class);
		Point value = new Point(1, 2, 3.0, true, "p");

		assertThrows(ClassCastException.class, () -> point.construct(new Object[] { "1", 2L, 3.0, true, "p" }));
		assertThrows(ClassCastException.class, () -> field(point, "x").getInt("not a point"));
		assertThrows(ClassCastException.class, () -> field(point, "y").getLong("not a point"));
		assertThrows(ClassCastException.class, () -> field(point, "z").getDouble("not a point"));
		assertThrows(ClassCastException.class, () -> field(point, "flag").getBoolean("not a point"));
		assertThrows(ClassCastException.class, () -> field(record(Counter.class), "count").set(new Counter(), "1"));
		assertEquals(1, field(point, "x").getInt(value));
	}

	private DataClassRecord record(Class<?> type) throws DataBindException {
		return (DataClassRecord) context.getDescriptor(type);
	}

	private static DataClassField field(DataClassRecord record, String name) {
		return record.fields()[record.fieldIndex().get(name)];
	}
}
