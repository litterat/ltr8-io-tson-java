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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassUnion;
import io.ltr8.test.data.union.InterfaceUnion;
import io.ltr8.test.data.union.InterfaceUnionCircle;
import io.ltr8.test.data.union.InterfaceUnionList;
import io.ltr8.test.data.union.InterfaceUnionPoint;
import io.ltr8.test.data.union.InterfaceUnionRectangle;

/** An interface marked {@code @Union} with no members listed is open: each class described that implements it joins. */
public class InterfaceUnionTest {

	final static InterfaceUnion TEST_ONE = new InterfaceUnionPoint(1, 2);
	final static InterfaceUnion TEST_TWO = new InterfaceUnionCircle(3, 4, 5);
	final static InterfaceUnion TEST_THREE = new InterfaceUnionRectangle(6, 7, 8, 9);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassUnion descriptor = (DataClassUnion) context.getDescriptor(InterfaceUnion.class);
		Assertions.assertEquals(InterfaceUnion.class, descriptor.typeClass());
		Assertions.assertFalse(descriptor.isSealed());

		// A union initially has no implementations.
		Assertions.assertEquals(0, descriptor.memberTypes().length);

		context.getDescriptor(InterfaceUnionPoint.class);

		Class<?>[] components = descriptor.memberTypes();
		Assertions.assertEquals(1, components.length);

		DataClass memberType = context.getDescriptor(components[0]);
		Assertions.assertTrue(memberType instanceof DataClassRecord);
		Assertions.assertEquals(InterfaceUnionPoint.class, memberType.typeClass());
	}

	/** No member stands for an implementation, so a reader describes the class before it asks. */
	@Test
	public void anImplementationIsAMemberOnceDescribed() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(InterfaceUnion.class);

		Assertions.assertFalse(union.isMemberType(InterfaceUnionCircle.class));
		context.getDescriptor(InterfaceUnionCircle.class);
		Assertions.assertTrue(union.isMemberType(InterfaceUnionCircle.class));
	}

	@Test
	public void eachMemberIsBuiltByItsConstructorFromWhatItsFieldsRead() throws Throwable {
		for (InterfaceUnion member : List.of(TEST_ONE, TEST_TWO, TEST_THREE)) {
			DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(member.getClass());
			Object[] values = Arrays.stream(descriptor.fields()).map(field -> field.get(member)).toArray();

			Assertions.assertEquals(member, descriptor.constructor().invoke(values));
		}
	}

	@Test
	public void theListAndTheArrayAreEachAnArrayOfTheUnion() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(InterfaceUnion.class);
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(InterfaceUnionList.class);

		Assertions.assertEquals(List.of("list", "array"),
				Arrays.stream(holder.fields()).map(DataClassField::name).toList());
		for (DataClassField field : holder.fields()) {
			Assertions.assertSame(union, ((DataClassArray) field.dataClass()).arrayDataClass(), field.name());
		}
	}

	@Test
	public void aClassThatDoesNotImplementTheInterfaceIsNoMember() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(InterfaceUnion.class);

		Assertions.assertFalse(union.isMemberType(String.class));
		Assertions.assertThrows(DataBindException.class, () -> union.checkIsMember("not a shape"));
	}
}
