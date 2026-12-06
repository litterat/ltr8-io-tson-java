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

import java.util.Date;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.AtomicDateImmutable;

public class AtomicDateImmutableTest {

	final static long TEST_TIMESTAMP = System.currentTimeMillis();

	AtomicDateImmutable test = new AtomicDateImmutable(new Date(TEST_TIMESTAMP));

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicDateImmutable.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(AtomicDateImmutable.class, descriptor.typeClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(1, fields.length);

		DataClassField fieldDate = fields[0];
		Assertions.assertEquals("date", fieldDate.name());
		Assertions.assertEquals(Date.class, fieldDate.type());
		Assertions.assertEquals(false, fieldDate.isRequired());

	}

	@Test
	public void aDateIsABuiltInAtomCarriedAsItself() throws Throwable {
		DataClass date = ((DataClassRecord) context.getDescriptor(AtomicDateImmutable.class)).fields()[0].dataClass();

		Assertions.assertInstanceOf(DataClassAtom.class, date);
		Assertions.assertEquals(Date.class, date.dataClass());
		Assertions.assertTrue(date.bridge().isEmpty());
	}

	@Test
	public void theFieldReadsTheDateItsConstructorArgumentSet() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicDateImmutable.class);

		Assertions.assertSame(test.date(), descriptor.fields()[0].get(test));
		Assertions.assertEquals(TEST_TIMESTAMP, ((AtomicDateImmutable) descriptor.constructor()
				.invoke(new Object[] { new Date(TEST_TIMESTAMP) })).date().getTime());
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForTheDate() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicDateImmutable.class);

		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error" }));
	}
}
