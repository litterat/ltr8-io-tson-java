/*
 * Copyright (c) 2021, Litterat Pty Ltd. All Rights Reserved.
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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassUnion;
import io.ltr8.test.data.union.OpenBranchUnion;
import io.ltr8.test.data.union.OpenBranchUnionCircle;
import io.ltr8.test.data.union.OpenBranchUnionHolder;
import io.ltr8.test.data.union.OpenBranchUnionPoint;
import io.ltr8.test.data.union.OpenBranchUnionShape;
import io.ltr8.test.data.union.OpenBranchUnionSquare;

/**
 * A sealed union with a <b>non-sealed branch</b> -- the one union shape the rest of this suite does not
 * cover, and the one where membership by exact class gives the wrong answer.
 *
 * <p>{@code UnionBinder} flattens a sealed hierarchy to its leaves but keeps a non-sealed permitted
 * type as a member in its own right, because its implementations cannot be known at analysis time; that is
 * also why the resulting union is built extensible ({@code isSealed == false}) and why
 * {@link DataClassUnion#addMemberType} exists. An implementation is a member through the open member standing for
 * it, which membership by exact class would miss.
 */
public class OpenBranchUnionTest {

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	private DataClassUnion union() throws DataBindException {
		return (DataClassUnion) context.getDescriptor(OpenBranchUnion.class);
	}

	/** The shape: one closed leaf, and the non-sealed branch kept as a member rather than walked into. */
	@Test
	public void theOpenBranchIsItselfAMemberAndTheUnionStaysExtensible() throws DataBindException {
		DataClassUnion union = union();

		Assertions.assertFalse(union.isSealed(), "a non-sealed branch keeps the union extensible");
		Assertions.assertTrue(union.isMemberType(OpenBranchUnionPoint.class), "the closed leaf is a member");
		Assertions.assertTrue(union.isMemberType(OpenBranchUnionShape.class),
				"the non-sealed branch is kept as a member rather than walked into");
		Assertions.assertEquals(2, union.memberTypes().length, "and those two are all that analysis can know");
	}

	/** The rule: an implementation of the open branch is a member, though analysis never listed it. */
	@Test
	public void anImplementationOfTheOpenBranchIsAMember() throws DataBindException {
		Assertions.assertTrue(union().isMemberType(OpenBranchUnionCircle.class));
	}

	/**
	 * And asking registers it, so the class becomes reachable through {@link DataClassUnion#memberTypes}.
	 * That is what makes the membership usable rather than merely acknowledged: a caller resolves the
	 * class's own descriptor from there, so the value is written and read as itself rather than as the
	 * abstract branch it arrived under.
	 */
	@Test
	public void askingRegistersTheImplementation() throws DataBindException {
		DataClassUnion union = union();
		Assertions.assertFalse(List.of(union.memberTypes()).contains(OpenBranchUnionCircle.class),
				"not listed before the question is asked");

		union.isMemberType(OpenBranchUnionCircle.class);

		Assertions.assertTrue(List.of(union.memberTypes()).contains(OpenBranchUnionCircle.class));
		Assertions.assertEquals(OpenBranchUnionCircle.class,
				context.getDescriptor(OpenBranchUnionCircle.class).typeClass());
	}

	/** Memoisation, not a change of answer: asking twice gives the same result and adds one member. */
	@Test
	public void askingTwiceAddsOneMember() throws DataBindException {
		DataClassUnion union = union();

		Assertions.assertTrue(union.isMemberType(OpenBranchUnionCircle.class));
		int afterFirst = union.memberTypes().length;
		Assertions.assertTrue(union.isMemberType(OpenBranchUnionCircle.class));

		Assertions.assertEquals(afterFirst, union.memberTypes().length);
	}

	/** Several implementations may join the same branch, each keeping its own identity. */
	@Test
	public void severalImplementationsMayJoinTheSameOpenBranch() throws DataBindException {
		DataClassUnion union = union();

		Assertions.assertTrue(union.isMemberType(OpenBranchUnionCircle.class));
		Assertions.assertTrue(union.isMemberType(OpenBranchUnionSquare.class));
		Assertions.assertEquals(4, union.memberTypes().length);
	}

	/** A class implementing nothing in the union is refused, and the attempt registers nothing. */
	@Test
	public void anUnrelatedClassIsNotAMember() throws DataBindException {
		DataClassUnion union = union();

		Assertions.assertFalse(union.isMemberType(String.class));
		Assertions.assertEquals(2, union.memberTypes().length);
	}

	/** {@code null} is not a member, as it never was. */
	@Test
	public void nullIsNotAMember() throws DataBindException {
		Assertions.assertFalse(union().isMemberType(null));
	}

	/** The construct/read path asks the same question, so an implementation reaches a constructor slot. */
	@Test
	public void checkIsMemberAcceptsAnImplementationOfTheOpenBranch() throws DataBindException {
		OpenBranchUnion value = new OpenBranchUnionCircle(1, 2);

		Assertions.assertSame(value, union().checkIsMember(value));
	}

	/** And still rejects what is genuinely not a member, with the union's members named. */
	@Test
	public void checkIsMemberStillRejectsAnUnrelatedValue() throws DataBindException {
		DataClassUnion union = union();

		DataBindException thrown =
				Assertions.assertThrows(DataBindException.class, () -> union.checkIsMember("not a shape"));

		Assertions.assertTrue(thrown.getMessage().contains("not in valid types"), thrown.getMessage());
	}

	/**
	 * A slot, a list's element and an array's element of the union's type are each described by the one union, so
	 * an implementation admitted through any of them is a member through all of them.
	 */
	@Test
	public void eachUnionTypedComponentIsDescribedByTheOneUnion() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(OpenBranchUnionHolder.class)).fields();
		DataClassUnion union = union();

		DataClassUnion element = (DataClassUnion) ((DataClassArray) fields[1].dataClass()).arrayDataClass();

		Assertions.assertSame(union, fields[0].dataClass());
		Assertions.assertSame(union, element);
		Assertions.assertSame(union, ((DataClassArray) fields[2].dataClass()).arrayDataClass());

		Assertions.assertTrue(element.isMemberType(OpenBranchUnionCircle.class));
		Assertions.assertTrue(List.of(union.memberTypes()).contains(OpenBranchUnionCircle.class));
	}

	/** The constructor and the accessors pass implementations of the open branch through as themselves. */
	@Test
	public void theConstructorTakesImplementationsOfTheOpenBranchInEverySlot() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(OpenBranchUnionHolder.class);
		OpenBranchUnion circle = new OpenBranchUnionCircle(1, 2);
		OpenBranchUnion square = new OpenBranchUnionSquare(3, 4);
		List<OpenBranchUnion> list = List.of(circle, square);
		OpenBranchUnion[] array = { square, circle };

		OpenBranchUnionHolder built =
				(OpenBranchUnionHolder) descriptor.constructor().invoke(new Object[] { circle, list, array });

		Assertions.assertEquals(List.of(circle, list, array),
				Arrays.stream(descriptor.fields()).map(field -> field.get(built)).toList());
	}

	/** The array's own handles store and give back implementations of the open branch, in order. */
	@Test
	public void theArrayHandlesCarryImplementationsOfTheOpenBranch() throws Throwable {
		DataClassArray array = (DataClassArray) ((DataClassRecord) context.getDescriptor(OpenBranchUnionHolder.class))
				.fields()[2].dataClass();
		List<OpenBranchUnion> members = List.of(new OpenBranchUnionCircle(1, 2), new OpenBranchUnionSquare(3, 4));

		Object built = array.constructor().invoke(members.size());
		Object writing = array.iterator().invoke(built);
		for (OpenBranchUnion member : members) {
			array.put().invoke(built, writing, member);
		}
		Object reading = array.iterator().invoke(built);

		Assertions.assertEquals(OpenBranchUnion[].class, built.getClass());
		Assertions.assertEquals(members.size(), (int) array.size().invoke(built));
		Assertions.assertEquals(members, List.of(array.get().invoke(built, reading), array.get().invoke(built, reading)));
	}

	/** An implementation's own descriptor is a record, so it is written and read as itself, not as the branch. */
	@Test
	public void anImplementationIsDescribedAsItself() throws Throwable {
		DataClassRecord circle = (DataClassRecord) context.getDescriptor(OpenBranchUnionCircle.class);

		Assertions.assertEquals(List.of("x", "radius"),
				Arrays.stream(circle.fields()).map(DataClassField::name).toList());
		Assertions.assertEquals(new OpenBranchUnionCircle(1, 2), circle.constructor().invoke(new Object[] { 1, 2 }));
	}
}
