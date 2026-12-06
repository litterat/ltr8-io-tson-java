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
import io.ltr8.test.data.SimplePojoDataOrder;

public class SimplePojoDataOrderTest {

	final static int TEST_A = -1;
	final static int TEST_X = 1;
	final static int TEST_Y = 2;
	final static int TEST_Z = 3;

	SimplePojoDataOrder test;

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();

		test = new SimplePojoDataOrder();
		test.setA(TEST_A);
		test.setX(TEST_X);
		test.setY(TEST_Y);
		test.setZ(TEST_Z);
	}

	@Test
	public void checkDescriptor() throws Throwable {
		DataBindContext context = new DataBindContext.Builder().build();
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePojoDataOrder.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(SimplePojoDataOrder.class, descriptor.typeClass());
		Assertions.assertEquals(SimplePojoDataOrder.class, descriptor.dataClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(4, fields.length);

		DataClassField fieldX = fields[0];
		Assertions.assertEquals("x", fieldX.name());
		Assertions.assertEquals(int.class, fieldX.type());
		Assertions.assertEquals(true, fieldX.isRequired());

		DataClassField fieldZ = fields[1];
		Assertions.assertEquals("z", fieldZ.name());
		Assertions.assertEquals(int.class, fieldZ.type());
		Assertions.assertEquals(true, fieldZ.isRequired());

		DataClassField fieldY = fields[2];
		Assertions.assertEquals("y", fieldY.name());
		Assertions.assertEquals(int.class, fieldY.type());
		Assertions.assertEquals(true, fieldY.isRequired());

		DataClassField fieldA = fields[3];
		Assertions.assertEquals("a", fieldA.name());
		Assertions.assertEquals(int.class, fieldA.type());
		Assertions.assertEquals(true, fieldA.isRequired());

	}

	@Test
	public void eachFieldReadsItsGetterInDataOrder() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePojoDataOrder.class);

		Assertions.assertEquals(List.of(TEST_X, TEST_Z, TEST_Y, TEST_A),
				Arrays.stream(descriptor.fields()).map(field -> field.get(test)).toList());
	}

	/** The constructor handle takes the fields in their data order, each passed to its own setter. */
	@Test
	public void theConstructorTakesTheFieldsInDataOrder() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePojoDataOrder.class);

		Assertions.assertEquals(List.of(0, 1, 2, 3),
				Arrays.stream(descriptor.fields()).map(DataClassField::index).toList());
		SimplePojoDataOrder built = (SimplePojoDataOrder) descriptor.constructor()
				.invoke(new Object[] { TEST_X, TEST_Z, TEST_Y, TEST_A });
		Assertions.assertEquals(List.of(TEST_A, TEST_X, TEST_Y, TEST_Z),
				List.of(built.getA(), built.getX(), built.getY(), built.getZ()));
	}

	@Test
	public void eachSetterWritesItsOwnField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePojoDataOrder.class);
		DataClassField[] fields = descriptor.fields();

		SimplePojoDataOrder built = (SimplePojoDataOrder) descriptor.creator().invoke();
		fields[0].set(built, TEST_X);
		fields[1].set(built, TEST_Z);
		fields[2].set(built, TEST_Y);
		fields[3].set(built, TEST_A);
		Assertions.assertEquals(List.of(TEST_A, TEST_X, TEST_Y, TEST_Z),
				List.of(built.getA(), built.getX(), built.getY(), built.getZ()));
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePojoDataOrder.class);

		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error", TEST_Z, TEST_Y, TEST_A }));
	}

}
