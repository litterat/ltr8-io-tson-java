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
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.annotation.Record;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@code get(Object)}, {@code isPresent(Object)} and {@code set(Object, Object)} call the field's handles, and
 * whatever a handle throws arrives as the cause of a {@link RuntimeException}.
 */
class DataClassFieldConveniencesTest {

	static final IllegalStateException FAILED = new IllegalStateException("member failed");

	public record ThrowingAccessor(String value) {

		@Override
		public String value() {
			throw FAILED;
		}
	}

	@Record
	public static class ThrowingSetter {

		private String value;

		public String getValue() {
			return value;
		}

		public void setValue(String value) {
			throw FAILED;
		}
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void whatAnAccessorThrowsIsTheCauseOfGetsRefusal() throws DataBindException {
		DataClassField field = field(ThrowingAccessor.class);

		assertSame(FAILED, assertThrows(RuntimeException.class, () -> field.get(new ThrowingAccessor("v"))).getCause());
	}

	@Test
	void whatAnAccessorThrowsIsTheCauseOfIsPresentsRefusal() throws DataBindException {
		DataClassField field = field(ThrowingAccessor.class);

		assertSame(FAILED,
				assertThrows(RuntimeException.class, () -> field.isPresent(new ThrowingAccessor("v"))).getCause());
	}

	@Test
	void whatASetterThrowsIsTheCauseOfSetsRefusal() throws DataBindException {
		DataClassField field = field(ThrowingSetter.class);

		assertSame(FAILED,
				assertThrows(RuntimeException.class, () -> field.set(new ThrowingSetter(), "v")).getCause());
	}

	private DataClassField field(Class<?> type) throws DataBindException {
		return ((DataClassRecord) context.getDescriptor(type)).fields()[0];
	}
}
