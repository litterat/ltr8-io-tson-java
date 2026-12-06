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

import java.lang.invoke.MethodType;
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
import io.ltr8.test.data.OptionalPrimitivesPojo;

public class OptionalPrimitivesPojoTest {

	OptionalPrimitivesPojo test1 = new OptionalPrimitivesPojo();
	OptionalPrimitivesPojo test2 = new OptionalPrimitivesPojo();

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

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalPrimitivesPojo.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(OptionalPrimitivesPojo.class, descriptor.typeClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(3, fields.length);

		// POJO fields are in alphabetical order.

		DataClassField doubleField = fields[0];
		Assertions.assertEquals("optionalDouble", doubleField.name());
		Assertions.assertEquals(Double.class, doubleField.type());
		Assertions.assertEquals(false, doubleField.isRequired());

		DataClassField intField = fields[1];
		Assertions.assertEquals("optionalInt", intField.name());
		Assertions.assertEquals(Integer.class, intField.type());
		Assertions.assertEquals(false, intField.isRequired());

		DataClassField longField = fields[2];
		Assertions.assertEquals("optionalLong", longField.name());
		Assertions.assertEquals(Long.class, longField.type());
		Assertions.assertEquals(false, longField.isRequired());

	}

	@Test
	public void eachSetterWritesTheFieldFromItsBoxedValueOrNull() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(OptionalPrimitivesPojo.class)).fields();
		Assertions.assertEquals(MethodType.methodType(void.class, OptionalPrimitivesPojo.class, Double.class),
				fields[0].setter().orElseThrow().type());
		Assertions.assertEquals(MethodType.methodType(void.class, OptionalPrimitivesPojo.class, Integer.class),
				fields[1].setter().orElseThrow().type());
		Assertions.assertEquals(MethodType.methodType(void.class, OptionalPrimitivesPojo.class, Long.class),
				fields[2].setter().orElseThrow().type());

		OptionalPrimitivesPojo written = new OptionalPrimitivesPojo();
		fields[0].set(written, 3.0d);
		fields[1].set(written, 1);
		fields[2].set(written, 2L);
		Assertions.assertEquals(OptionalDouble.of(3.0d), written.getOptionalDouble());
		Assertions.assertEquals(OptionalInt.of(1), written.getOptionalInt());
		Assertions.assertEquals(OptionalLong.of(2L), written.getOptionalLong());

		for (DataClassField field : fields) {
			field.set(written, null);
		}
		Assertions.assertEquals(OptionalDouble.empty(), written.getOptionalDouble());
		Assertions.assertEquals(OptionalInt.empty(), written.getOptionalInt());
		Assertions.assertEquals(OptionalLong.empty(), written.getOptionalLong());
	}

	@Test
	public void anEmptyOptionalIsAbsentAndAFullOneIsPresentReadAsItsBoxedValue() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(OptionalPrimitivesPojo.class)).fields();

		Assertions.assertTrue(Arrays.stream(fields).noneMatch(field -> field.isPresent(test1)));
		Assertions.assertTrue(Arrays.stream(fields).allMatch(field -> field.isPresent(test2)));
		Assertions.assertEquals(List.of(3.0d, 1, 2L), Arrays.stream(fields).map(field -> field.get(test2)).toList());
	}

	@Test
	public void theConstructorCreatesTheObjectAndSetsEachFieldInFieldOrder() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalPrimitivesPojo.class);

		OptionalPrimitivesPojo present = (OptionalPrimitivesPojo) descriptor.constructor()
				.invoke(new Object[] { 3.0d, 1, 2L });
		OptionalPrimitivesPojo absent = (OptionalPrimitivesPojo) descriptor.constructor()
				.invoke(new Object[] { null, null, null });

		Assertions.assertNotNull(descriptor.creator());
		Assertions.assertEquals(List.of(test2.getOptionalInt(), test2.getOptionalLong(), test2.getOptionalDouble()),
				List.of(present.getOptionalInt(), present.getOptionalLong(), present.getOptionalDouble()));
		Assertions.assertEquals(List.of(test1.getOptionalInt(), test1.getOptionalLong(), test1.getOptionalDouble()),
				List.of(absent.getOptionalInt(), absent.getOptionalLong(), absent.getOptionalDouble()));
	}
}
