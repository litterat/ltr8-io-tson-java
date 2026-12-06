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

import io.ltr8.bind.bridge.ToData;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.ToDataBridges.AbstractWithConstructor;
import io.ltr8.test.data.ToDataBridges.Carrier;
import io.ltr8.test.data.ToDataBridges.ConstructorTakesSubtype;
import io.ltr8.test.data.ToDataBridges.ConstructorTakesSupertype;
import io.ltr8.test.data.ToDataBridges.DeclaresToDataInheritingADefault;
import io.ltr8.test.data.ToDataBridges.InheritsFromBase;
import io.ltr8.test.data.ToDataBridges.InheritsFromInterface;
import io.ltr8.test.data.ToDataBridges.InheritsThroughTypeArgument;
import io.ltr8.test.data.ToDataBridges.InheritsUnboundTypeVariable;
import io.ltr8.test.data.ToDataBridges.InheritsWithoutConstructor;
import io.ltr8.test.data.ToDataBridges.OutOfStock;
import io.ltr8.test.data.ToDataBridges.ParameterizedRecordType;
import io.ltr8.test.data.ToDataBridges.Payload;
import io.ltr8.test.data.ToDataBridges.Problem;
import io.ltr8.test.data.ToDataBridges.ProblemBase;
import io.ltr8.test.data.ToDataBridges.ProtectedConstructor;
import io.ltr8.test.data.ToDataBridges.RawToData;
import io.ltr8.test.data.ToDataBridges.RedeclaresToData;
import io.ltr8.test.data.ToDataBridges.SkuError;
import io.ltr8.test.data.ToDataBridges.SkuMissing;
import io.ltr8.test.data.ToDataBridges.SkuNotFound;
import io.ltr8.test.data.ToDataBridges.SkuNotFoundException;
import io.ltr8.test.data.ToDataBridges.SkuShort;
import io.ltr8.test.data.ToDataBridges.TypeVariableRecordType;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A class implementing {@link ToData}{@code <S>} is described by its record {@code S} through a
 * {@link DataClassBridge}, and only when it declares {@code ToData<S>} itself and has a public constructor taking
 * exactly {@code S}. Every other way of reaching {@code ToData} is refused with a message naming what is wrong.
 */
class ToDataBridgeTest {

	private final DataBindContext context = DataBindContext.builder().build();

	// --- bridged

	@Test
	void anExceptionDeclaringToDataIsDescribedByItsRecord() throws Throwable {
		DataClassRecord descriptor = bridged(SkuNotFoundException.class, SkuNotFound.class);
		DataClassBridge bridge = descriptor.bridge().orElseThrow();

		SkuNotFound record = new SkuNotFound("A-1");
		Object rebuilt = bridge.toObject().invokeWithArguments(record);
		SkuNotFoundException exception = assertInstanceOf(SkuNotFoundException.class, rebuilt);
		assertEquals("A-1", exception.sku());
		assertEquals(record, bridge.toData().invokeWithArguments(exception));
	}

	/** The bridged descriptor's fields and constructor are its record's, so they read and build the record. */
	@Test
	void aBridgedClasssFieldsAndConstructorActOnItsRecord() throws Throwable {
		DataClassRecord descriptor = bridged(SkuNotFoundException.class, SkuNotFound.class);
		SkuNotFound record = new SkuNotFound("A-1");

		Object data = descriptor.bridge().orElseThrow().toData(new SkuNotFoundException(record));
		assertEquals(List.of("A-1"), Arrays.stream(descriptor.fields()).map(field -> field.get(data)).toList());
		assertEquals(record, descriptor.constructor().invoke(new Object[] { "A-1" }));
	}

	@Test
	void subclassesOfABaseWithoutToDataEachBridgeToTheirOwnRecord() throws Throwable {
		DataClassBridge missing = bridged(SkuMissing.class, SkuNotFound.class).bridge().orElseThrow();
		DataClassBridge shortOf = bridged(SkuShort.class, OutOfStock.class).bridge().orElseThrow();

		assertEquals(new OutOfStock("B-2", 3), shortOf.toData(new SkuShort(new OutOfStock("B-2", 3))));
		assertEquals(3, assertInstanceOf(SkuShort.class, shortOf.toObject(new OutOfStock("B-2", 3))).available());
		assertEquals(new SkuNotFound("C-3"), missing.toData(new SkuMissing(new SkuNotFound("C-3"))));
		assertInstanceOf(SkuMissing.class, missing.toObject(new SkuNotFound("C-3")));
	}

	@Test
	void aSubclassRedeclaringItsBasesToDataBridges() throws Throwable {
		bridged(RedeclaresToData.class, Problem.class);
	}

	@Test
	void aClassDeclaringToDataWithAnInterfacesDefaultToDataBridges() throws Throwable {
		DataClassBridge bridge = bridged(DeclaresToDataInheritingADefault.class, SkuNotFound.class).bridge()
				.orElseThrow();

		assertEquals(new SkuNotFound("D-4"),
				bridge.toData(new DeclaresToDataInheritingADefault(new SkuNotFound("D-4"))));
		DeclaresToDataInheritingADefault rebuilt = assertInstanceOf(DeclaresToDataInheritingADefault.class,
				bridge.toObject(new SkuNotFound("D-4")));
		assertEquals("D-4", rebuilt.sku());
	}

	// --- refused: ToData reached other than by the class's own declaration

	@Test
	void aSubclassInheritingToDataFromItsBaseIsToldToDeclareIt() {
		String message = refusal(InheritsFromBase.class);
		assertNames(message, "inherits ToData from", InheritsFromBase.class.getName(), ProblemBase.class.getName(),
				"implements ToData<" + Problem.class.getName() + ">");
		assertFalse(message.contains("constructor"), message);
	}

	@Test
	void aClassInheritingToDataThroughAnInterfaceIsToldToDeclareIt() {
		assertNames(refusal(InheritsFromInterface.class), "inherits ToData from",
				InheritsFromInterface.class.getName(), SkuError.class.getName(),
				"implements ToData<" + SkuNotFound.class.getName() + ">");
	}

	@Test
	void aClassInheritingToDataThroughATypeArgumentIsToldToDeclareIt() {
		assertNames(refusal(InheritsThroughTypeArgument.class), "inherits ToData from",
				InheritsThroughTypeArgument.class.getName(), Carrier.class.getName(), "implements ToData<S>",
				"S its record class");
	}

	@Test
	void aClassInheritingToDataWithoutAConstructorIsToldToDeclareIt() {
		assertNames(refusal(InheritsWithoutConstructor.class), "inherits ToData from",
				InheritsWithoutConstructor.class.getName(), ProblemBase.class.getName(),
				"implements ToData<" + Problem.class.getName() + ">");
	}

	@Test
	void anInheritedRecordTypeLeftATypeVariableIsReportedWithoutNamingARecord() {
		String message = refusal(InheritsUnboundTypeVariable.class);
		assertNames(message, "inherits ToData from", InheritsUnboundTypeVariable.class.getName(),
				Carrier.class.getName(), "implements ToData<S>", "S its record class");
		assertFalse(message.contains(SkuNotFound.class.getName()), message);
		assertFalse(message.contains(Problem.class.getName()), message);
	}

	// --- refused: a declaration that names no record class

	@Test
	void aRawToDataIsRefused() {
		assertNames(refusal(RawToData.class), RawToData.class.getName(), "raw");
	}

	@Test
	void aParameterizedRecordTypeIsRefused() {
		assertNames(refusal(ParameterizedRecordType.class), ParameterizedRecordType.class.getName(),
				"ToData<java.util.List<java.lang.String>>", "parameterized type", "not a class");
	}

	@Test
	void aTypeVariableRecordTypeIsRefused() {
		assertAll(
				() -> assertNames(refusal(TypeVariableRecordType.class), TypeVariableRecordType.class.getName(),
						"ToData<T>", "type variable", "not a class"),
				() -> assertNames(refusal(Carrier.class), Carrier.class.getName(), "ToData<S>", "type variable",
						"not a class"));
	}

	// --- refused: no way to rebuild the class from its record

	@Test
	void anInterfaceDeclaringToDataIsRefused() {
		assertNames(refusal(SkuError.class), SkuError.class.getName(), "is an interface",
				SkuNotFound.class.getName());
	}

	@Test
	void anAbstractClassDeclaringToDataIsRefused() {
		assertNames(refusal(AbstractWithConstructor.class), AbstractWithConstructor.class.getName(), "is abstract",
				SkuNotFound.class.getName());
	}

	@Test
	void aConstructorTakingTheRecordThatIsNotPublicIsRefused() {
		assertNames(refusal(ProtectedConstructor.class), ProtectedConstructor.class.getName(),
				"no public constructor taking " + Problem.class.getName());
	}

	@Test
	void aConstructorTakingASupertypeOfTheRecordIsRefused() {
		assertNames(refusal(ConstructorTakesSupertype.class), ConstructorTakesSupertype.class.getName(),
				"no public constructor taking " + SkuNotFound.class.getName());
	}

	@Test
	void aConstructorTakingASubtypeOfTheRecordIsRefused() {
		assertNames(refusal(ConstructorTakesSubtype.class), ConstructorTakesSubtype.class.getName(),
				"no public constructor taking " + Payload.class.getName());
	}

	@Test
	void aClassThePublicLookupCannotReachIsRefused() {
		assertNames(refusal(NotPublic.class), NotPublic.class.getName(), "public");
	}

	private static class NotPublic implements ToData<Problem> {

		public NotPublic(Problem problem) {
		}

		@Override
		public Problem toData() {
			return new Problem("hidden", 500);
		}
	}

	private DataClassRecord bridged(Class<?> type, Class<?> record) throws DataBindException {
		DataClass descriptor = context.getDescriptor(type);
		DataClassRecord bridged = assertInstanceOf(DataClassRecord.class, descriptor);
		assertEquals(type, bridged.typeClass());
		assertEquals(record, bridged.dataClass());
		assertTrue(bridged.bridge().isPresent());

		DataClassRecord ofRecord = assertInstanceOf(DataClassRecord.class, context.getDescriptor(record));
		assertEquals(fieldShapes(ofRecord.fields()), fieldShapes(bridged.fields()));
		return bridged;
	}

	private static List<String> fieldShapes(DataClassField[] fields) {
		return Arrays.stream(fields).map(field -> field.name() + ":" + field.type().getName()).toList();
	}

	private String refusal(Class<?> type) {
		return assertThrows(DataBindException.class, () -> context.getDescriptor(type)).getMessage();
	}

	private static void assertNames(String message, String... facts) {
		for (String fact : facts) {
			assertTrue(message.contains(fact), () -> "expected '" + fact + "' in:\n" + message);
		}
	}
}
