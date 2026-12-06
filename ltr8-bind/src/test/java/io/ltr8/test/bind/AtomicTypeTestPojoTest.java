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
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.AtomicTypeTestPojo;

public class AtomicTypeTestPojoTest {

	private final static boolean pBoolean = false;
	private final static Boolean oBoolean = Boolean.TRUE;
	private final static byte pByte = 1;
	private final static Byte oByte = Byte.valueOf((byte) 2);
	private final static char pChar = 3;
	private final static Character oChar = Character.valueOf((char) 103);
	private final static short pShort = 4;
	private final static Short oShort = Short.valueOf((short) 5);
	private final static int pInteger = 42;
	private final static Integer oInteger = Integer.valueOf(6);
	private final static long pLong = 7;
	private final static Long oLong = Long.valueOf(10l);
	private final static float pFloat = 12.42f;
	private final static Float oFloat = Float.valueOf(13.54f);
	private final static double pDouble = 56.34d;
	private final static Double oDouble = Double.valueOf(123.456d);
	private final static String string = "test";

	private static final Map<String, Object> VALUES = new HashMap<>();

	static {
		VALUES.put("pBoolean", pBoolean);
		VALUES.put("oBoolean", oBoolean);
		VALUES.put("pByte", pByte);
		VALUES.put("oByte", oByte);
		VALUES.put("pChar", pChar);
		VALUES.put("oChar", oChar);
		VALUES.put("pShort", pShort);
		VALUES.put("oShort", oShort);
		VALUES.put("pInteger", pInteger);
		VALUES.put("oInteger", oInteger);
		VALUES.put("pLong", pLong);
		VALUES.put("oLong", oLong);
		VALUES.put("pFloat", pFloat);
		VALUES.put("oFloat", oFloat);
		VALUES.put("pDouble", pDouble);
		VALUES.put("oDouble", oDouble);
		VALUES.put("string", string);
	}

	final static AtomicTypeTestPojo test = new AtomicTypeTestPojo();

	static {
		test.setpBoolean(pBoolean);
		test.setoBoolean(oBoolean);
		test.setpByte(pByte);
		test.setoByte(oByte);
		test.setpChar(pChar);
		test.setoChar(oChar);
		test.setpShort(pShort);
		test.setoShort(oShort);
		test.setpInteger(pInteger);
		test.setoInteger(oInteger);
		test.setpLong(pLong);
		test.setoLong(oLong);
		test.setpFloat(pFloat);
		test.setoFloat(oFloat);
		test.setpDouble(pDouble);
		test.setoDouble(oDouble);
		test.setString(string);
	}

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicTypeTestPojo.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(AtomicTypeTestPojo.class, descriptor.typeClass());
		Assertions.assertEquals(AtomicTypeTestPojo.class, descriptor.dataClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(17, fields.length);

		// For POJO these fields are in alpha order.

		DataClassField fieldOBoolean = fields[0];
		Assertions.assertEquals("oBoolean", fieldOBoolean.name());
		Assertions.assertEquals(Boolean.class, fieldOBoolean.type());
		Assertions.assertEquals(false, fieldOBoolean.isRequired());

		DataClassField fieldOByte = fields[1];
		Assertions.assertEquals("oByte", fieldOByte.name());
		Assertions.assertEquals(Byte.class, fieldOByte.type());
		Assertions.assertEquals(false, fieldOByte.isRequired());

		DataClassField fieldOChar = fields[2];
		Assertions.assertEquals("oChar", fieldOChar.name());
		Assertions.assertEquals(Character.class, fieldOChar.type());
		Assertions.assertEquals(false, fieldOChar.isRequired());

		DataClassField fieldODouble = fields[3];
		Assertions.assertEquals("oDouble", fieldODouble.name());
		Assertions.assertEquals(Double.class, fieldODouble.type());
		Assertions.assertEquals(false, fieldODouble.isRequired());

		DataClassField fieldOFloat = fields[4];
		Assertions.assertEquals("oFloat", fieldOFloat.name());
		Assertions.assertEquals(Float.class, fieldOFloat.type());
		Assertions.assertEquals(false, fieldOFloat.isRequired());

		DataClassField fieldOInteger = fields[5];
		Assertions.assertEquals("oInteger", fieldOInteger.name());
		Assertions.assertEquals(Integer.class, fieldOInteger.type());
		Assertions.assertEquals(false, fieldOInteger.isRequired());

		DataClassField fieldOLong = fields[6];
		Assertions.assertEquals("oLong", fieldOLong.name());
		Assertions.assertEquals(Long.class, fieldOLong.type());
		Assertions.assertEquals(false, fieldOLong.isRequired());

		DataClassField fieldOShort = fields[7];
		Assertions.assertEquals("oShort", fieldOShort.name());
		Assertions.assertEquals(Short.class, fieldOShort.type());
		Assertions.assertEquals(false, fieldOShort.isRequired());

		DataClassField fieldPBoolean = fields[8];
		Assertions.assertEquals("pBoolean", fieldPBoolean.name());
		Assertions.assertEquals(boolean.class, fieldPBoolean.type());
		Assertions.assertEquals(true, fieldPBoolean.isRequired());

		DataClassField fieldPByte = fields[9];
		Assertions.assertEquals("pByte", fieldPByte.name());
		Assertions.assertEquals(byte.class, fieldPByte.type());
		Assertions.assertEquals(true, fieldPByte.isRequired());

		DataClassField fieldPChar = fields[10];
		Assertions.assertEquals("pChar", fieldPChar.name());
		Assertions.assertEquals(char.class, fieldPChar.type());
		Assertions.assertEquals(true, fieldPChar.isRequired());

		DataClassField fieldPDouble = fields[11];
		Assertions.assertEquals("pDouble", fieldPDouble.name());
		Assertions.assertEquals(double.class, fieldPDouble.type());
		Assertions.assertEquals(true, fieldPDouble.isRequired());

		DataClassField fieldPFloat = fields[12];
		Assertions.assertEquals("pFloat", fieldPFloat.name());
		Assertions.assertEquals(float.class, fieldPFloat.type());
		Assertions.assertEquals(true, fieldPFloat.isRequired());

		DataClassField fieldPInteger = fields[13];
		Assertions.assertEquals("pInteger", fieldPInteger.name());
		Assertions.assertEquals(int.class, fieldPInteger.type());
		Assertions.assertEquals(true, fieldPInteger.isRequired());

		DataClassField fieldPLong = fields[14];
		Assertions.assertEquals("pLong", fieldPLong.name());
		Assertions.assertEquals(long.class, fieldPLong.type());
		Assertions.assertEquals(true, fieldPLong.isRequired());

		DataClassField fieldPShort = fields[15];
		Assertions.assertEquals("pShort", fieldPShort.name());
		Assertions.assertEquals(short.class, fieldPShort.type());
		Assertions.assertEquals(true, fieldPShort.isRequired());

		DataClassField fieldString = fields[16];
		Assertions.assertEquals("string", fieldString.name());
		Assertions.assertEquals(String.class, fieldString.type());
		Assertions.assertEquals(false, fieldString.isRequired());

	}

	@Test
	public void eachFieldIsAnAtomOfItsDeclaredType() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicTypeTestPojo.class);

		for (DataClassField field : descriptor.fields()) {
			Assertions.assertInstanceOf(DataClassAtom.class, field.dataClass(), field.name());
			Assertions.assertEquals(field.type(), field.dataClass().typeClass(), field.name());
		}
	}

	@Test
	public void eachFieldReadsTheValueItsSetterWrote() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicTypeTestPojo.class);

		Map<String, Object> read = new HashMap<>();
		for (DataClassField field : descriptor.fields()) {
			Assertions.assertTrue(field.isPresent(test), field.name());
			read.put(field.name(), field.get(test));
		}
		Assertions.assertEquals(VALUES, read);
	}

	@Test
	public void eachFieldsSetterWritesTheValueItsAccessorReads() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicTypeTestPojo.class);
		Assertions.assertNotNull(descriptor.creator());
		AtomicTypeTestPojo object = (AtomicTypeTestPojo) descriptor.creator().invoke();

		for (DataClassField field : descriptor.fields()) {
			Assertions.assertTrue(field.setter().isPresent(), field.name());
			field.set(object, VALUES.get(field.name()));
			Assertions.assertEquals(VALUES.get(field.name()), field.get(object), field.name());
		}
	}

	@Test
	public void theConstructorSetsEachFieldFromItsSlot() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicTypeTestPojo.class);

		AtomicTypeTestPojo object = (AtomicTypeTestPojo) descriptor.constructor().invoke(inFieldOrder(descriptor));

		Assertions.assertEquals(pBoolean, object.getpBoolean());
		Assertions.assertEquals(oBoolean, object.getoBoolean());
		Assertions.assertEquals(pByte, object.getpByte());
		Assertions.assertEquals(oByte, object.getoByte());
		Assertions.assertEquals(pChar, object.getpChar());
		Assertions.assertEquals(oChar, object.getoChar());
		Assertions.assertEquals(pShort, object.getpShort());
		Assertions.assertEquals(oShort, object.getoShort());
		Assertions.assertEquals(pInteger, object.getpInteger());
		Assertions.assertEquals(oInteger, object.getoInteger());
		Assertions.assertEquals(pLong, object.getpLong());
		Assertions.assertEquals(oLong, object.getoLong());
		Assertions.assertEquals(pFloat, object.getpFloat());
		Assertions.assertEquals(oFloat, object.getoFloat());
		Assertions.assertEquals(pDouble, object.getpDouble());
		Assertions.assertEquals(oDouble, object.getoDouble());
		Assertions.assertEquals(string, object.getString());
	}

	@Test
	public void aNullReferenceIsAbsentAndAPrimitiveIsAlwaysPresent() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicTypeTestPojo.class);
		AtomicTypeTestPojo empty = new AtomicTypeTestPojo();

		for (DataClassField field : descriptor.fields()) {
			Assertions.assertEquals(field.type().isPrimitive(), field.isPresent(empty), field.name());
		}
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(AtomicTypeTestPojo.class);
		Object[] values = inFieldOrder(descriptor);
		values[descriptor.fieldIndex().get("pBoolean")] = "error";

		Assertions.assertThrows(ClassCastException.class, () -> descriptor.constructor().invoke(values));
	}

	private static Object[] inFieldOrder(DataClassRecord descriptor) {
		return Arrays.stream(descriptor.fields()).map(field -> VALUES.get(field.name())).toArray();
	}
}
