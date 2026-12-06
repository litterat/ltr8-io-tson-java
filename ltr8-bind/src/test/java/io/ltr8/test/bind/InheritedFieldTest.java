/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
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

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.InheritedFields.HoldsWeighed;
import io.ltr8.test.data.InheritedFields.Weighed;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A public field declared on a super class is read and written through handles that take the described class.
 */
class InheritedFieldTest {

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void everyFieldHandleTakesTheDescribedClass() throws DataBindException {
		DataClassRecord record = assertInstanceOf(DataClassRecord.class, context.getDescriptor(Weighed.class));
		assertEquals(List.of("label", "weight"), Arrays.stream(record.fields()).map(DataClassField::name).toList());
		for (DataClassField field : record.fields()) {
			assertEquals(Weighed.class, field.accessor().type().parameterType(0), field.name() + " accessor");
			assertEquals(Weighed.class, field.isPresent().type().parameterType(0), field.name() + " isPresent");
			assertEquals(Weighed.class, field.setter().orElseThrow().type().parameterType(0), field.name() + " setter");
		}
	}

	@Test
	void eachFieldReadsItsPublicFieldWhereverItIsDeclared() throws DataBindException {
		DataClassRecord record = (DataClassRecord) context.getDescriptor(Weighed.class);
		Weighed absent = Weighed.of(null, 3);

		assertEquals(List.of("ballast", 40),
				Arrays.stream(record.fields()).map(field -> field.get(Weighed.of("ballast", 40))).toList());
		assertEquals(List.of(false, true), Arrays.stream(record.fields()).map(field -> field.isPresent(absent)).toList());
	}

	@Test
	void theConstructorWritesEachPublicFieldWhereverItIsDeclared() throws Throwable {
		DataClassRecord record = (DataClassRecord) context.getDescriptor(Weighed.class);

		assertEquals(Weighed.of("ballast", 40), record.constructor().invoke(new Object[] { "ballast", 40 }));
		assertEquals(Weighed.of(null, 3), record.constructor().invoke(new Object[] { null, 3 }));
	}

	@Test
	void aComponentOfTheClassIsDescribedByItsOwnDescriptor() throws Throwable {
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(HoldsWeighed.class);
		Weighed value = Weighed.of("anchor", 90);

		for (int read = 0; read < 2; read++) {
			assertSame(context.getDescriptor(Weighed.class), holder.fields()[0].dataClass(), "read " + read);
		}
		assertSame(value,holder.fields()[0].get(new HoldsWeighed(value)));
		assertEquals(new HoldsWeighed(value), holder.constructor().invoke(new Object[] { value }));
	}
}
