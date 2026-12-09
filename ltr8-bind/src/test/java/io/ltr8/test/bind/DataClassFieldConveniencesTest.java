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
import io.ltr8.test.data.Protocols;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.UndeclaredThrowableException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@code get(Object)}, {@code isPresent(Object)} and {@code set(Object, Object)} call the field's handles: an
 * unchecked throwable a member throws passes through as itself, and a checked one arrives as the cause of an
 * {@link UndeclaredThrowableException}.
 */
class DataClassFieldConveniencesTest {

	static final IllegalStateException FAILED = new IllegalStateException("member failed");
	static final IOException CHECKED = new IOException("member failed, checked");

	public record ThrowingAccessor(String value) {

		@Override
		public String value() {
			throw value.equals("checked") ? Protocols.<RuntimeException>sneaky(CHECKED) : FAILED;
		}
	}

	@Record
	public static class ThrowingSetter {

		private String value;

		public String getValue() {
			return value;
		}

		public void setValue(String value) {
			throw value.equals("checked") ? Protocols.<RuntimeException>sneaky(CHECKED) : FAILED;
		}
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void anUncheckedExceptionFromAnAccessorPassesThroughGetAsItself() throws DataBindException {
		DataClassField field = field(ThrowingAccessor.class);

		assertSame(FAILED, assertThrows(IllegalStateException.class, () -> field.get(new ThrowingAccessor("v"))));
	}

	@Test
	void anUncheckedExceptionFromAnAccessorPassesThroughIsPresentAsItself() throws DataBindException {
		DataClassField field = field(ThrowingAccessor.class);

		assertSame(FAILED,
				assertThrows(IllegalStateException.class, () -> field.isPresent(new ThrowingAccessor("v"))));
	}

	@Test
	void anUncheckedExceptionFromASetterPassesThroughSetAsItself() throws DataBindException {
		DataClassField field = field(ThrowingSetter.class);

		assertSame(FAILED, assertThrows(IllegalStateException.class, () -> field.set(new ThrowingSetter(), "v")));
	}

	@Test
	void aCheckedExceptionFromAnAccessorArrivesAsTheCauseOfAnUndeclaredThrowableException()
			throws DataBindException {
		DataClassField field = field(ThrowingAccessor.class);

		assertSame(CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> field.get(new ThrowingAccessor("checked"))).getCause());
		assertSame(CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> field.isPresent(new ThrowingAccessor("checked"))).getCause());
	}

	@Test
	void aCheckedExceptionFromASetterArrivesAsTheCauseOfAnUndeclaredThrowableException() throws DataBindException {
		DataClassField field = field(ThrowingSetter.class);

		assertSame(CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> field.set(new ThrowingSetter(), "checked")).getCause());
	}

	@Test
	void anArgumentOfTheWrongClassIsAClassCastException() throws DataBindException {
		DataClassField accessor = field(ThrowingAccessor.class);
		DataClassField setter = field(ThrowingSetter.class);

		assertThrows(ClassCastException.class, () -> accessor.get("not a record"));
		assertThrows(ClassCastException.class, () -> accessor.isPresent("not a record"));
		assertThrows(ClassCastException.class, () -> setter.set("not a record", "v"));
		assertThrows(ClassCastException.class, () -> setter.set(new ThrowingSetter(), 1));
	}

	@Test
	void settingAFieldWithNoSetterIsRefusedNamingTheField() throws DataBindException {
		DataClassField field = field(ThrowingAccessor.class);

		assertEquals("field 'value' has no setter", assertThrows(IllegalStateException.class,
				() -> field.set(new ThrowingAccessor("v"), "w")).getMessage());
	}

	private DataClassField field(Class<?> type) throws DataBindException {
		return ((DataClassRecord) context.getDescriptor(type)).fields()[0];
	}
}
