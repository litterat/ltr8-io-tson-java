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
package io.ltr8.bind.scalar;

import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScalarWriteSelectionTest {

	/** Every kind offered, each naming itself in what it writes, so a widened pick would show in the text. */
	private static final ScalarOffer<String> ALL = ScalarOffer.builder(String.class)
			.writesBoolean(v -> "boolean " + v)
			.writesByte(v -> "byte " + v)
			.writesChar(v -> "char " + v)
			.writesShort(v -> "short " + v)
			.writesInt(v -> "int " + v)
			.writesLong(v -> "long " + v)
			.writesFloat(v -> "float " + v)
			.writesDouble(v -> "double " + v)
			.writes(BigInteger.class, v -> "BigInteger " + v)
			.build();

	private static ScalarOffer.Builder<String> offer() {
		return ScalarOffer.builder(String.class);
	}

	private static String refusal(ScalarOffer<String> offer, Class<?> type) {
		return assertThrows(ScalarBindException.class, () -> offer.writer(type)).getMessage();
	}

	@Test
	void aBooleanBindsTheBooleanWriter() throws Throwable {
		assertEquals("boolean true", (String) ALL.writer(boolean.class).invokeExact(true));
	}

	@Test
	void aByteBindsTheByteWriter() throws Throwable {
		assertEquals("byte 1", (String) ALL.writer(byte.class).invokeExact((byte) 1));
	}

	@Test
	void aCharBindsTheCharWriter() throws Throwable {
		assertEquals("char c", (String) ALL.writer(char.class).invokeExact('c'));
	}

	@Test
	void aShortBindsTheShortWriter() throws Throwable {
		assertEquals("short 2", (String) ALL.writer(short.class).invokeExact((short) 2));
	}

	@Test
	void anIntBindsTheIntWriter() throws Throwable {
		assertEquals("int 3", (String) ALL.writer(int.class).invokeExact(3));
	}

	@Test
	void aLongBindsTheLongWriter() throws Throwable {
		assertEquals("long 4", (String) ALL.writer(long.class).invokeExact(4L));
	}

	@Test
	void aFloatBindsTheFloatWriter() throws Throwable {
		assertEquals("float 5.0", (String) ALL.writer(float.class).invokeExact(5f));
	}

	@Test
	void aDoubleBindsTheDoubleWriter() throws Throwable {
		assertEquals("double 6.0", (String) ALL.writer(double.class).invokeExact(6d));
	}

	@Test
	void aReferenceTypeBindsItsOwnWriter() throws Throwable {
		assertEquals("BigInteger 10", (String) ALL.writer(BigInteger.class).invokeExact(BigInteger.TEN));
	}

	@Test
	void aByteTakesAShortWriter() throws Throwable {
		MethodHandle write = offer().writesShort(v -> "short " + v).build().writer(byte.class);

		assertEquals("short 7", (String) write.invokeExact((byte) 7));
	}

	@Test
	void aShortTakesAnIntWriter() throws Throwable {
		MethodHandle write = offer().writesInt(v -> "int " + v).build().writer(short.class);

		assertEquals("int 300", (String) write.invokeExact((short) 300));
	}

	@Test
	void aCharTakesAnIntWriter() throws Throwable {
		MethodHandle write = offer().writesInt(v -> "int " + v).build().writer(char.class);

		assertEquals("int 65", (String) write.invokeExact('A'));
	}

	@Test
	void anIntTakesALongWriter() throws Throwable {
		MethodHandle write = offer().writesLong(v -> "long " + v).build().writer(int.class);

		assertEquals("long 100000", (String) write.invokeExact(100_000));
	}

	@Test
	void anIntTakesADoubleWriter() throws Throwable {
		MethodHandle write = offer().writesDouble(v -> "double " + v).build().writer(int.class);

		assertEquals("double 1.6777217E7", (String) write.invokeExact(16_777_217));
	}

	@Test
	void aFloatTakesADoubleWriter() throws Throwable {
		MethodHandle write = offer().writesDouble(v -> "double " + v).build().writer(float.class);

		assertEquals("double 0.5", (String) write.invokeExact(0.5f));
	}

	@Test
	void aByteTakesADoubleWriterByTransitivity() throws Throwable {
		MethodHandle write = offer().writesDouble(v -> "double " + v).build().writer(byte.class);

		assertEquals("double -3.0", (String) write.invokeExact((byte) -3));
	}

	@Test
	void aCharTakesALongWriterByTransitivity() throws Throwable {
		MethodHandle write = offer().writesLong(v -> "long " + v).build().writer(char.class);

		assertEquals("long 65", (String) write.invokeExact('A'));
	}

	@Test
	void anIntDoesNotTakeAFloatWriter() {
		assertTrue(refusal(offer().writesFloat(Float::toString).build(), int.class).startsWith("No writer takes"));
	}

	@Test
	void aLongDoesNotTakeAFloatWriter() {
		assertTrue(refusal(offer().writesFloat(Float::toString).build(), long.class).startsWith("No writer takes"));
	}

	@Test
	void aLongDoesNotTakeADoubleWriter() {
		assertTrue(refusal(offer().writesDouble(Double::toString).build(), long.class).startsWith("No writer takes"));
	}

	@Test
	void aLongDoesNotNarrowToAnIntWriter() {
		assertTrue(refusal(offer().writesInt(Integer::toString).build(), long.class).startsWith("No writer takes"));
	}

	@Test
	void aShortDoesNotTakeACharWriter() {
		assertTrue(refusal(offer().writesChar(Character::toString).build(), short.class)
				.startsWith("No writer takes"));
	}

	@Test
	void anIntTakesAnIntegerWriterByBoxing() throws Throwable {
		MethodHandle write = offer().writes(Integer.class, v -> "Integer " + v).build().writer(int.class);

		assertEquals("Integer 42", (String) write.invokeExact(42));
	}

	@Test
	void anIntWidensThenBoxesToALongWriter() throws Throwable {
		MethodHandle write = offer().writes(Long.class, v -> "Long " + v).build().writer(int.class);

		assertEquals("Long 42", (String) write.invokeExact(42));
	}

	@Test
	void anIntBoxesThenWidensToANumberWriter() throws Throwable {
		MethodHandle write = offer().writes(Number.class, v -> v.getClass().getSimpleName() + " " + v).build()
				.writer(int.class);

		assertEquals("Integer 42", (String) write.invokeExact(42));
	}

	@Test
	void aReferenceTypeTakesItsSuperclassWriter() throws Throwable {
		MethodHandle write = offer().writes(Number.class, v -> "Number " + v).build().writer(BigInteger.class);

		assertEquals("Number 2", (String) write.invokeExact(BigInteger.TWO));
	}

	@Test
	void aReferenceTypeTakesAnObjectWriter() throws Throwable {
		MethodHandle write = offer().writes(Object.class, v -> "Object " + v).build().writer(BigInteger.class);

		assertEquals("Object 2", (String) write.invokeExact(BigInteger.TWO));
	}

	@Test
	void aReferenceTypeDoesNotNarrowToASubclassWriter() {
		assertTrue(refusal(offer().writes(BigInteger.class, BigInteger::toString).build(), Number.class)
				.startsWith("No writer takes"));
	}

	@Test
	void aBoxDoesNotUnboxToItsPrimitiveWriter() {
		assertTrue(refusal(offer().writesInt(Integer::toString).build(), Integer.class)
				.startsWith("No writer takes"));
	}

	@Test
	void theNearestOfAChainIsChosen() throws Throwable {
		MethodHandle write = offer()
				.writesShort(v -> "short " + v)
				.writesInt(v -> "int " + v)
				.writesLong(v -> "long " + v)
				.build()
				.writer(byte.class);

		assertEquals("short 7", (String) write.invokeExact((byte) 7));
	}

	@Test
	void anExactMatchIsChosenOverEveryWidening() throws Throwable {
		assertEquals("int 3", (String) ALL.writer(int.class).invokeExact(3));
	}

	@Test
	void incomparablePrimitiveCandidatesTie() {
		String message = refusal(offer().writesLong(Long::toString).writesDouble(Double::toString).build(),
				int.class);

		assertEquals("The writers of long, double tie for int: the format writes long, double", message);
	}

	@Test
	void aBoxAndAWiderPrimitiveCandidateTie() {
		String message = refusal(offer().writes(Integer.class, Object::toString).writesLong(Long::toString)
				.build(), int.class);

		assertEquals("The writers of java.lang.Integer, long tie for int: the format writes java.lang.Integer, long",
				message);
	}

	@Test
	void noCandidateIsRefusedNamingTheTypeAndTheOffer() {
		String message = refusal(offer().writesInt(Integer::toString).writesFloat(Float::toString).build(),
				long.class);

		assertEquals("No writer takes long: the format writes int, float", message);
	}

	@Test
	void anEmptyOfferRefusesEveryType() {
		assertEquals("No writer takes int: the format writes nothing", refusal(offer().build(), int.class));
	}

	@Test
	void theHandleTypeIsExactlyTypeToSource() throws ScalarBindException {
		ScalarOffer<String> offer = offer().writesLong(Long::toString).writes(Number.class, Object::toString)
				.build();

		assertEquals(MethodType.methodType(String.class, long.class), offer.writer(long.class).type());
		assertEquals(MethodType.methodType(String.class, byte.class), offer.writer(byte.class).type());
		assertEquals(MethodType.methodType(String.class, Integer.class), offer.writer(Integer.class).type());
		assertEquals(MethodType.methodType(String.class, BigInteger.class), offer.writer(BigInteger.class).type());
	}

	@Test
	void theReaderSideIsNotConsulted() {
		ScalarOffer<String> offer = offer().readsInt(Integer::parseInt).build();

		assertTrue(refusal(offer, int.class).startsWith("No writer takes int"));
	}
}
