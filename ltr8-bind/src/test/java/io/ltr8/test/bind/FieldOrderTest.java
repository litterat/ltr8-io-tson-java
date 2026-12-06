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
import io.ltr8.test.data.FieldOrders.OrderedByJavaName;
import io.ltr8.test.data.FieldOrders.OrderedPublicFields;
import io.ltr8.test.data.FieldOrders.OrderedRecord;
import io.ltr8.test.data.FieldOrders.OrderedWithUnbound;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * {@code @FieldOrder} sets a record's field order. The refusals are {@link RecordRefusalTest}'s; a hand-written
 * {@code @Record} class is ordered in {@link SimpleImmutableDataOrderTest}, {@link SimplePojoDataOrderTest} and
 * {@link MixedImmutableDataOrderTest}.
 */
class FieldOrderTest {

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void aJavaRecordTakesItsOrderInFieldsAndInItsConstructor() throws Throwable {
		DataClassRecord record = record(OrderedRecord.class);
		OrderedRecord value = new OrderedRecord("x", 1);

		assertEquals(List.of("b", "a"), names(record));
		assertEquals(List.of(1, "x"), Stream.of(record.fields()).map(field -> field.get(value)).toList());
		assertEquals(value, record.constructor().invoke(new Object[] { 1, "x" }));
	}

	@Test
	void aClassOfPublicFieldsTakesItsOrderInFieldsAndInItsConstructor() throws Throwable {
		DataClassRecord record = record(OrderedPublicFields.class);
		OrderedPublicFields value = new OrderedPublicFields("x", 1);

		assertEquals(List.of("b", "a"), names(record));
		assertEquals(List.of(1, "x"), Stream.of(record.fields()).map(field -> field.get(value)).toList());
		assertEquals(value, record.constructor().invoke(new Object[] { 1, "x" }));
	}

	@Test
	void anOrderNamesAComponentByItsJavaNameNotItsWireName() throws Throwable {
		DataClassRecord record = record(OrderedByJavaName.class);

		assertEquals(List.of("y", "z"), names(record));
		assertEquals(new OrderedByJavaName("z", "y"), record.constructor().invoke(new Object[] { "y", "z" }));
	}

	/** The unbound component takes no field and no slot; the constructor gives it its type's zero. */
	@Test
	void anOrderListsAnUnboundComponentThatTakesNoField() throws Throwable {
		DataClassRecord record = record(OrderedWithUnbound.class);

		assertEquals(List.of("name"), names(record));
		assertEquals("n", record.fields()[0].get(new OrderedWithUnbound("n", 7)));
		assertEquals(new OrderedWithUnbound("n", 0), record.constructor().invoke(new Object[] { "n" }));
	}

	private DataClassRecord record(Class<?> type) throws DataBindException {
		return assertInstanceOf(DataClassRecord.class, context.getDescriptor(type));
	}

	private static List<String> names(DataClassRecord record) {
		return Stream.of(record.fields()).map(DataClassField::name).toList();
	}
}
