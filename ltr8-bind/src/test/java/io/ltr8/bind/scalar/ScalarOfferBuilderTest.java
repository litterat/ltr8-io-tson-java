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

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScalarOfferBuilderTest {

	private static ScalarOffer.Builder<String> offer() {
		return ScalarOffer.builder(String.class);
	}

	@Test
	void aSecondPrimitiveReaderOfOneTypeIsRefused() {
		ScalarOffer.Builder<String> builder = offer().readsInt(Integer::parseInt);

		IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
				() -> builder.readsInt(s -> 0));

		assertEquals("int already has a reader", refused.getMessage());
	}

	@Test
	void aSecondReferenceReaderOfOneTypeIsRefused() {
		ScalarOffer.Builder<String> builder = offer().reads(BigInteger.class, BigInteger::new);

		IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
				() -> builder.reads(BigInteger.class, s -> BigInteger.ZERO));

		assertEquals("java.math.BigInteger already has a reader", refused.getMessage());
	}

	@Test
	void aSecondWriterOfOneTypeIsRefused() {
		ScalarOffer.Builder<String> builder = offer().writesLong(Long::toString);

		IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
				() -> builder.writesLong(v -> ""));

		assertEquals("long already has a writer", refused.getMessage());
	}

	@Test
	void aReaderAndAWriterOfOneTypeAreBothOffered() throws Throwable {
		ScalarOffer<String> offer = offer().readsInt(Integer::parseInt).writesInt(Integer::toString).build();

		assertEquals("12", (String) offer.writer(int.class).invokeExact((int) offer.reader(int.class).invokeExact("12")));
	}

	@Test
	void aPrimitiveTypeIsNotOfferedAsAReferenceReader() {
		assertThrows(IllegalArgumentException.class, () -> offer().reads(int.class, Integer::parseInt));
	}

	@Test
	void aPrimitiveTypeIsNotOfferedAsAReferenceWriter() {
		assertThrows(IllegalArgumentException.class, () -> offer().writes(int.class, Object::toString));
	}

	@Test
	void aPrimitiveSourceIsRefused() {
		assertThrows(IllegalArgumentException.class, () -> ScalarOffer.builder(int.class));
	}

	@Test
	void aBuiltOfferIsUnchangedByItsBuilder() {
		ScalarOffer.Builder<String> builder = offer();
		ScalarOffer<String> offer = builder.build();

		builder.readsInt(Integer::parseInt);

		assertThrows(ScalarBindException.class, () -> offer.reader(int.class));
	}
}
