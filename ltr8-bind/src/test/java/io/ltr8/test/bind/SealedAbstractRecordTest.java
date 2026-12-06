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
import io.ltr8.test.data.SealedAbstractRecord.RecordCircle;
import io.ltr8.test.data.SealedAbstractRecord.RecordPoint;
import io.ltr8.test.data.SealedAbstractRecord.SealedShape;
import io.ltr8.test.data.SealedAbstractRecord.SealedShapeList;

/** A sealed abstract class is a union of the classes it permits, each a hand-written {@code @Record} class. */
public class SealedAbstractRecordTest {

	final static SealedShape TEST_ONE = new RecordPoint(1, 2);
	final static SealedShape TEST_TWO = new RecordCircle(3, 4, 5);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassUnion descriptor = (DataClassUnion) context.getDescriptor(SealedShape.class);
		Assertions.assertEquals(SealedShape.class, descriptor.typeClass());

		Class<?>[] components = descriptor.memberTypes();
		Assertions.assertEquals(2, components.length);

		DataClass memberType = context.getDescriptor(components[0]);
		Assertions.assertTrue(memberType instanceof DataClassRecord);
		Assertions.assertEquals(RecordPoint.class, memberType.typeClass());

		DataClass memberCircle = context.getDescriptor(components[1]);
		Assertions.assertTrue(memberCircle instanceof DataClassRecord);
		Assertions.assertEquals(RecordCircle.class, memberCircle.typeClass());
	}

	/** {@code RecordPoint} is non-sealed, so a class extending it may be met that no analysis could list. */
	@Test
	public void aNonSealedMemberLeavesTheUnionOpen() throws Throwable {
		Assertions.assertFalse(((DataClassUnion) context.getDescriptor(SealedShape.class)).isSealed());
	}

	@Test
	public void eachMemberIsBuiltByItsConstructorFromWhatItsFieldsRead() throws Throwable {
		for (SealedShape member : List.of(TEST_ONE, TEST_TWO)) {
			DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(member.getClass());
			Object[] values = Arrays.stream(descriptor.fields()).map(field -> field.get(member)).toArray();

			Assertions.assertEquals(member, descriptor.constructor().invoke(values));
		}
	}

	@Test
	public void theListAndTheArrayAreEachAnArrayOfTheUnion() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(SealedShape.class);
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(SealedShapeList.class);

		Assertions.assertEquals(List.of("list", "array"),
				Arrays.stream(holder.fields()).map(DataClassField::name).toList());
		for (DataClassField field : holder.fields()) {
			Assertions.assertSame(union, ((DataClassArray) field.dataClass()).arrayDataClass(), field.name());
		}
	}

	@Test
	public void theConstructorTakesTheListAndTheArrayOfMembers() throws Throwable {
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(SealedShapeList.class);
		List<SealedShape> list = List.of(TEST_ONE, TEST_TWO);
		SealedShape[] array = { TEST_TWO, TEST_ONE };

		SealedShapeList built = (SealedShapeList) holder.constructor().invoke(new Object[] { list, array });

		Assertions.assertSame(list, built.list());
		Assertions.assertSame(array, built.array());
	}

	@Test
	public void aClassOutsideTheHierarchyIsNoMember() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(SealedShape.class);

		Assertions.assertFalse(union.isMemberType(String.class));
		Assertions.assertThrows(DataBindException.class, () -> union.checkIsMember("not a shape"));
	}
}
