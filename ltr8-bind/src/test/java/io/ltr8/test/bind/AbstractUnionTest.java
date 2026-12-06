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
import io.ltr8.test.data.union.AbstractUnion;
import io.ltr8.test.data.union.AbstractUnionCircle;
import io.ltr8.test.data.union.AbstractUnionList;
import io.ltr8.test.data.union.AbstractUnionRectangle;

/**
 * An abstract class marked {@code @Union} with no members listed is open: each class described that extends it
 * joins, carrying the fields its super class's constructor stores.
 */
public class AbstractUnionTest {

	final static AbstractUnion TEST_ONE = new AbstractUnionCircle(1, 2, 3);
	final static AbstractUnion TEST_TWO = new AbstractUnionRectangle(3, 4, 5, 6);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassUnion descriptor = (DataClassUnion) context.getDescriptor(AbstractUnion.class);
		Assertions.assertEquals(AbstractUnion.class, descriptor.typeClass());
		Assertions.assertFalse(descriptor.isSealed());

		// A union initially has no implementations.
		Assertions.assertEquals(0, descriptor.memberTypes().length);

		context.getDescriptor(AbstractUnionCircle.class);

		Class<?>[] components = descriptor.memberTypes();
		Assertions.assertEquals(1, components.length);

		DataClass dataClass = context.getDescriptor(components[0]);
		Assertions.assertTrue(dataClass instanceof DataClassRecord);
		Assertions.assertEquals(AbstractUnionCircle.class, dataClass.typeClass());
	}

	/** No member stands for a subclass, so a reader describes the class before it asks. */
	@Test
	public void aSubclassIsAMemberOnceDescribed() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(AbstractUnion.class);

		Assertions.assertFalse(union.isMemberType(AbstractUnionRectangle.class));
		context.getDescriptor(AbstractUnionRectangle.class);
		Assertions.assertTrue(union.isMemberType(AbstractUnionRectangle.class));
	}

	@Test
	public void eachMemberHasTheSuperClassFieldsFirst() throws Throwable {
		Assertions.assertEquals(List.of("x", "y", "radius"), names(AbstractUnionCircle.class));
		Assertions.assertEquals(List.of("x", "y", "width", "height"), names(AbstractUnionRectangle.class));
	}

	@Test
	public void eachMemberIsBuiltByItsConstructorFromWhatItsFieldsRead() throws Throwable {
		for (AbstractUnion member : List.of(TEST_ONE, TEST_TWO)) {
			DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(member.getClass());
			Object[] values = Arrays.stream(descriptor.fields()).map(field -> field.get(member)).toArray();

			Assertions.assertEquals(member, descriptor.constructor().invoke(values));
		}
	}

	@Test
	public void theListAndTheArrayAreEachAnArrayOfTheUnion() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(AbstractUnion.class);
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(AbstractUnionList.class);

		Assertions.assertEquals(List.of("list", "array"),
				Arrays.stream(holder.fields()).map(DataClassField::name).toList());
		for (DataClassField field : holder.fields()) {
			Assertions.assertSame(union, ((DataClassArray) field.dataClass()).arrayDataClass(), field.name());
		}
	}

	@Test
	public void aClassThatDoesNotExtendTheUnionIsNoMember() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(AbstractUnion.class);

		Assertions.assertFalse(union.isMemberType(String.class));
		Assertions.assertThrows(DataBindException.class, () -> union.checkIsMember("not a shape"));
	}

	private List<String> names(Class<?> type) throws DataBindException {
		return Arrays.stream(((DataClassRecord) context.getDescriptor(type)).fields()).map(DataClassField::name).toList();
	}
}
