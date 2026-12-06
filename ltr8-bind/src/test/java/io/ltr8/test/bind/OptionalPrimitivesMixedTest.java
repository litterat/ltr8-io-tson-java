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
import io.ltr8.test.data.OptionalPrimitivesMixed;

public class OptionalPrimitivesMixedTest {

	OptionalPrimitivesMixed test1 = new OptionalPrimitivesMixed();
	OptionalPrimitivesMixed test2 = new OptionalPrimitivesMixed();

	{
		test1.setOptionalInt(OptionalInt.empty());
		test1.setOptionalLong(OptionalLong.empty());
		test1.setOptionalDouble(OptionalDouble.empty());

		test2.setOptionalInt(OptionalInt.of(1));
		test2.setOptionalLong(OptionalLong.of(2l));
		test2.setOptionalDouble(OptionalDouble.of(3.0d));
	}

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalPrimitivesMixed.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(OptionalPrimitivesMixed.class, descriptor.typeClass());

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
	public void anEmptyOptionalIsAbsentAndAFullOneIsPresentReadAsItsBoxedValue() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(OptionalPrimitivesMixed.class)).fields();

		Assertions.assertTrue(Arrays.stream(fields).noneMatch(field -> field.isPresent(test1)));
		Assertions.assertTrue(Arrays.stream(fields).allMatch(field -> field.isPresent(test2)));
		Assertions.assertEquals(List.of(1, 2L, 3.0d), Arrays.stream(fields).map(field -> field.get(test2)).toList());
	}

	@Test
	public void theConstructorWrapsABoxedValueAndANullAsAnOptional() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalPrimitivesMixed.class);

		OptionalPrimitivesMixed present = (OptionalPrimitivesMixed) descriptor.constructor()
				.invoke(new Object[] { 1, 2L, 3.0d });
		OptionalPrimitivesMixed absent = (OptionalPrimitivesMixed) descriptor.constructor()
				.invoke(new Object[] { null, null, null });

		Assertions.assertEquals(List.of(OptionalInt.of(1), OptionalLong.of(2L), OptionalDouble.of(3.0d)),
				List.of(present.getOptionalInt(), present.getOptionalLong(), present.getOptionalDouble()));
		Assertions.assertEquals(List.of(OptionalInt.empty(), OptionalLong.empty(), OptionalDouble.empty()),
				List.of(absent.getOptionalInt(), absent.getOptionalLong(), absent.getOptionalDouble()));
	}

	@Test
	public void eachSetterWritesTheFieldFromItsBoxedValueOrNull() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(OptionalPrimitivesMixed.class)).fields();

		OptionalPrimitivesMixed written = new OptionalPrimitivesMixed();
		fields[0].set(written, 1);
		fields[1].set(written, 2L);
		fields[2].set(written, 3.0d);
		Assertions.assertEquals(List.of(OptionalInt.of(1), OptionalLong.of(2L), OptionalDouble.of(3.0d)),
				List.of(written.getOptionalInt(), written.getOptionalLong(), written.getOptionalDouble()));

		for (DataClassField field : fields) {
			field.set(written, null);
		}
		Assertions.assertEquals(List.of(OptionalInt.empty(), OptionalLong.empty(), OptionalDouble.empty()),
				List.of(written.getOptionalInt(), written.getOptionalLong(), written.getOptionalDouble()));
	}
}
