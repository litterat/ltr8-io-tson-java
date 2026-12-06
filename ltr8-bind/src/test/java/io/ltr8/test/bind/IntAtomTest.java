/*
 * Copyright (c) 2020, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package io.ltr8.test.bind;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.IntAtom;
import io.ltr8.test.data.IntAtomData;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class IntAtomTest {

	final static IntAtom INT_ATOM_TEST = IntAtom.getAtom(23);

	IntAtomData test = new IntAtomData(INT_ATOM_TEST);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void testDescriptor() throws Throwable {
		DataClass descriptor = context.getDescriptor(IntAtom.class);

		Assertions.assertNotNull(descriptor);
		Assertions.assertInstanceOf(DataClassAtom.class, descriptor);
		DataClassAtom descriptorAtom = (DataClassAtom) descriptor;

		Assertions.assertEquals(IntAtom.class, descriptorAtom.typeClass());
		Assertions.assertEquals(int.class, descriptorAtom.dataClass());
	}

	@Test
	public void theBridgeWritesTheAtomByItsWayOutAndReadsItThroughItsFactory() throws Throwable {
		DataClassBridge bridge = context.getDescriptor(IntAtom.class).bridge().orElseThrow();

		Assertions.assertEquals(23, bridge.toData(INT_ATOM_TEST));
		Assertions.assertSame(INT_ATOM_TEST, bridge.toObject(23));
	}

	@Test
	public void aFieldOfTheAtomHoldsTheAtomItselfDescribedByItsOwnDescriptor() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(IntAtomData.class);
		DataClassField field = descriptor.fields()[0];

		Assertions.assertEquals("intAtom", field.name());
		Assertions.assertEquals(IntAtom.class, field.type());
		Assertions.assertSame(context.getDescriptor(IntAtom.class), field.dataClass());
		Assertions.assertSame(INT_ATOM_TEST, field.get(test));
		Assertions.assertSame(INT_ATOM_TEST,
				((IntAtomData) descriptor.constructor().invoke(new Object[] { INT_ATOM_TEST })).intAtom());
	}
}
