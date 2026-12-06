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
import java.util.Set;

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
import io.ltr8.test.data.SealedUnionRecord.RecordCircle;
import io.ltr8.test.data.SealedUnionRecord.RecordPoint;
import io.ltr8.test.data.SealedUnionRecord.SealedShape;
import io.ltr8.test.data.SealedUnionRecord.SealedShapeList;

/**
 * A sealed interface is a union of the Java records it permits; a member may carry a component of its own that is an
 * embedded {@code @Union}.
 */
public class SealedUnionRecordTest {

	final static SealedShape TEST_ONE = new RecordPoint(1, 2);
	final static SealedShape TEST_TWO = new RecordCircle(3, 4, 5, "test");

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassUnion descriptor = (DataClassUnion) context.getDescriptor(SealedShape.class);
		Assertions.assertEquals(SealedShape.class, descriptor.typeClass());
		Assertions.assertTrue(descriptor.isSealed());

		Class<?>[] components = descriptor.memberTypes();
		Assertions.assertEquals(2, components.length);

		DataClass memberType = context.getDescriptor(components[0]);
		Assertions.assertTrue(memberType instanceof DataClassRecord);
		Assertions.assertEquals(RecordPoint.class, memberType.typeClass());

		DataClass memberTypeCircle = context.getDescriptor(components[1]);
		Assertions.assertTrue(memberTypeCircle instanceof DataClassRecord);
		Assertions.assertEquals(RecordCircle.class, memberTypeCircle.typeClass());
	}

	@Test
	public void eachMemberIsDescribedByItsWireNames() throws Throwable {
		Assertions.assertEquals(List.of("x", "y"), names(RecordPoint.class));
		Assertions.assertEquals(List.of("x", "y", "radius", "tag"), names(RecordCircle.class));
	}

	@Test
	public void eachMemberIsBuiltByItsConstructorFromWhatItsFieldsRead() throws Throwable {
		for (SealedShape member : List.of(TEST_ONE, TEST_TWO, new RecordCircle(3, 4, 5, 6))) {
			DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(member.getClass());
			Object[] values = Arrays.stream(descriptor.fields()).map(field -> field.get(member)).toArray();

			Assertions.assertEquals(member, descriptor.constructor().invoke(values));
		}
	}

	@Test
	public void anEmbeddedUnionComponentIsAUnionOfTheClassesItLists() throws Throwable {
		DataClassField tag = ((DataClassRecord) context.getDescriptor(RecordCircle.class)).fields()[3];
		DataClassUnion union = (DataClassUnion) tag.dataClass();

		Assertions.assertEquals(Object.class, tag.type());
		Assertions.assertEquals(Set.of(String.class, Integer.class), Set.of(union.memberTypes()));
		Assertions.assertTrue(union.isSealed());
	}

	/** The embedded union is checked on the way in and on the way out, so neither direction carries a non-member. */
	@Test
	public void anEmbeddedUnionComponentRefusesAValueOfNoClassItLists() throws Throwable {
		DataClassRecord circle = (DataClassRecord) context.getDescriptor(RecordCircle.class);
		DataClassField tag = circle.fields()[3];

		Assertions.assertThrows(DataBindException.class,
				() -> circle.constructor().invoke(new Object[] { 3, 4, 5, 6L }));
		Assertions.assertThrows(DataBindException.class, () -> tag.accessor().invoke(new RecordCircle(3, 4, 5, 6L)));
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
	public void aClassOutsideTheHierarchyIsNoMember() throws Throwable {
		DataClassUnion union = (DataClassUnion) context.getDescriptor(SealedShape.class);

		Assertions.assertFalse(union.isMemberType(String.class));
		Assertions.assertThrows(DataBindException.class, () -> union.checkIsMember("not a shape"));
	}

	private List<String> names(Class<?> type) throws DataBindException {
		return Arrays.stream(((DataClassRecord) context.getDescriptor(type)).fields()).map(DataClassField::name).toList();
	}
}
