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
package io.ltr8.test.bind;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.SimpleImmutableDataOrder;

public class SimpleImmutableDataOrderTest {

	final static int TEST_X = 1;
	final static int TEST_Y = 2;

	SimpleImmutableDataOrder test = new SimpleImmutableDataOrder(TEST_X, TEST_Y);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimpleImmutableDataOrder.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(SimpleImmutableDataOrder.class, descriptor.typeClass());
		Assertions.assertEquals(SimpleImmutableDataOrder.class, descriptor.dataClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(2, fields.length);

		DataClassField fieldY = fields[0];
		Assertions.assertEquals("y", fieldY.name());
		Assertions.assertEquals(int.class, fieldY.type());
		Assertions.assertEquals(true, fieldY.isRequired());

		DataClassField fieldX = fields[1];
		Assertions.assertEquals("x", fieldX.name());
		Assertions.assertEquals(int.class, fieldX.type());
		Assertions.assertEquals(true, fieldX.isRequired());

	}

	@Test
	public void eachFieldReadsTheValueItsConstructorArgumentSet() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimpleImmutableDataOrder.class);

		Assertions.assertEquals(List.of(TEST_Y, TEST_X),
				Arrays.stream(descriptor.fields()).map(field -> field.get(test)).toList());
	}

	/** The constructor handle takes the fields in their data order, not the Java constructor's parameter order. */
	@Test
	public void theConstructorTakesTheFieldsInDataOrder() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimpleImmutableDataOrder.class);

		Assertions.assertEquals(List.of(0, 1), Arrays.stream(descriptor.fields()).map(DataClassField::index).toList());
		Assertions.assertEquals(test, descriptor.constructor().invoke(new Object[] { TEST_Y, TEST_X }));
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimpleImmutableDataOrder.class);

		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { TEST_Y, "error" }));
	}
}
