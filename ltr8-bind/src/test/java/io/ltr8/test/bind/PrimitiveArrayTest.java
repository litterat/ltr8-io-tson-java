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
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.PrimitiveArray;

public class PrimitiveArrayTest {

	final static int[] TEST = new int[] { 1, 2, 3 };

	PrimitiveArray test = new PrimitiveArray(TEST);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(PrimitiveArray.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(PrimitiveArray.class, descriptor.typeClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(1, fields.length);

		DataClassField field = fields[0];
		Assertions.assertEquals("intArray", field.name());
		Assertions.assertEquals(int[].class, field.type());
		Assertions.assertEquals(false, field.isRequired());
	}

	@Test
	public void aPrimitiveArrayIsAnArrayOfThePrimitiveAtom() throws Throwable {
		DataClassField field = ((DataClassRecord) context.getDescriptor(PrimitiveArray.class)).fields()[0];

		DataClassArray arrayClass = Assertions.assertInstanceOf(DataClassArray.class, field.dataClass());
		DataClassAtom element = Assertions.assertInstanceOf(DataClassAtom.class, arrayClass.arrayDataClass());
		Assertions.assertEquals(int.class, element.typeClass());
	}

	@Test
	public void theArrayHandlesReadEachElementInOrderAndNoneBeyondTheEnd() throws Throwable {
		DataClassArray arrayClass = (DataClassArray) context.getDescriptor(int[].class);

		Object iterator = arrayClass.iterator().invoke(TEST);
		Assertions.assertEquals(3, (int) arrayClass.size().invoke(TEST));
		Assertions.assertEquals(1, arrayClass.get().invoke(TEST, iterator));
		Assertions.assertEquals(2, arrayClass.get().invoke(TEST, iterator));
		Assertions.assertEquals(3, arrayClass.get().invoke(TEST, iterator));
		Assertions.assertThrows(ArrayIndexOutOfBoundsException.class,
				() -> arrayClass.get().invoke(TEST, iterator));
	}

	@Test
	public void theArrayHandlesBuildAPrimitiveArrayFromBoxedElements() throws Throwable {
		DataClassArray arrayClass = (DataClassArray) context.getDescriptor(int[].class);

		Object built = arrayClass.constructor().invoke(3);
		Object iterator = arrayClass.iterator().invoke(built);
		for (Object element : new Object[] { 1, 2, 3 }) {
			arrayClass.put().invoke(built, iterator, element);
		}

		Assertions.assertArrayEquals(TEST, (int[]) built);
	}

	@Test
	public void theFieldReadsAndTheConstructorTakesTheArrayItself() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(PrimitiveArray.class);

		Assertions.assertSame(TEST, descriptor.fields()[0].get(test));
		Assertions.assertSame(TEST,
				((PrimitiveArray) descriptor.constructor().invoke(new Object[] { TEST })).intArray());
		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error" }));
	}
}
