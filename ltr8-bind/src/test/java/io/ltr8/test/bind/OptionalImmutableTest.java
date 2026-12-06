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

import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.OptionalImmutable;

public class OptionalImmutableTest {

	OptionalImmutable test1 = new OptionalImmutable(Optional.empty());
	OptionalImmutable test2 = new OptionalImmutable(Optional.of("test"));

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalImmutable.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(OptionalImmutable.class, descriptor.typeClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(1, fields.length);

		DataClassField field = fields[0];
		Assertions.assertEquals("optionalString", field.name());
		Assertions.assertEquals(String.class, field.type());
		Assertions.assertEquals(false, field.isRequired());
		Assertions.assertTrue(field.setter().isEmpty());
	}

	@Test
	public void anEmptyOptionalIsAbsentAndAFullOneIsPresentReadAsItsValue() throws Throwable {
		DataClassField field = ((DataClassRecord) context.getDescriptor(OptionalImmutable.class)).fields()[0];

		Assertions.assertFalse(field.isPresent(test1));
		Assertions.assertTrue(field.isPresent(test2));
		Assertions.assertEquals("test", field.get(test2));
	}

	@Test
	public void theConstructorWrapsAValueAndANullAsAnOptional() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OptionalImmutable.class);

		Assertions.assertEquals(Optional.of("test"),
				((OptionalImmutable) descriptor.constructor().invoke(new Object[] { "test" })).optionalString());
		Assertions.assertEquals(Optional.empty(),
				((OptionalImmutable) descriptor.constructor().invoke(new Object[] { null })).optionalString());
	}
}
