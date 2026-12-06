/*
 * Copyright (c) 2020, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package io.ltr8.test.bind;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.ImmutableAtom;
import io.ltr8.test.data.SimpleEnum;
import io.ltr8.test.data.UUIDBridge;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class ImmutableAtomTest {

	final static SimpleEnum ENUM_TEST = SimpleEnum.THREE;
	final static String STR_TEST = "test";
	final static boolean BOOL_TEST = true;
	final static Optional<String> OPTION_TEST = Optional.of("foo");

	ImmutableAtom test = new ImmutableAtom(ENUM_TEST, STR_TEST, BOOL_TEST, OPTION_TEST);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().registerAtom(UUID.class, new UUIDBridge()).build();
	}

	@Test
	public void checkDescriptor() throws Throwable {
		DataClass descriptor = context.getDescriptor(UUID.class);

		Assertions.assertNotNull(descriptor);
		Assertions.assertInstanceOf(DataClassAtom.class, descriptor);
		DataClassAtom descriptorAtom = (DataClassAtom) descriptor;

		Assertions.assertEquals(UUID.class, descriptorAtom.typeClass());
		Assertions.assertEquals(String.class, descriptorAtom.dataClass());
	}

	@Test
	public void eachFieldIsAnAtomAndOnlyThePrimitiveIsRequired() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(ImmutableAtom.class)).fields();

		Assertions.assertEquals(List.of("enumCount", "str", "bool", "optional"),
				Arrays.stream(fields).map(DataClassField::name).toList());
		Assertions.assertEquals(List.of(SimpleEnum.class, String.class, boolean.class, String.class),
				Arrays.stream(fields).map(DataClassField::type).toList());
		Assertions.assertTrue(Arrays.stream(fields).allMatch(field -> field.dataClass() instanceof DataClassAtom));
		Assertions.assertEquals(List.of(false, false, true, false),
				Arrays.stream(fields).map(DataClassField::isRequired).toList());
	}

	@Test
	public void anEnumFieldIsBridgedToTheConstantsName() throws Throwable {
		DataClass enumClass = ((DataClassRecord) context.getDescriptor(ImmutableAtom.class)).fields()[0].dataClass();
		DataClassBridge bridge = enumClass.bridge().orElseThrow();

		Assertions.assertEquals(String.class, enumClass.dataClass());
		Assertions.assertEquals("THREE", bridge.toData(ENUM_TEST));
		Assertions.assertSame(ENUM_TEST, bridge.toObject("THREE"));
	}

	@Test
	public void eachFieldReadsTheValueItsConstructorArgumentSetAnOptionalUnwrapped() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ImmutableAtom.class);

		Assertions.assertEquals(List.of(ENUM_TEST, STR_TEST, BOOL_TEST, "foo"),
				Arrays.stream(descriptor.fields()).map(field -> field.get(test)).toList());
	}

	@Test
	public void theConstructorWrapsTheOptionalsValueOrItsAbsence() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ImmutableAtom.class);

		ImmutableAtom present = (ImmutableAtom) descriptor.constructor()
				.invoke(new Object[] { ENUM_TEST, STR_TEST, BOOL_TEST, "foo" });
		ImmutableAtom absent = (ImmutableAtom) descriptor.constructor()
				.invoke(new Object[] { ENUM_TEST, STR_TEST, BOOL_TEST, null });

		Assertions.assertEquals(List.of(ENUM_TEST, STR_TEST, BOOL_TEST, OPTION_TEST),
				List.of(present.enumCount(), present.str(), present.bool(), present.optional()));
		Assertions.assertEquals(Optional.empty(), absent.optional());
	}
}
