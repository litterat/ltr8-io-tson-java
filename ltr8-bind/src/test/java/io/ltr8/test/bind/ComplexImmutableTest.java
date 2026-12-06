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
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.ComplexImmutable;

public class ComplexImmutableTest {

	final static int TEST_X = 1;
	final static int TEST_Y = 2;

	ComplexImmutable test = new ComplexImmutable(TEST_X, TEST_Y);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ComplexImmutable.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(ComplexImmutable.class, descriptor.typeClass());
		Assertions.assertEquals(ComplexImmutable.class, descriptor.dataClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(2, fields.length);

		DataClassField fieldX = fields[0];
		Assertions.assertEquals("x", fieldX.name());
		Assertions.assertEquals(int.class, fieldX.type());
        Assertions.assertTrue(fieldX.isRequired());

		DataClassField fieldY = fields[1];
		Assertions.assertEquals("y", fieldY.name());
		Assertions.assertEquals(int.class, fieldY.type());
        Assertions.assertTrue(fieldY.isRequired());

	}

	@Test
	public void theTypenameTheClassCarriesIsItsTypeName() throws Throwable {
		Assertions.assertEquals(Optional.of("ComplexImmutable"), context.getDescriptor(ComplexImmutable.class).typeName());
	}

	/** {@code x} is read through its {@code @Field} accessor, {@code y} through the accessor its name finds. */
	@Test
	public void eachFieldReadsTheValueItsConstructorArgumentSet() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ComplexImmutable.class);

		Assertions.assertEquals(List.of(TEST_X, TEST_Y),
				Arrays.stream(descriptor.fields()).map(field -> field.get(test)).toList());
	}

	/** {@code y}'s parameter, which the constructor stores computed, is matched by its {@code @Field} name. */
	@Test
	public void theConstructorTakesTheFieldsInOrder() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ComplexImmutable.class);

		ComplexImmutable built = (ComplexImmutable) descriptor.constructor().invoke(new Object[] { TEST_X, TEST_Y });
		Assertions.assertEquals(TEST_X, built.x());
		Assertions.assertEquals(TEST_Y, built.y());
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ComplexImmutable.class);

		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error", TEST_Y }));
	}
}
