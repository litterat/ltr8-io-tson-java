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
import io.ltr8.test.data.union.SealedInterfaceUnion;
import io.ltr8.test.data.union.SealedInterfaceUnionCircle;
import io.ltr8.test.data.union.SealedInterfaceUnionList;
import io.ltr8.test.data.union.SealedInterfaceUnionPoint;
import io.ltr8.test.data.union.SealedInterfaceUnionRectangle;

/**
 * An interface whose {@code @Union} lists hand-written {@code @Record} classes is a union of those alone, though
 * others implement it.
 */
public class SealedInterfaceUnionTest {

	final static SealedInterfaceUnion TEST_ONE = new SealedInterfaceUnionPoint(1, 2);
	final static SealedInterfaceUnion TEST_TWO = new SealedInterfaceUnionCircle(3, 4, 5);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassUnion descriptor = (DataClassUnion) context.getDescriptor(SealedInterfaceUnion.class);
		Assertions.assertEquals(SealedInterfaceUnion.class, descriptor.typeClass());
		Assertions.assertTrue(descriptor.isSealed());

		Class<?>[] components = descriptor.memberTypes();
		Assertions.assertEquals(2, components.length);

		DataClass memberType = context.getDescriptor(components[0]);
		Assertions.assertTrue(memberType instanceof DataClassRecord);
		Assertions.assertEquals(SealedInterfaceUnionPoint.class, memberType.typeClass());

		DataClass memberTypeCircle = context.getDescriptor(components[1]);
		Assertions.assertTrue(memberTypeCircle instanceof DataClassRecord);
		Assertions.assertEquals(SealedInterfaceUnionCircle.class, memberTypeCircle.typeClass());
	}

	@Test
	public void eachMemberIsBuiltByItsConstructorFromWhatItsFieldsRead() throws Throwable {
		for (SealedInterfaceUnion member : List.of(TEST_ONE, TEST_TWO)) {
			DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(member.getClass());
			Object[] values = Arrays.stream(descriptor.fields()).map(field -> field.get(member)).toArray();

			Assertions.assertEquals(member, descriptor.constructor().invoke(values));
		}
	}

	@Test
	public void theListAndTheArrayAreEachAnArrayOfTheUnion() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(SealedInterfaceUnion.class);
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(SealedInterfaceUnionList.class);

		Assertions.assertEquals(List.of("list", "array"),
				Arrays.stream(holder.fields()).map(DataClassField::name).toList());
		for (DataClassField field : holder.fields()) {
			Assertions.assertSame(union, ((DataClassArray) field.dataClass()).arrayDataClass(), field.name());
		}
	}

	/** Describing an implementation the list leaves out joins it to nothing: a listed union is not open. */
	@Test
	public void anImplementationTheUnionDoesNotListIsNoMemberEvenOnceDescribed() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(SealedInterfaceUnion.class);
		context.getDescriptor(SealedInterfaceUnionRectangle.class);

		Assertions.assertFalse(union.isMemberType(SealedInterfaceUnionRectangle.class));
		Assertions.assertThrows(DataBindException.class,
				() -> union.checkIsMember(new SealedInterfaceUnionRectangle(6, 7, 8, 9)));
		Assertions.assertEquals(2, union.memberTypes().length);
	}
}
