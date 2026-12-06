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

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassUnion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A sealed class an instance of which can be a member is listed beside the classes it permits. */
class ConcreteSealedMemberTest {

	/** The JDK seals an enum with a constant body, permitting the body's class; it stays an atom written by name. */
	@Test
	void anEnumWithAConstantBodyIsAnAtom() throws Throwable {
		DataBindContext context = DataBindContext.builder().build();
		assertAll(
				() -> assertTrue(Bodied.class.isSealed()),
				() -> assertEquals(String.class, ((DataClassAtom) context.getDescriptor(Bodied.class)).dataClass()),
				() -> assertEquals(String.class, ((DataClassAtom) context.getDescriptor(Operation.class)).dataClass()));
	}

	/** A constant with a body is an instance of the body's class, and its enum's bridge carries it by name. */
	@Test
	void eachConstantOfAnEnumWithAConstantBodyCrossesTheEnumsBridgeByName() throws Throwable {
		DataBindContext context = DataBindContext.builder().build();
		DataClassBridge bodied = context.getDescriptor(Bodied.class).bridge().orElseThrow();
		DataClassBridge operation = context.getDescriptor(Operation.class).bridge().orElseThrow();
		assertAll(Stream.of(Stream.of(Bodied.values()).map(constant -> crosses(bodied, constant)),
				Stream.of(Operation.values()).map(constant -> crosses(operation, constant)))
				.flatMap(each -> each));
	}

	/** A component of the enum's type is described by the enum's own atom. */
	@Test
	void aComponentOfAnEnumWithAConstantBodyIsTheEnumsAtom() throws Throwable {
		DataBindContext context = DataBindContext.builder().build();
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(EnumHolder.class)).fields();
		assertAll(
				() -> assertSame(context.getDescriptor(Bodied.class), fields[0].dataClass()),
				() -> assertSame(context.getDescriptor(Operation.class), fields[1].dataClass()));
	}

	/** The enum is the member, never the class of a constant's body. */
	@Test
	void anEnumWithAConstantBodyIsAMemberOfItsUnion() throws DataBindException {
		DataClassUnion union = (DataClassUnion) DataBindContext.builder().build().getDescriptor(Choice.class);
		assertAll(
				() -> assertEquals(Set.of(Operation.class, Count.class), Set.of(union.memberTypes())),
				() -> assertTrue(union.isSealed()));
	}

	/** A caller asks by the constant's declaring enum, which the union lists, and not by the body's class. */
	@Test
	void eachConstantOfAnEnumWithAConstantBodyIsAMemberAsItsEnum() throws DataBindException {
		DataClassUnion union = (DataClassUnion) DataBindContext.builder().build().getDescriptor(Choice.class);
		assertAll(Stream.of(Operation.values()).map(constant -> () -> {
			assertTrue(union.isMemberType(constant.getDeclaringClass()));
			assertFalse(List.of(union.memberTypes()).contains(constant.getClass()));
		}));
	}

	/** A sealed class described as a record is a member, and so is each class it permits. */
	@Test
	void aConcreteSealedClassBetweenTheRootAndTheLeavesIsAMember() throws DataBindException {
		DataClassUnion union = (DataClassUnion) DataBindContext.builder().build().getDescriptor(Top.class);
		assertAll(
				() -> assertEquals(Set.of(TopLeaf.class, Middle.class, MiddleLeaf.class),
						Set.of(union.memberTypes())),
				() -> assertTrue(union.isSealed(), "a sealed member's subclasses are all listed"));
	}

	/** The concrete sealed class is described as a record of its own fields, apart from the class it permits. */
	@Test
	void aConcreteSealedMemberAndTheClassItPermitsAreEachARecordOfTheirOwnFields() throws Throwable {
		DataBindContext context = DataBindContext.builder().build();
		DataClassUnion union = (DataClassUnion) context.getDescriptor(Top.class);
		assertAll(Stream.of(new Middle(1), new MiddleLeaf(2, 3), new TopLeaf(4)).map(member -> () -> {
			DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(member.getClass());
			Object[] values = Arrays.stream(descriptor.fields()).map(field -> field.get(member)).toArray();

			assertTrue(union.isMemberType(member.getClass()));
			assertEquals(member, descriptor.constructor().invoke(values));
		}));
		assertEquals(List.of("m", "leaf"), Arrays.stream(((DataClassRecord) context.getDescriptor(MiddleLeaf.class))
				.fields()).map(DataClassField::name).toList());
	}

	private static Executable crosses(DataClassBridge bridge, Enum<?> constant) {
		return () -> {
			assertEquals(constant.name(), bridge.toData(constant));
			assertSame(constant, bridge.toObject(constant.name()));
		};
	}

	public enum Bodied {
		PLAIN,
		BODIED {
			@Override
			int weight() {
				return 2;
			}
		};

		int weight() {
			return 1;
		}
	}

	public sealed interface Choice permits Operation, Count {
	}

	/** Abstract, as an enum is whose every constant has a body. */
	public enum Operation implements Choice {
		PLUS {
			@Override
			int apply(int a, int b) {
				return a + b;
			}
		},
		MINUS {
			@Override
			int apply(int a, int b) {
				return a - b;
			}
		};

		abstract int apply(int a, int b);
	}

	public record Count(int n) implements Choice {
	}

	public record EnumHolder(Bodied bodied, Operation operation) {
	}


	public sealed interface Top permits TopLeaf, Middle {
	}

	public record TopLeaf(int t) implements Top {
	}

	public static sealed class Middle implements Top permits MiddleLeaf {
		private final int m;

		@Record
		public Middle(int m) {
			this.m = m;
		}

		public int m() {
			return m;
		}

		@Override
		public boolean equals(Object other) {
			return other != null && other.getClass() == getClass() && ((Middle) other).m == m;
		}

		@Override
		public int hashCode() {
			return m;
		}
	}

	public static final class MiddleLeaf extends Middle {
		private final int leaf;

		@Record
		public MiddleLeaf(int m, int leaf) {
			super(m);
			this.leaf = leaf;
		}

		public int leaf() {
			return leaf;
		}

		@Override
		public boolean equals(Object other) {
			return super.equals(other) && ((MiddleLeaf) other).leaf == leaf;
		}

		@Override
		public int hashCode() {
			return 31 * m() + leaf;
		}
	}
}
