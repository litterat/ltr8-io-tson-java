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
import io.ltr8.bind.DataClassTuple;
import io.ltr8.bind.analysis.CodeAnalysisException;
import io.ltr8.bind.annotation.Profile;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Transparent;
import io.ltr8.bind.annotation.Tuple;
import io.ltr8.bind.bridge.ToData;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A Java record's canonical constructor binds at its declared access through the lookup of the record's module, as
 * the record itself does: the language makes it at least as accessible as the record. A private record's stays out.
 */
class CanonicalConstructorAccessTest {

	record Implicit(String name, int count) {
	}

	record Explicit(String name) {

		Explicit {
		}
	}

	protected record Protected(String name) {

		protected Protected {
		}
	}

	private record Hidden(String name) {
	}

	/** As {@link PublicSecond}, not public. */
	record Second(String a, String b) {

		public Second(String a) {
			this(a, "");
		}
	}

	public record PublicSecond(String a, String b) {

		public PublicSecond(String a) {
			this(a, "");
		}
	}

	/** As {@link PublicProfiled}, not public. */
	record Profiled(String a, String b) {

		@Profile(value = "v2", fields = { "a" })
		public Profiled(String a) {
			this(a, "");
		}
	}

	public record PublicProfiled(String a, String b) {

		@Profile(value = "v2", fields = { "a" })
		public PublicProfiled(String a) {
			this(a, "");
		}
	}

	record Designated(String a, String b) {

		@Record
		Designated {
		}

		public Designated(String a) {
			this(a, "");
		}
	}

	record Empty() {
	}

	@Tuple
	record Point(int x, int y) {
	}

	@Transparent
	record Label(String text) {
	}

	record Wrapped(Implicit implicit) implements ToData<Implicit> {

		@Override
		public Implicit toData() {
			return implicit;
		}
	}

	private static final String TO_BIND = "; to bind it, pass DataBindContext.Builder.lookup(Lookup) "
			+ "MethodHandles.lookup() called in the unnamed module of class loader 'app'";

	private static final String NOT_ACCESSIBLE = " is bound through a member that is not accessible: ";

	private final DataBindContext held = DataBindContext.builder().lookup(MethodHandles.lookup()).build();

	@Test
	void aRecordThatIsNotPublicIsBuiltThroughItsImplicitCanonicalConstructor() throws Throwable {
		DataClassRecord record = assertInstanceOf(DataClassRecord.class, held.getDescriptor(Implicit.class));

		Object built = record.constructor().invoke(new Object[] { "pen", 3 });

		assertEquals(new Implicit("pen", 3), built);
		assertEquals(List.of("pen", 3), values(record, built));
	}

	@Test
	void anExplicitCanonicalConstructorBindsAtTheAccessItDeclares() throws Throwable {
		assertAll(
				() -> assertEquals(new Explicit("pen"), construct(Explicit.class, "pen")),
				() -> assertEquals(new Protected("pen"), construct(Protected.class, "pen")));
	}

	@Test
	void aRecordThatIsNotPublicIsRefusedWithoutALookupNamingTheFix() {
		String implicit = Implicit.class.getName();
		assertEquals(implicit + NOT_ACCESSIBLE + "method " + implicit + ".name, through no class the public lookup "
				+ "can access" + TO_BIND, unheld(Implicit.class).getMessage());
	}

	/** Its class is public to the JVM, so the public lookup reaches its accessors and refuses the constructor alone. */
	@Test
	void aProtectedCanonicalConstructorIsRefusedWithoutALookupNamingTheFix() {
		String type = Protected.class.getName();
		CodeAnalysisException refused = unheld(Protected.class);

		assertEquals(type + NOT_ACCESSIBLE + "constructor " + type + "(java.lang.String), which is not public, so the "
				+ "public lookup cannot access it" + TO_BIND, refused.getMessage());
		assertInstanceOf(IllegalAccessException.class, refused.getCause());
	}

	@Test
	void aPrivateRecordIsRefusedThroughALookupNamingTheFix() {
		String hidden = Hidden.class.getName();
		CodeAnalysisException refused = assertThrows(CodeAnalysisException.class, () -> held.getDescriptor(Hidden.class));

		assertEquals(hidden + NOT_ACCESSIBLE + "constructor " + hidden + "(java.lang.String), the canonical "
				+ "constructor of a private record; to bind it, make the record at least package-private",
				refused.getMessage());
	}

	@Test
	void aRecordThatIsNotPublicSelectsItsConstructorAsAPublicRecordDoes() throws Throwable {
		assertAll(
				() -> assertEquals(List.of("a", "b"), names(held, Second.class)),
				() -> assertEquals(names(held, PublicSecond.class), names(held, Second.class)),
				() -> assertEquals(new Second("x", "y"), construct(Second.class, "x", "y")));
	}

	@Test
	void aRecordThatIsNotPublicSelectsByProfileAsAPublicRecordDoes() throws Throwable {
		DataBindContext v2 = DataBindContext.builder().lookup(MethodHandles.lookup()).profile("v2").build();
		DataBindContext v9 = DataBindContext.builder().lookup(MethodHandles.lookup()).profile("v9").build();

		assertAll(
				() -> assertEquals(List.of("a"), names(v2, Profiled.class)),
				() -> assertEquals(List.of("a", "b"), names(v9, Profiled.class)),
				() -> assertEquals(List.of("a", "b"), names(held, Profiled.class)),
				() -> assertEquals(names(v2, PublicProfiled.class), names(v2, Profiled.class)),
				() -> assertEquals(names(v9, PublicProfiled.class), names(v9, Profiled.class)),
				() -> assertEquals(names(held, PublicProfiled.class), names(held, Profiled.class)));
	}

	@Test
	void aCanonicalConstructorThatIsNotPublicMayBeDesignated() throws Throwable {
		assertEquals(List.of("a", "b"), names(held, Designated.class));
		assertEquals(new Designated("x", "y"), construct(Designated.class, "x", "y"));
	}

	@Test
	void aRecordOfNoComponentsThatIsNotPublicIsCreatedThroughItsCanonicalConstructor() throws Throwable {
		DataClassRecord record = assertInstanceOf(DataClassRecord.class, held.getDescriptor(Empty.class));

		assertEquals(new Empty(), record.creator().invoke());
	}

	@Test
	void aTupleThatIsNotPublicIsBuiltThroughItsCanonicalConstructor() throws Throwable {
		DataClassTuple tuple = assertInstanceOf(DataClassTuple.class, held.getDescriptor(Point.class));

		assertEquals(new Point(1, 2), tuple.constructor().invoke(new Object[] { 1, 2 }));
	}

	@Test
	void aTransparentRecordThatIsNotPublicIsBuiltThroughItsCanonicalConstructor() throws DataBindException {
		assertEquals(new Label("pen"), held.getDescriptor(Label.class).bridge().orElseThrow().toObject("pen"));
	}

	@Test
	void aBridgedRecordThatIsNotPublicIsBuiltThroughItsCanonicalConstructor() throws DataBindException {
		DataClassRecord wrapped = assertInstanceOf(DataClassRecord.class, held.getDescriptor(Wrapped.class));

		assertEquals(new Wrapped(new Implicit("pen", 3)),
				wrapped.bridge().orElseThrow().toObject(new Implicit("pen", 3)));
	}

	private CodeAnalysisException unheld(Class<?> type) {
		return assertThrows(CodeAnalysisException.class, () -> DataBindContext.builder().build().getDescriptor(type));
	}

	private Object construct(Class<?> type, Object... values) throws Throwable {
		return ((DataClassRecord) held.getDescriptor(type)).constructor().invoke(values);
	}

	private static List<String> names(DataBindContext context, Class<?> type) throws DataBindException {
		return Arrays.stream(((DataClassRecord) context.getDescriptor(type)).fields()).map(DataClassField::name)
				.toList();
	}

	private static List<Object> values(DataClassRecord record, Object value) throws Throwable {
		DataClassField[] fields = record.fields();
		Object[] values = new Object[fields.length];
		for (int at = 0; at < fields.length; at++) {
			values[at] = fields[at].accessor().invoke(value);
		}
		return Arrays.asList(values);
	}
}
