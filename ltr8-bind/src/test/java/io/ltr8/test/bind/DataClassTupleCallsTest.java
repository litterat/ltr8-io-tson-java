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
import io.ltr8.bind.DataClassElement;
import io.ltr8.bind.DataClassTuple;
import io.ltr8.bind.annotation.Tuple;
import io.ltr8.test.data.ThrowingHosts;
import io.ltr8.test.data.ThrowingHosts.Tup;
import org.junit.jupiter.api.Test;

import java.lang.reflect.UndeclaredThrowableException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A tuple's and its elements' plain methods return what the handles beside them return, under the one rule for a
 * throwable: unchecked as itself, checked in an {@link UndeclaredThrowableException}, and a {@link ClassCastException}
 * for an argument of the wrong class.
 */
class DataClassTupleCallsTest {

	@Tuple
	public record Pair(int left, String right) {
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void constructReturnsWhatTheConstructorHandleReturns() throws Throwable {
		DataClassTuple pair = tuple(Pair.class);
		Object[] values = { 100_000, "r" };

		assertEquals(pair.constructor().invoke(values), pair.construct(values));
		assertEquals(new Pair(100_000, "r"), pair.construct(values));
	}

	@Test
	void anElementsGetReturnsWhatItsAccessorReturns() throws Throwable {
		DataClassTuple pair = tuple(Pair.class);
		Pair value = new Pair(100_000, "r");

		for (DataClassElement element : pair.elements()) {
			assertEquals(element.accessor().invoke(value), element.get(value));
		}
		assertEquals(100_000, pair.elements()[0].get(value));
		assertEquals("r", pair.elements()[1].get(value));
	}

	@Test
	void constructRefusesValuesOfAnotherLength() throws DataBindException {
		DataClassTuple pair = tuple(Pair.class);

		assertThrows(IllegalArgumentException.class, () -> pair.construct(new Object[] { 1 }));
	}

	@Test
	void anUncheckedExceptionFromTheClassPassesThroughAsItself() throws DataBindException {
		DataClassTuple tup = tuple(Tup.class);

		assertSame(ThrowingHosts.UNCHECKED,
				assertThrows(IllegalStateException.class, () -> tup.construct(new Object[] { "unchecked" })));
		assertSame(ThrowingHosts.UNCHECKED,
				assertThrows(IllegalStateException.class, () -> tup.elements()[0].get(new Tup("read-unchecked"))));
	}

	@Test
	void aCheckedExceptionFromTheClassArrivesAsTheCauseOfAnUndeclaredThrowableException()
			throws DataBindException {
		DataClassTuple tup = tuple(Tup.class);

		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> tup.construct(new Object[] { "checked" })).getCause());
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> tup.elements()[0].get(new Tup("read-checked"))).getCause());
	}

	@Test
	void anArgumentOfTheWrongClassIsAClassCastException() throws DataBindException {
		DataClassTuple pair = tuple(Pair.class);

		assertThrows(ClassCastException.class, () -> pair.construct(new Object[] { "1", "r" }));
		assertThrows(ClassCastException.class, () -> pair.elements()[1].get("not a pair"));
	}

	private DataClassTuple tuple(Class<?> type) throws DataBindException {
		return (DataClassTuple) context.getDescriptor(type);
	}
}
