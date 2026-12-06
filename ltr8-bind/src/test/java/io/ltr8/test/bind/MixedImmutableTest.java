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

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.MixedImmutable;

public class MixedImmutableTest {

	final static int TEST_X = 1;
	final static int TEST_Y = 2;

	static MixedImmutable test = new MixedImmutable(TEST_X, TEST_Y);

	static {
		test.setLocation("foo");
	}

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(MixedImmutable.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(MixedImmutable.class, descriptor.typeClass());
		Assertions.assertEquals(MixedImmutable.class, descriptor.dataClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(3, fields.length);

		DataClassField fieldX = fields[0];
		Assertions.assertEquals("x", fieldX.name());
		Assertions.assertEquals(int.class, fieldX.type());
		Assertions.assertEquals(true, fieldX.isRequired());

		DataClassField fieldY = fields[1];
		Assertions.assertEquals("y", fieldY.name());
		Assertions.assertEquals(int.class, fieldY.type());
		Assertions.assertEquals(true, fieldY.isRequired());

		DataClassField fieldLoc = fields[2];
		Assertions.assertEquals("location", fieldLoc.name());
		Assertions.assertEquals(String.class, fieldLoc.type());
		Assertions.assertEquals(false, fieldLoc.isRequired());
	}

	@Test
	public void eachFieldReadsItsAccessorOrGetter() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(MixedImmutable.class);

		Assertions.assertEquals(List.of(TEST_X, TEST_Y, "foo"),
				Arrays.stream(descriptor.fields()).map(field -> field.get(test)).toList());
	}

	/** A constructor argument has no setter; a field the constructor does not take is written by its own. */
	@Test
	public void onlyTheFieldTheConstructorDoesNotTakeHasASetter() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(MixedImmutable.class);

		Assertions.assertEquals(List.of(false, false, true),
				Arrays.stream(descriptor.fields()).map(field -> field.setter().isPresent()).toList());
	}

	@Test
	public void theConstructorPassesItsArgumentsAndSetsTheRest() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(MixedImmutable.class);

		MixedImmutable built = (MixedImmutable) descriptor.constructor()
				.invoke(new Object[] { TEST_X, TEST_Y, "foo" });
		Assertions.assertEquals(List.of(TEST_X, TEST_Y, "foo"),
				List.<Object>of(built.x(), built.y(), built.getLocation()));
	}

	@Test
	public void anAbsentSetterFieldIsLeftAbsent() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(MixedImmutable.class);
		DataClassField location = descriptor.fields()[2];

		MixedImmutable built = (MixedImmutable) descriptor.constructor().invoke(new Object[] { TEST_X, TEST_Y, null });
		Assertions.assertNull(built.getLocation());
		Assertions.assertFalse(location.isPresent(built));
		Assertions.assertTrue(location.isPresent(test));
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(MixedImmutable.class);

		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error", TEST_Y, "foo" }));
	}
}
