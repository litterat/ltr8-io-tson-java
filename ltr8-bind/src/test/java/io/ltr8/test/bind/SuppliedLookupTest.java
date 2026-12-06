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
import io.ltr8.bind.analysis.CodeAnalysisException;
import io.ltr8.bind.annotation.Atom;
import io.ltr8.bind.annotation.Record;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A class the public lookup cannot reach, bound through a lookup given to the context. On the class path every class
 * of the application class loader is of one unnamed module, so this class's own lookup serves them all; a named
 * module's is {@link SuppliedLookupNamedModuleTest}'s.
 */
class SuppliedLookupTest {

	record Shelved(String name, int count, List<String> tags) {

		public Shelved {
		}
	}

	/** Its way in is a constructor the lookup could reach, and not public. */
	static final class Tag {

		private final String text;

		@Atom
		Tag(String text) {
			this.text = text;
		}

		@Atom
		public String text() {
			return text;
		}
	}

	/** Its edge back to itself is resolved after the analysis that met it has returned. */
	record Linked(String name, Linked next) {

		public Linked {
		}
	}

	public record Listed(String name, int count) {
	}

	@Record
	static final class Bin {

		private String label;

		public Bin() {
		}

		public String getLabel() {
			return label;
		}

		public void setLabel(String label) {
			this.label = label;
		}
	}

	private static final String UNNAMED = "the unnamed module of class loader 'app'";

	private static final String TO_BIND = "; to bind it, pass DataBindContext.Builder.lookup(Lookup) "
			+ "MethodHandles.lookup() called in " + UNNAMED;

	@Test
	void aRecordThatIsNotPublicIsBoundThroughTheLookupOfItsModule() throws Throwable {
		DataBindContext context = DataBindContext.builder().lookup(MethodHandles.lookup()).build();

		DataClassRecord record = assertInstanceOf(DataClassRecord.class, context.getDescriptor(Shelved.class));
		Object shelved = record.constructor().invoke(new Object[] { "pen", 3, List.of("blue") });

		assertEquals(new Shelved("pen", 3, List.of("blue")), shelved);
		assertEquals(List.of("pen", 3, List.of("blue")), values(record, shelved));
	}

	@Test
	void aTypeThatReachesItselfIsBoundThroughTheLookupOfItsModule() throws Throwable {
		DataBindContext context = DataBindContext.builder().lookup(MethodHandles.lookup()).build();

		DataClassRecord record = assertInstanceOf(DataClassRecord.class, context.getDescriptor(Linked.class));
		DataClassRecord next = assertInstanceOf(DataClassRecord.class, record.fields()[1].dataClass());
		Object tail = next.constructor().invoke(new Object[] { "tail", null });

		assertEquals(new Linked("head", new Linked("tail", null)),
				record.constructor().invoke(new Object[] { "head", tail }));
	}

	@Test
	void aClassOfGettersAndSettersThatIsNotPublicIsBoundThroughTheLookupOfItsModule() throws Throwable {
		DataBindContext context = DataBindContext.builder().lookup(MethodHandles.lookup()).build();

		DataClassRecord record = assertInstanceOf(DataClassRecord.class, context.getDescriptor(Bin.class));
		Bin bin = (Bin) record.creator().invoke();
		record.fields()[0].setter().orElseThrow().invoke(bin, "spare");

		assertEquals("spare", bin.getLabel());
		assertEquals(List.of("spare"), values(record, bin));
	}

	@Test
	void aRecordThatIsNotPublicIsRefusedWithoutALookupNamingTheClassTheMemberAndTheFix() {
		DataBindContext context = DataBindContext.builder().build();

		CodeAnalysisException refused = assertThrows(CodeAnalysisException.class,
				() -> context.getDescriptor(Shelved.class));

		String shelved = Shelved.class.getName();
		assertEquals(shelved + " is bound through a member that is not accessible: method " + shelved
				+ ".name, through no class the public lookup can access" + TO_BIND, refused.getMessage());
		assertInstanceOf(IllegalAccessException.class, refused.getCause());
	}

	@Test
	void aLookupReachesTheClassAndNoMemberThatIsNotPublic() {
		DataBindContext context = DataBindContext.builder().lookup(MethodHandles.lookup()).build();

		CodeAnalysisException refused = assertThrows(CodeAnalysisException.class, () -> context.getDescriptor(Tag.class));

		String tag = Tag.class.getName();
		assertEquals(tag + " is bound through a member that is not accessible: constructor " + tag
				+ "(java.lang.String), which is not public", refused.getMessage());
	}

	@Test
	void aContextGivenNoLookupDescribesAPublicRecordAsOneGivenALookupDoes() throws Throwable {
		DataClassRecord without = (DataClassRecord) DataBindContext.builder().build().getDescriptor(Listed.class);
		DataClassRecord with = (DataClassRecord) DataBindContext.builder().lookup(MethodHandles.lookup()).build()
				.getDescriptor(Listed.class);

		Object listed = without.constructor().invoke(new Object[] { "pen", 3 });
		assertEquals(new Listed("pen", 3), listed);
		assertEquals(new Listed("pen", 3), with.constructor().invoke(new Object[] { "pen", 3 }));
		assertEquals(values(without, listed), values(with, listed));
		assertEquals(Arrays.stream(without.fields()).map(DataClassField::name).toList(),
				Arrays.stream(with.fields()).map(DataClassField::name).toList());
	}

	@Test
	void aContextBuiltFromAnotherKeepsItsLookup() throws Throwable {
		DataBindContext context = DataBindContext.builder().lookup(MethodHandles.lookup()).build().toBuilder().build();

		DataClassRecord record = (DataClassRecord) context.getDescriptor(Shelved.class);

		assertEquals(new Shelved("pen", 3, List.of()), record.constructor().invoke(new Object[] { "pen", 3, List.of() }));
	}

	@Test
	void aSecondLookupInOneModuleIsRefusedNamingBoth() {
		DataBindContext.Builder builder = DataBindContext.builder().lookup(MethodHandles.lookup());

		IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
				() -> builder.lookup(Elsewhere.lookup()));

		assertEquals("the lookups on " + SuppliedLookupTest.class.getName() + " and " + Elsewhere.class.getName()
				+ " are both made in " + UNNAMED + ": DataBindContext.Builder.lookup(Lookup) takes one lookup in a "
				+ "module, which reaches every class of it, so pass one of them alone", refused.getMessage());
	}

	@Test
	void aLookupGivenAgainToAContextBuiltFromAnotherIsRefused() {
		DataBindContext.Builder builder = DataBindContext.builder().lookup(MethodHandles.lookup()).build().toBuilder();

		IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
				() -> builder.lookup(MethodHandles.lookup()));

		assertEquals("the lookups on " + SuppliedLookupTest.class.getName() + " and "
				+ SuppliedLookupTest.class.getName() + " are both made in " + UNNAMED + ": "
				+ "DataBindContext.Builder.lookup(Lookup) takes one lookup in a module, which reaches every class of "
				+ "it, so pass one of them alone", refused.getMessage());
	}

	@Test
	void thePublicLookupIsRefusedNamingWhatItLacks() {
		assertEquals("the public lookup lacks MODULE and PRIVATE access: " + FULL_PRIVILEGE,
				refusal(MethodHandles.publicLookup()));
	}

	@Test
	void aLookupWithoutPrivateAccessIsRefusedNamingWhatItLacks() {
		assertEquals("the lookup on " + SuppliedLookupTest.class.getName() + " lacks PRIVATE access: "
				+ FULL_PRIVILEGE, refusal(MethodHandles.lookup().dropLookupMode(Lookup.PRIVATE)));
	}

	@Test
	void aLookupWithoutModuleAccessIsRefusedNamingWhatItLacks() {
		assertEquals("the lookup on " + SuppliedLookupTest.class.getName() + " lacks MODULE and PRIVATE access: "
				+ FULL_PRIVILEGE, refusal(MethodHandles.lookup().dropLookupMode(Lookup.MODULE)));
	}

	@Test
	void aRefusedLookupLeavesTheBuilderAsItWas() throws DataBindException {
		DataBindContext.Builder builder = DataBindContext.builder();
		assertThrows(IllegalArgumentException.class, () -> builder.lookup(MethodHandles.publicLookup()));

		assertSame(builder, builder.lookup(MethodHandles.lookup()));
		assertInstanceOf(DataClassRecord.class, builder.build().getDescriptor(Shelved.class));
	}

	private static final String FULL_PRIVILEGE = "DataBindContext.Builder.lookup(Lookup) takes a lookup with full "
			+ "privilege access, MethodHandles.lookup() called in the module whose classes it binds";

	private static String refusal(Lookup lookup) {
		return assertThrows(IllegalArgumentException.class, () -> DataBindContext.builder().lookup(lookup))
				.getMessage();
	}

	private static List<Object> values(DataClassRecord record, Object value) throws Throwable {
		DataClassField[] fields = record.fields();
		Object[] values = new Object[fields.length];
		for (int at = 0; at < fields.length; at++) {
			values[at] = fields[at].accessor().invoke(value);
		}
		return Arrays.asList(values);
	}

	/** Another class of this one's module, so a lookup made in it is made in the same module. */
	static final class Elsewhere {

		static Lookup lookup() {
			return MethodHandles.lookup();
		}
	}
}
