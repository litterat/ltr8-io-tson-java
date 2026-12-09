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

import io.ltr8.bind.DataCalls;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.UndeclaredThrowableException;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DataCallsTest {

	@Test
	void anUncheckedExceptionIsReturnedAsItself() {
		IllegalStateException thrown = new IllegalStateException("unchecked");

		assertSame(thrown, DataCalls.unchecked(thrown));
	}

	@Test
	void aCheckedExceptionIsReturnedAsTheCauseOfAnUndeclaredThrowableException() {
		IOException thrown = new IOException("checked");

		assertSame(thrown, assertInstanceOf(UndeclaredThrowableException.class, DataCalls.unchecked(thrown)).getCause());
	}

	@Test
	void anErrorIsThrownAsItselfAndNeverReturned() {
		StackOverflowError thrown = new StackOverflowError("error");

		assertSame(thrown, assertThrows(StackOverflowError.class, () -> DataCalls.unchecked(thrown)));
	}
}
