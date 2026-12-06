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
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.BridgedFields.AbstractBaseBridge;
import io.ltr8.test.data.BridgedFields.Constructed;
import io.ltr8.test.data.BridgedFields.DefaultNumberBridge;
import io.ltr8.test.data.BridgedFields.DirectBridge;
import io.ltr8.test.data.BridgedFields.GenericInterfaceFirstBridge;
import io.ltr8.test.data.BridgedFields.GetterSetter;
import io.ltr8.test.data.BridgedFields.HiddenBaseParsedNumberBridge;
import io.ltr8.test.data.BridgedFields.LongWireBridge;
import io.ltr8.test.data.BridgedFields.ParsedNumberBridge;
import io.ltr8.test.data.BridgedFields.PlainInterfaceFirstBridge;
import io.ltr8.test.data.BridgedFields.PublicField;
import io.ltr8.test.data.BridgedFields.RecordedConstructed;
import io.ltr8.test.data.BridgedFields.RecordedGetterSetter;
import io.ltr8.test.data.BridgedFields.RecordedPublicField;
import io.ltr8.test.data.BridgedFields.RecordingNumberAsText;
import io.ltr8.test.data.BridgedFields.SubInterfaceBridge;
import io.ltr8.test.data.BridgedFields.SubclassedBridge;
import io.ltr8.test.data.BridgedFields.TwoHopBridge;
import io.ltr8.test.data.BridgedFields.TwoLevelsParsedNumberBridge;
import io.ltr8.test.data.BridgedFields.TwoRecordedFields;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodType;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BridgedFieldTest {

	private final DataBindContext context = DataBindContext.builder().build();

	private DataClassField countField(Class<?> type) throws DataBindException {
		DataClassRecord record = assertInstanceOf(DataClassRecord.class, context.getDescriptor(type));
		assertEquals(1, record.fields().length);
		DataClassField count = record.fields()[0];
		assertEquals("count", count.name());
		assertEquals(String.class, count.type(), "the field carries the bridge's wire type");
		assertEquals(String.class, assertInstanceOf(DataClassAtom.class, count.dataClass()).typeClass());
		assertFalse(count.isRequired());
		return count;
	}

	@Test
	void aBridgedGetterAndSetterPairIsDescribedWithASetterTakingTheWireValue() throws DataBindException {
		DataClassField count = countField(GetterSetter.class);

		assertEquals(MethodType.methodType(void.class, GetterSetter.class, String.class),
				count.setter().orElseThrow().type());
		GetterSetter value = new GetterSetter();
		count.set(value, "7");
		assertEquals(7, value.getCount());
		assertEquals("7", count.get(value));
		assertTrue(count.isPresent(value));
		assertFalse(count.isPresent(new GetterSetter()));
	}

	@Test
	void aBridgedPublicFieldIsDescribedWithASetterTakingTheWireValue() throws DataBindException {
		DataClassField count = countField(PublicField.class);

		assertEquals(MethodType.methodType(void.class, PublicField.class, String.class),
				count.setter().orElseThrow().type());
		PublicField value = new PublicField();
		count.set(value, "7");
		assertEquals(7, value.count);
		assertEquals("7", count.get(value));
	}

	@Test
	void aBridgedConstructorArgumentIsDescribedWithNoSetter() throws DataBindException {
		DataClassField count = countField(Constructed.class);

		assertTrue(count.setter().isEmpty());
		assertEquals("7", count.get(new Constructed(7)));
	}

	@Test
	void aBridgedGetterAndSetterPairIsBuiltFromTheWireValueAndFromNoValue() throws Throwable {
		GetterSetter value = new GetterSetter();
		value.setCount(42);

		assertEquals("42", countField(GetterSetter.class).get(value));
		assertEquals(42, ((GetterSetter) construct(GetterSetter.class, "42")).getCount());
		assertNull(((GetterSetter) construct(GetterSetter.class, (Object) null)).getCount());
	}

	@Test
	void aBridgedPublicFieldIsBuiltFromTheWireValueAndFromNoValue() throws Throwable {
		PublicField value = new PublicField();
		value.count = 42;

		DataClassField count = countField(PublicField.class);
		assertEquals("42", count.get(value));
		assertFalse(count.isPresent(new PublicField()));
		assertEquals(42, ((PublicField) construct(PublicField.class, "42")).count);
		assertNull(((PublicField) construct(PublicField.class, (Object) null)).count);
	}

	/** {@code type}'s constructor handle invoked with {@code values}, one per field in order. */
	private Object construct(Class<?> type, Object... values) throws Throwable {
		return ((DataClassRecord) context.getDescriptor(type)).constructor().invoke(values);
	}

	/**
	 * Describes {@code value}'s class in a fresh context, reads each field of {@code value} and builds a value from
	 * what it read, which reads the same.
	 */
	private static void describeReadAndBuild(Object value, int bridgedFields) throws Throwable {
		RecordingNumberAsText.BUILT.clear();
		RecordingNumberAsText.CONVERTED.clear();
		DataBindContext fresh = DataBindContext.builder().build();

		fresh.getDescriptor(value.getClass());
		assertEquals(bridgedFields, RecordingNumberAsText.BUILT.size(), "one bridge per bridged field");
		DataClassRecord record = (DataClassRecord) fresh.getDescriptor(value.getClass());
		assertEquals(bridgedFields, RecordingNumberAsText.BUILT.size(), "and none for a cached descriptor");

		Object[] read = Arrays.stream(record.fields()).map(field -> field.get(value)).toArray();
		Object built = record.constructor().invoke(read);
		assertArrayEquals(read, Arrays.stream(record.fields()).map(field -> field.get(built)).toArray());

		assertEquals(bridgedFields, RecordingNumberAsText.BUILT.size(), "reading and building build none");
		assertEquals(RecordingNumberAsText.BUILT, RecordingNumberAsText.CONVERTED,
				"toData and toObject run on the one bridge built for the field");
	}

	@Test
	void aBridgedGetterAndSetterPairBuildsOneBridgeForBothDirections() throws Throwable {
		RecordedGetterSetter value = new RecordedGetterSetter();
		value.setCount(42);
		describeReadAndBuild(value, 1);
	}

	@Test
	void aBridgedPublicFieldBuildsOneBridgeForBothDirections() throws Throwable {
		RecordedPublicField value = new RecordedPublicField();
		value.count = 42;
		describeReadAndBuild(value, 1);
	}

	@Test
	void aBridgedConstructorArgumentBuildsOneBridgeForBothDirections() throws Throwable {
		describeReadAndBuild(new RecordedConstructed(42), 1);
	}

	@Test
	void eachBridgedFieldBuildsABridgeOfItsOwn() throws Throwable {
		describeReadAndBuild(new TwoRecordedFields(1, 2), 2);
	}

	@Test
	void eachDescriptionBuildsItsOwnBridge() throws Throwable {
		RecordingNumberAsText.BUILT.clear();
		DataBindContext.builder().build().getDescriptor(RecordedConstructed.class);
		DataBindContext.builder().build().getDescriptor(RecordedConstructed.class);
		assertEquals(2, RecordingNumberAsText.BUILT.size());
	}

	/** {@code type}'s one component, an {@code Integer count} bridged as text, read and built both ways. */
	private void assertBridgedCountCarriesTheWireValue(Class<?> type) throws Throwable {
		DataClassField count = countField(type);
		Object value = type.getConstructor(Integer.class).newInstance(42);
		Object absent = type.getConstructor(Integer.class).newInstance((Integer) null);

		assertEquals("42", count.get(value));
		assertFalse(count.isPresent(absent));
		assertEquals(value, construct(type, "42"));
		assertEquals(absent, construct(type, (Object) null));
	}

	@Test
	void aBridgeImplementingDataBridgeItselfCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(DirectBridge.class);
	}

	@Test
	void aBridgeExtendingAnAbstractGenericBaseCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(AbstractBaseBridge.class);
	}

	@Test
	void aBridgeWhoseTypeArgumentsAreBoundTwoSuperClassesApartCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(TwoHopBridge.class);
	}

	@Test
	void aBridgeExtendingAConcreteBridgeCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(SubclassedBridge.class);
	}

	@Test
	void aBridgeListingAPlainInterfaceBeforeDataBridgeCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(PlainInterfaceFirstBridge.class);
	}

	@Test
	void aBridgeListingAGenericInterfaceBeforeDataBridgeCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(GenericInterfaceFirstBridge.class);
	}

	@Test
	void aBridgeImplementingASubInterfaceOfDataBridgeCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(SubInterfaceBridge.class);
	}

	@Test
	void aBridgeInheritingItsMethodsFromAGenericAbstractClassCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(ParsedNumberBridge.class);
	}

	@Test
	void aBridgeInheritingItsMethodsTwoGenericClassesUpCarriesTheWireValueBothWays() throws Throwable {
		assertBridgedCountCarriesTheWireValue(TwoLevelsParsedNumberBridge.class);
	}

	@Test
	void aBridgeInheritingItsMethodsFromAClassThePublicLookupCannotAccessCarriesTheWireValueBothWays()
			throws Throwable {
		assertBridgedCountCarriesTheWireValue(HiddenBaseParsedNumberBridge.class);
	}

	@Test
	void aBridgeInheritingItsMethodsAsDefaultMethodsOfAGenericInterfaceCarriesTheWireValueBothWays()
			throws Throwable {
		assertBridgedCountCarriesTheWireValue(DefaultNumberBridge.class);
	}

	@Test
	void aBridgeToABoxedPrimitiveInheritingItsMethodsCarriesTheWireValueBothWays() throws Throwable {
		DataClassRecord record = assertInstanceOf(DataClassRecord.class, context.getDescriptor(LongWireBridge.class));
		assertEquals(Long.class, record.fields()[0].type());
		LongWireBridge value = new LongWireBridge(42);

		assertEquals(42L, record.fields()[0].get(value));
		assertEquals(value, construct(LongWireBridge.class, 42L));
	}

	@Test
	void aBridgedConstructorArgumentIsBuiltFromTheWireValueAndFromNoValue() throws Throwable {
		DataClassField count = countField(Constructed.class);

		assertEquals("42", count.get(new Constructed(42)));
		assertFalse(count.isPresent(new Constructed(null)));
		assertEquals(42, ((Constructed) construct(Constructed.class, "42")).count());
		assertNull(((Constructed) construct(Constructed.class, (Object) null)).count());
	}
}
