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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.SimpleArray;
import io.ltr8.test.data.SimpleImmutable;

public class SimpleArrayTest {

	SimpleImmutable a1 = new SimpleImmutable(1, 2);
	SimpleImmutable a2 = new SimpleImmutable(22, 212);
	SimpleImmutable a3 = new SimpleImmutable(13, 3);

	SimpleImmutable[] array = { a1, a2, a3 };

	SimpleArray test = new SimpleArray(array);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void anArrayOfRecordsIsAnArrayWhoseElementsAreTheRecordsDescriptor() throws Throwable {
		DataClassField field = ((DataClassRecord) context.getDescriptor(SimpleArray.class)).fields()[0];

		Assertions.assertEquals("arrayImmutable", field.name());
		Assertions.assertEquals(SimpleImmutable[].class, field.type());
		DataClassArray arrayClass = Assertions.assertInstanceOf(DataClassArray.class, field.dataClass());
		Assertions.assertEquals(SimpleImmutable[].class, arrayClass.typeClass());
		Assertions.assertSame(context.getDescriptor(SimpleImmutable.class), arrayClass.arrayDataClass());
		Assertions.assertSame(arrayClass.arrayDataClass(), arrayClass.arrayDataClass());
	}

	@Test
	public void theArrayHandlesReadEachElementInOrder() throws Throwable {
		DataClassArray arrayClass = (DataClassArray) context.getDescriptor(SimpleImmutable[].class);

		Object iterator = arrayClass.iterator().invoke(array);
		Assertions.assertEquals(3, (int) arrayClass.size().invoke(array));
		Assertions.assertSame(a1, arrayClass.get().invoke(array, iterator));
		Assertions.assertSame(a2, arrayClass.get().invoke(array, iterator));
		Assertions.assertSame(a3, arrayClass.get().invoke(array, iterator));
	}

	@Test
	public void theArrayHandlesBuildAnArrayOfTheSizeGivenAndFillItInOrder() throws Throwable {
		DataClassArray arrayClass = (DataClassArray) context.getDescriptor(SimpleImmutable[].class);

		Object built = arrayClass.constructor().invoke(3);
		Object iterator = arrayClass.iterator().invoke(built);
		for (SimpleImmutable element : array) {
			arrayClass.put().invoke(built, iterator, element);
		}

		Assertions.assertArrayEquals(array, (SimpleImmutable[]) built);
	}

	@Test
	public void theFieldReadsAndTheConstructorTakesTheArrayItself() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimpleArray.class);

		Assertions.assertSame(array, descriptor.fields()[0].get(test));
		Assertions.assertSame(array,
				((SimpleArray) descriptor.constructor().invoke(new Object[] { array })).arrayImmutable());
	}
}
