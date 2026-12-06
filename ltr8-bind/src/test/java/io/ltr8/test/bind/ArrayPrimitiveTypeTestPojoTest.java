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

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.ArrayPrimitiveTypeTestPojo;

public class ArrayPrimitiveTypeTestPojoTest {

	private final static boolean[] pBoolean = new boolean[] { false };
	private final static Boolean[] oBoolean = new Boolean[] { Boolean.TRUE };
	private final static byte[] pByte = new byte[] { 1 };
	private final static Byte[] oByte = new Byte[] { Byte.valueOf((byte) 2) };
	private final static char[] pChar = new char[] { 3 };
	private final static Character[] oChar = new Character[] { Character.valueOf((char) 103) };
	private final static short[] pShort = new short[] { 4 };
	private final static Short[] oShort = new Short[] { Short.valueOf((short) 5) };
	private final static int[] pInteger = new int[] { 42 };
	private final static Integer[] oInteger = new Integer[] { Integer.valueOf(6) };
	private final static long[] pLong = new long[] { 7 };
	private final static Long[] oLong = new Long[] { Long.valueOf(10l) };
	private final static float[] pFloat = new float[] { 12.42f };
	private final static Float[] oFloat = new Float[] { Float.valueOf(13.54f) };
	private final static double[] pDouble = new double[] { 56.34d };
	private final static Double[] oDouble = new Double[] { Double.valueOf(123.456d) };
	private final static String[] string = new String[] { "test" };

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

	final static ArrayPrimitiveTypeTestPojo test = new ArrayPrimitiveTypeTestPojo();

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

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ArrayPrimitiveTypeTestPojo.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(ArrayPrimitiveTypeTestPojo.class, descriptor.typeClass());
		Assertions.assertEquals(ArrayPrimitiveTypeTestPojo.class, descriptor.dataClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(17, fields.length);

		// For POJO these fields are in alpha order.

		DataClassField fieldOBoolean = fields[0];
		Assertions.assertEquals("oBoolean", fieldOBoolean.name());
		Assertions.assertEquals(Boolean[].class, fieldOBoolean.type());
		Assertions.assertEquals(false, fieldOBoolean.isRequired());

		DataClassField fieldOByte = fields[1];
		Assertions.assertEquals("oByte", fieldOByte.name());
		Assertions.assertEquals(Byte[].class, fieldOByte.type());
		Assertions.assertEquals(false, fieldOByte.isRequired());

		DataClassField fieldOChar = fields[2];
		Assertions.assertEquals("oChar", fieldOChar.name());
		Assertions.assertEquals(Character[].class, fieldOChar.type());
		Assertions.assertEquals(false, fieldOChar.isRequired());

		DataClassField fieldODouble = fields[3];
		Assertions.assertEquals("oDouble", fieldODouble.name());
		Assertions.assertEquals(Double[].class, fieldODouble.type());
		Assertions.assertEquals(false, fieldODouble.isRequired());

		DataClassField fieldOFloat = fields[4];
		Assertions.assertEquals("oFloat", fieldOFloat.name());
		Assertions.assertEquals(Float[].class, fieldOFloat.type());
		Assertions.assertEquals(false, fieldOFloat.isRequired());

		DataClassField fieldOInteger = fields[5];
		Assertions.assertEquals("oInteger", fieldOInteger.name());
		Assertions.assertEquals(Integer[].class, fieldOInteger.type());
		Assertions.assertEquals(false, fieldOInteger.isRequired());

		DataClassField fieldOLong = fields[6];
		Assertions.assertEquals("oLong", fieldOLong.name());
		Assertions.assertEquals(Long[].class, fieldOLong.type());
		Assertions.assertEquals(false, fieldOLong.isRequired());

		DataClassField fieldOShort = fields[7];
		Assertions.assertEquals("oShort", fieldOShort.name());
		Assertions.assertEquals(Short[].class, fieldOShort.type());
		Assertions.assertEquals(false, fieldOShort.isRequired());

		DataClassField fieldPBoolean = fields[8];
		Assertions.assertEquals("pBoolean", fieldPBoolean.name());
		Assertions.assertEquals(boolean[].class, fieldPBoolean.type());
		Assertions.assertEquals(false, fieldOBoolean.isRequired());

		DataClassField fieldPByte = fields[9];
		Assertions.assertEquals("pByte", fieldPByte.name());
		Assertions.assertEquals(byte[].class, fieldPByte.type());
		Assertions.assertEquals(false, fieldPByte.isRequired());

		DataClassField fieldPChar = fields[10];
		Assertions.assertEquals("pChar", fieldPChar.name());
		Assertions.assertEquals(char[].class, fieldPChar.type());
		Assertions.assertEquals(false, fieldPChar.isRequired());

		DataClassField fieldPDouble = fields[11];
		Assertions.assertEquals("pDouble", fieldPDouble.name());
		Assertions.assertEquals(double[].class, fieldPDouble.type());
		Assertions.assertEquals(false, fieldPDouble.isRequired());

		DataClassField fieldPFloat = fields[12];
		Assertions.assertEquals("pFloat", fieldPFloat.name());
		Assertions.assertEquals(float[].class, fieldPFloat.type());
		Assertions.assertEquals(false, fieldPFloat.isRequired());

		DataClassField fieldPInteger = fields[13];
		Assertions.assertEquals("pInteger", fieldPInteger.name());
		Assertions.assertEquals(int[].class, fieldPInteger.type());
		Assertions.assertEquals(false, fieldPInteger.isRequired());

		DataClassField fieldPLong = fields[14];
		Assertions.assertEquals("pLong", fieldPLong.name());
		Assertions.assertEquals(long[].class, fieldPLong.type());
		Assertions.assertEquals(false, fieldPLong.isRequired());

		DataClassField fieldPShort = fields[15];
		Assertions.assertEquals("pShort", fieldPShort.name());
		Assertions.assertEquals(short[].class, fieldPShort.type());
		Assertions.assertEquals(false, fieldPShort.isRequired());

		DataClassField fieldString = fields[16];
		Assertions.assertEquals("string", fieldString.name());
		Assertions.assertEquals(String[].class, fieldString.type());
		Assertions.assertEquals(false, fieldString.isRequired());

	}

	@Test
	public void eachFieldIsAnArrayOfAtomsOfItsComponentType() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ArrayPrimitiveTypeTestPojo.class);

		for (DataClassField field : descriptor.fields()) {
			DataClassArray array = Assertions.assertInstanceOf(DataClassArray.class, field.dataClass(), field.name());
			Assertions.assertEquals(field.type(), array.typeClass(), field.name());
			Assertions.assertInstanceOf(DataClassAtom.class, array.arrayDataClass(), field.name());
			Assertions.assertEquals(field.type().getComponentType(), array.arrayDataClass().typeClass(), field.name());
		}
	}

	@Test
	public void eachArraysHandlesReadItsElements() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ArrayPrimitiveTypeTestPojo.class);

		for (DataClassField field : descriptor.fields()) {
			Assertions.assertTrue(field.isPresent(test), field.name());
			Assertions.assertEquals(boxed(VALUES.get(field.name())),
					elements((DataClassArray) field.dataClass(), field.get(test)), field.name());
		}
	}

	@Test
	public void eachArraysHandlesBuildAnArrayOfItsType() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ArrayPrimitiveTypeTestPojo.class);

		for (DataClassField field : descriptor.fields()) {
			Object expected = VALUES.get(field.name());
			Object built = built((DataClassArray) field.dataClass(), boxed(expected));
			Assertions.assertEquals(field.type(), built.getClass(), field.name());
			Assertions.assertTrue(Objects.deepEquals(expected, built), field.name());
		}
	}

	@Test
	public void eachFieldsSetterWritesTheValueItsAccessorReads() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ArrayPrimitiveTypeTestPojo.class);
		ArrayPrimitiveTypeTestPojo object = (ArrayPrimitiveTypeTestPojo) descriptor.creator().invoke();

		for (DataClassField field : descriptor.fields()) {
			Assertions.assertFalse(field.isPresent(object), field.name());
			field.set(object, VALUES.get(field.name()));
			Assertions.assertSame(VALUES.get(field.name()), field.get(object), field.name());
		}
	}

	@Test
	public void theConstructorSetsEachFieldFromItsSlot() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ArrayPrimitiveTypeTestPojo.class);

		ArrayPrimitiveTypeTestPojo object = (ArrayPrimitiveTypeTestPojo) descriptor.constructor()
				.invoke(inFieldOrder(descriptor));

		Assertions.assertTrue(Arrays.equals(pBoolean, object.getpBoolean()));
		Assertions.assertTrue(Arrays.equals(oBoolean, object.getoBoolean()));
		Assertions.assertTrue(Arrays.equals(pByte, object.getpByte()));
		Assertions.assertTrue(Arrays.equals(oByte, object.getoByte()));
		Assertions.assertTrue(Arrays.equals(pChar, object.getpChar()));
		Assertions.assertTrue(Arrays.equals(oChar, object.getoChar()));
		Assertions.assertTrue(Arrays.equals(pShort, object.getpShort()));
		Assertions.assertTrue(Arrays.equals(oShort, object.getoShort()));
		Assertions.assertTrue(Arrays.equals(pInteger, object.getpInteger()));
		Assertions.assertTrue(Arrays.equals(oInteger, object.getoInteger()));
		Assertions.assertTrue(Arrays.equals(pLong, object.getpLong()));
		Assertions.assertTrue(Arrays.equals(oLong, object.getoLong()));
		Assertions.assertTrue(Arrays.equals(pFloat, object.getpFloat()));
		Assertions.assertTrue(Arrays.equals(oFloat, object.getoFloat()));
		Assertions.assertTrue(Arrays.equals(pDouble, object.getpDouble()));
		Assertions.assertTrue(Arrays.equals(oDouble, object.getoDouble()));
		Assertions.assertTrue(Arrays.equals(string, object.getString()));
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ArrayPrimitiveTypeTestPojo.class);
		Object[] values = inFieldOrder(descriptor);
		values[descriptor.fieldIndex().get("pBoolean")] = "error";

		Assertions.assertThrows(ClassCastException.class, () -> descriptor.constructor().invoke(values));
	}

	private static Object[] inFieldOrder(DataClassRecord descriptor) {
		return Arrays.stream(descriptor.fields()).map(field -> VALUES.get(field.name())).toArray();
	}

	private static List<Object> boxed(Object array) {
		List<Object> elements = new ArrayList<>();
		for (int x = 0; x < Array.getLength(array); x++) {
			elements.add(Array.get(array, x));
		}
		return elements;
	}

	/** The elements of {@code value} as the array descriptor's size, iterator and get handles read them. */
	private static List<Object> elements(DataClassArray array, Object value) throws Throwable {
		int size = (int) array.size().invoke(value);
		Object iterator = array.iterator().invoke(value);
		List<Object> elements = new ArrayList<>();
		for (int x = 0; x < size; x++) {
			elements.add(array.get().invoke(value, iterator));
		}
		return elements;
	}

	/** An array the descriptor's constructor, iterator and put handles build of {@code elements}. */
	private static Object built(DataClassArray array, List<Object> elements) throws Throwable {
		Object value = array.constructor().invoke(elements.size());
		Object iterator = array.iterator().invoke(value);
		for (Object element : elements) {
			array.put().invoke(value, iterator, element);
		}
		return value;
	}
}
