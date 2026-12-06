/*
 * Copyright (c) 2021, Litterat Pty Ltd. All Rights Reserved.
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
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.OptionalPrimitives;

public class OptionalPrimitivesTest {

	OptionalPrimitives test1 = new OptionalPrimitives(OptionalInt.empty(), OptionalLong.empty(),
			OptionalDouble.empty());
	OptionalPrimitives test2 = new OptionalPrimitives(OptionalInt.of(1), OptionalLong.of(2l), OptionalDouble.of(3.0d));

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalPrimitives.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(OptionalPrimitives.class, descriptor.typeClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(3, fields.length);

		DataClassField intField = fields[0];
		Assertions.assertEquals("optionalInt", intField.name());
		Assertions.assertEquals(Integer.class, intField.type());
		Assertions.assertEquals(false, intField.isRequired());

		DataClassField longField = fields[1];
		Assertions.assertEquals("optionalLong", longField.name());
		Assertions.assertEquals(Long.class, longField.type());
		Assertions.assertEquals(false, longField.isRequired());

		DataClassField doubleField = fields[2];
		Assertions.assertEquals("optionalDouble", doubleField.name());
		Assertions.assertEquals(Double.class, doubleField.type());
		Assertions.assertEquals(false, doubleField.isRequired());
	}

	@Test
	public void aComponentTheConstructorWritesHasNoSetter() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalPrimitives.class);
		for (DataClassField field : descriptor.fields()) {
			Assertions.assertTrue(field.setter().isEmpty(), field.name());
		}
	}

	@Test
	public void anEmptyOptionalIsAbsentAndAFullOneIsPresentReadAsItsBoxedValue() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(OptionalPrimitives.class)).fields();

		Assertions.assertTrue(Arrays.stream(fields).noneMatch(field -> field.isPresent(test1)));
		Assertions.assertTrue(Arrays.stream(fields).allMatch(field -> field.isPresent(test2)));
		Assertions.assertEquals(List.of(1, 2L, 3.0d), Arrays.stream(fields).map(field -> field.get(test2)).toList());
	}

	@Test
	public void theConstructorWrapsABoxedValueAndANullAsAnOptional() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalPrimitives.class);

		OptionalPrimitives present = (OptionalPrimitives) descriptor.constructor()
				.invoke(new Object[] { 1, 2L, 3.0d });
		OptionalPrimitives absent = (OptionalPrimitives) descriptor.constructor()
				.invoke(new Object[] { null, null, null });

		Assertions.assertEquals(List.of(test2.optionalInt(), test2.optionalLong(), test2.optionalDouble()),
				List.of(present.optionalInt(), present.optionalLong(), present.optionalDouble()));
		Assertions.assertEquals(List.of(test1.optionalInt(), test1.optionalLong(), test1.optionalDouble()),
				List.of(absent.optionalInt(), absent.optionalLong(), absent.optionalDouble()));
	}
}
