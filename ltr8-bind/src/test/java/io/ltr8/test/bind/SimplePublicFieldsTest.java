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
import io.ltr8.test.data.SimplePublicFields;

public class SimplePublicFieldsTest {

	final static int TEST_X = 1;
	final static int TEST_Y = 2;

	final static SimplePublicFields test = new SimplePublicFields();
	static {
		test.x = TEST_X;
		test.y = TEST_Y;
	}

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePublicFields.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(SimplePublicFields.class, descriptor.typeClass());
		Assertions.assertEquals(SimplePublicFields.class, descriptor.dataClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(2, fields.length);

		DataClassField fieldX = fields[0];
		Assertions.assertEquals("x", fieldX.name());
		Assertions.assertEquals(int.class, fieldX.type());
		Assertions.assertEquals(true, fieldX.isRequired());

		DataClassField fieldY = fields[1];
		Assertions.assertEquals("y", fieldY.name());
		Assertions.assertEquals(int.class, fieldY.type());
		Assertions.assertEquals(true, fieldY.isRequired());

	}

	@Test
	public void eachFieldReadsItsPublicField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePublicFields.class);

		Assertions.assertEquals(List.of(TEST_X, TEST_Y),
				Arrays.stream(descriptor.fields()).map(field -> field.get(test)).toList());
	}

	@Test
	public void theConstructorWritesEachPublicField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePublicFields.class);

		SimplePublicFields built = (SimplePublicFields) descriptor.constructor()
				.invoke(new Object[] { TEST_X, TEST_Y });
		Assertions.assertEquals(TEST_X, built.x);
		Assertions.assertEquals(TEST_Y, built.y);
	}

	@Test
	public void theCreatorAndEachSetterBuildTheClassOneFieldAtATime() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePublicFields.class);
		DataClassField[] fields = descriptor.fields();

		Assertions.assertTrue(Arrays.stream(fields).allMatch(field -> field.setter().isPresent()));
		SimplePublicFields built = (SimplePublicFields) descriptor.creator().invoke();
		fields[0].set(built, TEST_X);
		fields[1].set(built, TEST_Y);
		Assertions.assertEquals(TEST_X, built.x);
		Assertions.assertEquals(TEST_Y, built.y);
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePublicFields.class);

		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error", TEST_Y }));
	}
}
