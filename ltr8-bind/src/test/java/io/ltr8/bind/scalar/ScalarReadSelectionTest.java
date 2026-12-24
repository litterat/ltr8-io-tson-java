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

class ScalarReadSelectionTest {

	/** Every kind offered, each answering a value of its own, so a widened pick would show in the value. */
	private static final ScalarOffer<String> ALL = ScalarOffer.builder(String.class)
			.readsBoolean(s -> true)
			.readsByte(s -> (byte) 1)
			.readsChar(s -> 'c')
			.readsShort(s -> (short) 2)
			.readsInt(s -> 3)
			.readsLong(s -> 4L)
			.readsFloat(s -> 5f)
			.readsDouble(s -> 6d)
			.reads(BigInteger.class, s -> BigInteger.TEN)
			.build();

	private static ScalarOffer.Builder<String> offer() {
		return ScalarOffer.builder(String.class);
	}

	private static String refusal(ScalarOffer<String> offer, Class<?> target) {
		return assertThrows(ScalarBindException.class, () -> offer.reader(target)).getMessage();
	}

	@Test
	void aBooleanTargetBindsTheBooleanReader() throws Throwable {
		assertEquals(true, (boolean) ALL.reader(boolean.class).invokeExact("x"));
	}

	@Test
	void aByteTargetBindsTheByteReader() throws Throwable {
		assertEquals(1, (byte) ALL.reader(byte.class).invokeExact("x"));
	}

	@Test
	void aCharTargetBindsTheCharReader() throws Throwable {
		assertEquals('c', (char) ALL.reader(char.class).invokeExact("x"));
	}

	@Test
	void aShortTargetBindsTheShortReader() throws Throwable {
		assertEquals(2, (short) ALL.reader(short.class).invokeExact("x"));
	}

	@Test
	void anIntTargetBindsTheIntReader() throws Throwable {
		assertEquals(3, (int) ALL.reader(int.class).invokeExact("x"));
	}

	@Test
	void aLongTargetBindsTheLongReader() throws Throwable {
		assertEquals(4L, (long) ALL.reader(long.class).invokeExact("x"));
	}

	@Test
	void aFloatTargetBindsTheFloatReader() throws Throwable {
		assertEquals(5f, (float) ALL.reader(float.class).invokeExact("x"));
	}

	@Test
	void aDoubleTargetBindsTheDoubleReader() throws Throwable {
		assertEquals(6d, (double) ALL.reader(double.class).invokeExact("x"));
	}

	@Test
	void aReferenceTargetBindsItsOwnReader() throws Throwable {
		assertEquals(BigInteger.TEN, (BigInteger) ALL.reader(BigInteger.class).invokeExact("x"));
	}

	@Test
	void aByteReaderReachesShort() throws Throwable {
		MethodHandle read = offer().readsByte(Byte::parseByte).build().reader(short.class);

		assertEquals(7, (short) read.invokeExact("7"));
	}

	@Test
	void aShortReaderReachesInt() throws Throwable {
		MethodHandle read = offer().readsShort(Short::parseShort).build().reader(int.class);

		assertEquals(300, (int) read.invokeExact("300"));
	}

	@Test
	void aCharReaderReachesInt() throws Throwable {
		MethodHandle read = offer().readsChar(s -> s.charAt(0)).build().reader(int.class);

		assertEquals(65, (int) read.invokeExact("A"));
	}

	@Test
	void anIntReaderReachesLong() throws Throwable {
		MethodHandle read = offer().readsInt(Integer::parseInt).build().reader(long.class);

		assertEquals(100_000L, (long) read.invokeExact("100000"));
	}

	@Test
	void anIntReaderReachesDouble() throws Throwable {
		MethodHandle read = offer().readsInt(Integer::parseInt).build().reader(double.class);

		assertEquals(16_777_217d, (double) read.invokeExact("16777217"));
	}

	@Test
	void aFloatReaderReachesDouble() throws Throwable {
		MethodHandle read = offer().readsFloat(Float::parseFloat).build().reader(double.class);

		assertEquals(0.5d, (double) read.invokeExact("0.5"));
	}

	@Test
	void aByteReaderReachesDoubleByTransitivity() throws Throwable {
		MethodHandle read = offer().readsByte(Byte::parseByte).build().reader(double.class);

		assertEquals(-3d, (double) read.invokeExact("-3"));
	}

	@Test
	void aCharReaderReachesLongByTransitivity() throws Throwable {
		MethodHandle read = offer().readsChar(s -> s.charAt(0)).build().reader(long.class);

		assertEquals(65L, (long) read.invokeExact("A"));
	}

	@Test
	void anIntReaderDoesNotReachFloat() {
		assertTrue(refusal(offer().readsInt(Integer::parseInt).build(), float.class).startsWith("No reader reaches"));
	}

	@Test
	void aLongReaderDoesNotReachFloat() {
		assertTrue(refusal(offer().readsLong(Long::parseLong).build(), float.class).startsWith("No reader reaches"));
	}

	@Test
	void aLongReaderDoesNotReachDouble() {
		assertTrue(refusal(offer().readsLong(Long::parseLong).build(), double.class).startsWith("No reader reaches"));
	}

	@Test
	void aLongReaderDoesNotNarrowToInt() {
		assertTrue(refusal(offer().readsLong(Long::parseLong).build(), int.class).startsWith("No reader reaches"));
	}

	@Test
	void aShortReaderDoesNotReachChar() {
		assertTrue(refusal(offer().readsShort(Short::parseShort).build(), char.class).startsWith("No reader reaches"));
	}

	@Test
	void aBooleanReaderReachesNoNumericType() {
		assertTrue(refusal(offer().readsBoolean(Boolean::parseBoolean).build(), int.class)
				.startsWith("No reader reaches"));
	}

	@Test
	void anIntReaderBoxesToInteger() throws Throwable {
		MethodHandle read = offer().readsInt(Integer::parseInt).build().reader(Integer.class);

		assertEquals(Integer.valueOf(42), (Integer) read.invokeExact("42"));
	}

	@Test
	void anIntReaderWidensThenBoxesToLong() throws Throwable {
		MethodHandle read = offer().readsInt(Integer::parseInt).build().reader(Long.class);

		assertEquals(Long.valueOf(42), (Long) read.invokeExact("42"));
	}

	@Test
	void aCharReaderReachesNumberThroughInt() throws Throwable {
		MethodHandle read = offer().readsChar(s -> s.charAt(0)).build().reader(Number.class);

		assertEquals(Integer.valueOf(65), (Number) read.invokeExact("A"));
	}

	@Test
	void anIntReaderBoxesThenWidensToNumber() throws Throwable {
		MethodHandle read = offer().readsInt(Integer::parseInt).build().reader(Number.class);

		assertEquals(Integer.valueOf(42), (Number) read.invokeExact("42"));
	}

	@Test
	void aReferenceReaderReachesItsSuperclass() throws Throwable {
		MethodHandle read = offer().reads(BigInteger.class, BigInteger::new).build().reader(Number.class);

		assertEquals(BigInteger.TWO, (Number) read.invokeExact("2"));
	}

	@Test
	void aReferenceReaderReachesItsInterface() throws Throwable {
		MethodHandle read = offer().reads(BigInteger.class, BigInteger::new).build().reader(Comparable.class);

		assertEquals(BigInteger.TWO, (Comparable<?>) read.invokeExact("2"));
	}

	@Test
	void aReferenceReaderDoesNotNarrowToASubclass() {
		assertTrue(refusal(offer().reads(Number.class, BigInteger::new).build(), BigInteger.class)
				.startsWith("No reader reaches"));
	}

	@Test
	void aBoxReaderDoesNotUnboxToItsPrimitive() {
		assertTrue(refusal(offer().reads(Integer.class, Integer::valueOf).build(), int.class)
				.startsWith("No reader reaches"));
	}

	@Test
	void theNearestOfAChainIsChosen() throws Throwable {
		MethodHandle read = offer()
				.readsByte(Byte::parseByte)
				.readsShort(Short::parseShort)
				.readsInt(Integer::parseInt)
				.build()
				.reader(long.class);

		assertEquals(100_000L, (long) read.invokeExact("100000"));
	}

	@Test
	void theNearestOfAChainIsChosenAcrossBoxing() throws Throwable {
		MethodHandle read = offer().readsInt(Integer::parseInt).readsLong(Long::parseLong).build().reader(Object.class);

		assertEquals(Long.valueOf(42), (Object) read.invokeExact("42"));
	}

	@Test
	void anExactMatchIsChosenOverEveryWidening() throws Throwable {
		assertEquals(4L, (long) ALL.reader(long.class).invokeExact("x"));
	}

	@Test
	void incomparablePrimitiveCandidatesTie() {
		String message = refusal(offer().readsInt(Integer::parseInt).readsFloat(Float::parseFloat).build(),
				double.class);

		assertEquals("The readers of int, float tie for double: the format reads int, float", message);
	}

	@Test
	void aBoxedPrimitiveAndAReferenceCandidateTie() {
		String message = refusal(offer().readsInt(Integer::parseInt).reads(BigInteger.class, BigInteger::new)
				.build(), Object.class);

		assertEquals("The readers of int, java.math.BigInteger tie for java.lang.Object: the format reads int, "
				+ "java.math.BigInteger", message);
	}

	@Test
	void theNearestOfEachChainCanTie() {
		String message = refusal(offer().readsInt(Integer::parseInt).readsLong(Long::parseLong)
				.reads(BigInteger.class, BigInteger::new).build(), Number.class);

		assertEquals("The readers of long, java.math.BigInteger tie for java.lang.Number: the format reads int, "
				+ "long, java.math.BigInteger", message);
	}

	@Test
	void noCandidateIsRefusedNamingTheTargetAndTheOffer() {
		String message = refusal(offer().readsLong(Long::parseLong).readsDouble(Double::parseDouble).build(),
				int.class);

		assertEquals("No reader reaches int: the format reads long, double", message);
	}

	@Test
	void anEmptyOfferRefusesEveryTarget() {
		assertEquals("No reader reaches int: the format reads nothing", refusal(offer().build(), int.class));
	}

	@Test
	void theHandleTypeIsExactlySourceToTarget() throws ScalarBindException {
		ScalarOffer<String> offer = offer().readsByte(Byte::parseByte).reads(BigInteger.class, BigInteger::new)
				.build();

		assertEquals(MethodType.methodType(byte.class, String.class), offer.reader(byte.class).type());
		assertEquals(MethodType.methodType(long.class, String.class), offer.reader(long.class).type());
		assertEquals(MethodType.methodType(Long.class, String.class), offer.reader(Long.class).type());
		assertEquals(MethodType.methodType(BigInteger.class, String.class), offer.reader(BigInteger.class).type());
	}

	@Test
	void theWriterSideIsNotConsulted() {
		ScalarOffer<String> offer = offer().writesInt(Integer::toString).build();

		assertTrue(refusal(offer, int.class).startsWith("No reader reaches int"));
	}
}
