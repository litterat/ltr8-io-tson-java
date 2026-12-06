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

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassUnion;
import io.ltr8.test.data.union.EmbeddedUnion;

/** A component marked {@code @Union} is a union of the classes listed, checked both ways through its handles. */
public class EmbeddedUnionTest {

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClass descriptor = context.getDescriptor(EmbeddedUnion.class);
		Assertions.assertTrue(descriptor instanceof DataClassRecord);

		DataClassRecord descriptorRecord = (DataClassRecord) descriptor;
		Assertions.assertEquals(EmbeddedUnion.class, descriptorRecord.typeClass());

		DataClassField[] fields = descriptorRecord.fields();
		Assertions.assertEquals(1, fields.length);

		DataClassField fieldIdentifier = fields[0];
		Assertions.assertEquals("identifier", fieldIdentifier.name());
		Assertions.assertEquals(Object.class, fieldIdentifier.type());
		Assertions.assertEquals(false, fieldIdentifier.isRequired());

		DataClassUnion union = (DataClassUnion) fieldIdentifier.dataClass();
		Assertions.assertEquals(List.of(Integer.class, String.class), List.of(union.memberTypes()));
		Assertions.assertTrue(union.isSealed());

		Assertions.assertTrue(context.getDescriptor(union.memberTypes()[0]) instanceof DataClassAtom);
		Assertions.assertTrue(context.getDescriptor(union.memberTypes()[1]) instanceof DataClassAtom);
	}

	@Test
	public void theConstructorAndTheAccessorCarryAValueOfEachListedClass() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(EmbeddedUnion.class);
		DataClassField identifier = descriptor.fields()[0];

		for (Object value : List.of("test", 10)) {
			EmbeddedUnion built = (EmbeddedUnion) descriptor.constructor().invoke(new Object[] { value });

			Assertions.assertEquals(value, built.identifier());
			Assertions.assertEquals(value, identifier.get(built));
		}
	}

	@Test
	public void theConstructorRefusesAValueOfNoListedClass() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(EmbeddedUnion.class);

		DataBindException refused = Assertions.assertThrows(DataBindException.class,
				() -> descriptor.constructor().invoke(new Object[] { 11L }));
		Assertions.assertEquals("Value 'java.lang.Long' not in valid types [java.lang.Integer, java.lang.String]",
				refused.getMessage());
	}

	@Test
	public void theAccessorRefusesAValueOfNoListedClass() throws Throwable {
		DataClassField identifier = ((DataClassRecord) context.getDescriptor(EmbeddedUnion.class)).fields()[0];

		Assertions.assertThrows(DataBindException.class, () -> identifier.accessor().invoke(new EmbeddedUnion(11L)));
	}

	@Test
	public void anAbsentValueIsNotPresentAndPassesTheCheck() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(EmbeddedUnion.class);
		DataClassField identifier = descriptor.fields()[0];

		EmbeddedUnion built = (EmbeddedUnion) descriptor.constructor().invoke(new Object[] { null });

		Assertions.assertNull(built.identifier());
		Assertions.assertFalse(identifier.isPresent(built));
		Assertions.assertTrue(identifier.isPresent(new EmbeddedUnion("test")));
	}
}
