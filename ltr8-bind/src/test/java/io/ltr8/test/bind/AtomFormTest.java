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
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataParameterizedType;
import io.ltr8.bind.analysis.CodeAnalysisException;
import io.ltr8.test.data.AtomForms.AbstractWithAtomConstructor;
import io.ltr8.test.data.AtomForms.AccessorBesideToData;
import io.ltr8.test.data.AtomForms.AccessorOfAnotherType;
import io.ltr8.test.data.AtomForms.AccessorTakingAParameter;
import io.ltr8.test.data.AtomForms.BareToData;
import io.ltr8.test.data.AtomForms.BoxedConstructorAndPrimitiveAccessor;
import io.ltr8.test.data.AtomForms.CodeBase;
import io.ltr8.test.data.AtomForms.ConstructorAndAccessor;
import io.ltr8.test.data.AtomForms.ConstructorAndToData;
import io.ltr8.test.data.AtomForms.ConstructorNotPublic;
import io.ltr8.test.data.AtomForms.FactoryAndAccessor;
import io.ltr8.test.data.AtomForms.FactoryAndToData;
import io.ltr8.test.data.AtomForms.FactoryBesideConstructor;
import io.ltr8.test.data.AtomForms.FactoryReturningAnotherType;
import io.ltr8.test.data.AtomForms.FactoryWithoutWayOut;
import io.ltr8.test.data.AtomForms.Holder;
import io.ltr8.test.data.AtomForms.InheritsDefaultToData;
import io.ltr8.test.data.AtomForms.InheritsDefaultToDataOfAHiddenInterface;
import io.ltr8.test.data.AtomForms.InheritsMarkedAccessor;
import io.ltr8.test.data.AtomForms.InheritsMarkedAccessorWithoutWayIn;
import io.ltr8.test.data.AtomForms.InterfaceAtom;
import io.ltr8.test.data.AtomForms.InheritsToData;
import io.ltr8.test.data.AtomForms.InheritsToDataThroughATypeArgument;
import io.ltr8.test.data.AtomForms.Keys;
import io.ltr8.test.data.AtomForms.Marked;
import io.ltr8.test.data.AtomForms.MarkedToData;
import io.ltr8.test.data.AtomForms.OpenToDataAtom;
import io.ltr8.test.data.AtomForms.OutOfRange;
import io.ltr8.test.data.AtomForms.Plain;
import io.ltr8.test.data.AtomForms.RawToDataAtom;
import io.ltr8.test.data.AtomForms.RecordWithAtomAccessor;
import io.ltr8.test.data.AtomForms.RecordWithAtomConstructor;
import io.ltr8.test.data.AtomForms.ToDataOfARecord;
import io.ltr8.test.data.AtomForms.ToDataOfAnotherType;
import io.ltr8.test.data.AtomForms.ToDataTypeOnly;
import io.ltr8.test.data.AtomForms.ToDataWithoutAtom;
import io.ltr8.test.data.AtomForms.TwoAccessors;
import io.ltr8.test.data.AtomForms.TwoFactories;
import io.ltr8.test.data.AtomForms.TypeOnly;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An atom says both its way in and its way out, and nothing is found by name: {@code @Atom} on one public constructor
 * or public static method taking a value the wire carries, and {@code @Atom} on one public instance method returning
 * it or {@code ToData<S>} with {@code S} that value. Anything else is refused, naming the class.
 */
class AtomFormTest {

	private final DataBindContext context = DataBindContext.builder().build();

	/** One atom, the value it is written as, and the class that value is described by. */
	private record Form(Object atom, Object data, Class<?> dataClass) {
	}

	private static final List<Form> FORMS = List.of(
			new Form(new ConstructorAndAccessor("A-1"), "A-1", String.class),
			new Form(new ConstructorAndToData("A-2"), "A-2", String.class),
			new Form(FactoryAndAccessor.of(3), 3, int.class),
			new Form(FactoryAndToData.of(4), 4, int.class),
			new Form(new BoxedConstructorAndPrimitiveAccessor(5), 5, Integer.class),
			new Form(new MarkedToData("A-6"), "A-6", String.class),
			new Form(new InheritsToData("A-7"), "A-7", String.class),
			new Form(new InheritsToDataThroughATypeArgument(8L), 8L, long.class),
			new Form(new InheritsMarkedAccessor("A-9"), "A-9", String.class),
			new Form(new InheritsDefaultToData("A-10"), "A-10", String.class),
			new Form(new InheritsDefaultToDataOfAHiddenInterface("A-11"), "A-11", String.class),
			new Form(Plain.ONE, "ONE", String.class),
			new Form(Marked.TWO, "TWO", String.class));

	// --- bound

	@Test
	void eachFormIsAnAtomDescribedByTheValueItsWayInTakes() {
		assertAll(FORMS.stream().<Executable>map(form -> () -> {
			DataClassAtom atom = assertInstanceOf(DataClassAtom.class, context.getDescriptor(form.atom().getClass()));
			assertEquals(form.dataClass(), atom.dataClass(), form.atom().getClass().getSimpleName());
			assertTrue(atom.bridge().isPresent(), form.atom().getClass().getSimpleName());
		}));
	}

	@Test
	void eachFormsBridgeWritesTheValueItsWayOutGivesAndReadsItBackThroughItsWayIn() {
		assertAll(FORMS.stream().<Executable>map(form -> () -> {
			DataClassBridge bridge = context.getDescriptor(form.atom().getClass()).bridge().orElseThrow();
			String name = form.atom().getClass().getSimpleName();
			assertEquals(form.data(), bridge.toData(form.atom()), name);
			Object read = bridge.toObject(form.data());
			assertEquals(form.atom().getClass(), read.getClass(), name);
			assertEquals(form.data(), bridge.toData(read), name);
		}));
	}

	/** The component's accessor and constructor slot carry the atom itself; its descriptor carries the bridge. */
	@Test
	void eachFormAsARecordComponentIsDescribedByItsOwnAtom() {
		assertAll(FORMS.stream().<Executable>map(form -> () -> {
			DataClassRecord holder = (DataClassRecord) described(Holder.class, form.atom().getClass());
			DataClassField field = holder.fields()[0];
			String name = form.atom().getClass().getSimpleName();
			DataClassAtom atom = assertInstanceOf(DataClassAtom.class, field.dataClass(), name);
			assertEquals(form.atom().getClass(), atom.typeClass(), name);
			assertEquals(form.dataClass(), atom.dataClass(), name);

			Object held = field.get(new Holder<>(form.atom()));
			assertEquals(form.atom(), held, name);
			assertEquals(form.data(), atom.bridge().orElseThrow().toData(held), name);
			Object read = atom.bridge().orElseThrow().toObject(form.data());
			Holder<?> built = assertInstanceOf(Holder.class, holder.constructor().invoke(new Object[] { read }), name);
			assertEquals(form.atom().getClass(), built.value().getClass(), name);
		}));
	}

	@Test
	void eachFormAsAMapKeyIsDescribedByItsOwnAtom() {
		assertAll(FORMS.stream().<Executable>map(form -> () -> {
			DataClassRecord keys = (DataClassRecord) described(Keys.class, form.atom().getClass());
			DataClassMap map = assertInstanceOf(DataClassMap.class, keys.fields()[0].dataClass());
			String name = form.atom().getClass().getSimpleName();
			DataClassAtom key = assertInstanceOf(DataClassAtom.class, map.keyDataClass(), name);
			assertEquals(form.atom().getClass(), key.typeClass(), name);
			assertEquals(form.data(), key.bridge().orElseThrow().toData(form.atom()), name);

			Object built = map.constructor().invoke(1);
			map.put().invoke(built, key.bridge().orElseThrow().toObject(form.data()), "x");
			assertEquals(1, (int) map.size().invoke(built), name);
			assertEquals(String.class, map.valueDataClass().typeClass(), name);
			Object entry = map.next().invoke(map.iterator().invoke(built));
			assertEquals(form.atom().getClass(), map.key().invoke(entry).getClass(), name);
			assertEquals("x", map.value().invoke(entry), name);
		}));
	}

	/** Registering a class as an atom keeps the form it says, as describing it would. */
	@Test
	void eachFormKeepsItsFormWhenRegisteredAsAnAtom() {
		assertAll(FORMS.stream().<Executable>map(form -> () -> {
			Class<?> type = form.atom().getClass();
			DataClass registered = DataBindContext.builder().registerAtom(type).build().getDescriptor(type);
			assertEquals(form.dataClass(), registered.dataClass(), type.getSimpleName());
			assertTrue(registered.bridge().isPresent(), type.getSimpleName());
		}));
	}

	@Test
	void anInterfaceIsAnAtomWrittenThroughTheToDataItInherits() throws DataBindException {
		DataClassAtom atom = assertInstanceOf(DataClassAtom.class, context.getDescriptor(InterfaceAtom.class));
		assertEquals(String.class, atom.dataClass());
		DataClassBridge bridge = atom.bridge().orElseThrow();
		assertEquals("A-12", bridge.toData(InterfaceAtom.of("A-12")));
		InterfaceAtom read = assertInstanceOf(InterfaceAtom.class, bridge.toObject("A-12"));
		assertEquals("A-12", read.toData());
	}

	@Test
	void anInterfaceAtomAsARecordComponentIsDescribedByItsOwnAtom() throws Throwable {
		DataClassRecord holder = (DataClassRecord) described(Holder.class, InterfaceAtom.class);
		DataClassAtom atom = assertInstanceOf(DataClassAtom.class, holder.fields()[0].dataClass());
		assertEquals(InterfaceAtom.class, atom.typeClass());

		Object read = atom.bridge().orElseThrow().toObject("A-13");
		Holder<?> built = assertInstanceOf(Holder.class, holder.constructor().invoke(new Object[] { read }));
		assertEquals("A-13", assertInstanceOf(InterfaceAtom.class, built.value()).toData());
		assertEquals("A-13", atom.bridge().orElseThrow().toData(holder.fields()[0].get(built)));
	}

	/** Described or registered bare, a record's own {@code @Atom} is a second way to write it, and is refused. */
	@Test
	void aRecordMarkingAtomIsRefusedNamingTheBridgeThatGivesItAnAtomForm() {
		String constructor = "the constructor RecordWithAtomConstructor(String)";
		String accessor = "the method RecordWithAtomAccessor.code()";
		assertAll(
				() -> assertEquals(RecordWithAtomConstructor.class.getName() + " is a record, written as its "
						+ "components, but carries @Atom on " + constructor + ", which says it is an atom: remove it; "
						+ "an atom form for a record comes from registerAtom(RecordWithAtomConstructor.class, bridge)",
						refusal(RecordWithAtomConstructor.class)),
				() -> assertEquals(RecordWithAtomAccessor.class.getName() + " is a record, written as its components, "
						+ "but carries @Atom on " + accessor + ", which says it is an atom: remove it; an atom form for "
						+ "a record comes from registerAtom(RecordWithAtomAccessor.class, bridge)",
						refusal(RecordWithAtomAccessor.class)),
				() -> assertEquals(registered(RecordWithAtomConstructor.class, constructor),
						registration(RecordWithAtomConstructor.class)),
				() -> assertEquals(registered(RecordWithAtomAccessor.class, accessor),
						registration(RecordWithAtomAccessor.class)));
	}

	private static List<String> registered(Class<?> record, String member) {
		String refusal = record.getName() + " is registered as an atom, but is a record, whose @Atom on " + member
				+ " nothing reads: remove it; an atom form for a record comes from registerAtom("
				+ record.getSimpleName() + ".class, bridge)";
		return List.of(CodeAnalysisException.class.getName() + ": " + refusal, refusal);
	}

	@Test
	void aToDataClassMarkingNoWayInStaysABridgedRecord() {
		assertEquals(ToDataWithoutAtom.class.getName() + " implements ToData<String>, but java.lang.String is an atom; "
				+ "ToData names a record class described by its own components: a class written as String is an atom, "
				+ "and marks its way in @Atom", refusal(ToDataWithoutAtom.class));
	}

	// --- refused: no way out said

	@Test
	void aBareToDataIsNoWayOut() {
		String atom = BareToData.class.getName();
		assertEquals(atom + " marks constructor " + atom + "(java.lang.String) @Atom, its way in, and says no way "
				+ "out: mark the public instance method returning java.lang.String @Atom, or implement "
				+ "ToData<java.lang.String>", refusal(BareToData.class));
	}

	@Test
	void aFactoryWithNoWayOutIsToldToSayOneNamingTheBox() {
		String atom = FactoryWithoutWayOut.class.getName();
		assertEquals(atom + " marks method " + atom + ".of(int) @Atom, its way in, and says no way out: mark the "
				+ "public instance method returning int @Atom, or implement ToData<java.lang.Integer>",
				refusal(FactoryWithoutWayOut.class));
	}

	// --- refused: no way in said

	@Test
	void atomOnTheTypeAloneIsRefused() {
		assertAll(Stream.of(TypeOnly.class, ToDataTypeOnly.class).<Executable>map(type -> () -> assertEquals(type.getName()
				+ " carries @Atom and marks no constructor or static method @Atom: an atom's way in is one public "
				+ "constructor or public static method marked @Atom, taking a value the wire carries",
				refusal(type))));
	}

	/** Registered as an atom, a class marking a way out and no way in would be one with no bridge. */
	@Test
	void aWayOutAloneIsRefusedWhenRegisteredAsAnAtom() {
		assertAll(Stream.of(InheritsMarkedAccessorWithoutWayIn.class).flatMap(type -> {
			String wayOut = CodeBase.class.getName() + ".code()";
			String refusal = type.getName() + " says a way out, method " + wayOut + " marked @Atom, and marks no "
					+ "constructor or static method @Atom: an atom's way in is one public constructor or public static "
					+ "method marked @Atom, taking a value the wire carries";
			return Stream.of(1, 2).<Executable>map(run -> () -> assertEquals(
					List.of(CodeAnalysisException.class.getName() + ": " + refusal, refusal), registration(type)));
		}));
	}

	// --- refused: two ways in, or two ways out

	@Test
	void twoFactoriesAreRefused() {
		String atom = TwoFactories.class.getName();
		assertEquals(atom + " marks two ways in @Atom, method " + atom + ".first(int) and method " + atom
				+ ".second(int): an atom has one", refusal(TwoFactories.class));
	}

	@Test
	void aFactoryBesideAConstructorIsRefused() {
		String atom = FactoryBesideConstructor.class.getName();
		assertEquals(atom + " marks two ways in @Atom, constructor " + atom + "(int) and method " + atom
				+ ".of(int): an atom has one", refusal(FactoryBesideConstructor.class));
	}

	@Test
	void twoMarkedAccessorsAreRefused() {
		String atom = TwoAccessors.class.getName();
		assertEquals(atom + " says two ways out, method " + atom + ".code() marked @Atom and method " + atom
				+ ".label() marked @Atom: an atom has one", refusal(TwoAccessors.class));
	}

	@Test
	void aMarkedAccessorBesideToDataIsRefused() {
		String atom = AccessorBesideToData.class.getName();
		assertEquals(atom + " says two ways out, method " + atom + ".code() marked @Atom and method " + atom
				+ ".toData() of ToData<java.lang.String>: an atom has one", refusal(AccessorBesideToData.class));
	}

	// --- refused: the two halves disagree

	@Test
	void anAccessorOfAnotherTypeIsRefused() {
		String atom = AccessorOfAnotherType.class.getName();
		assertEquals(atom + "'s way in constructor " + atom + "(java.lang.String) takes java.lang.String and its way "
				+ "out method " + atom + ".length() marked @Atom returns int: both halves of an atom carry one value",
				refusal(AccessorOfAnotherType.class));
	}

	@Test
	void aToDataOfAnotherTypeIsRefused() {
		String atom = ToDataOfAnotherType.class.getName();
		assertEquals(atom + "'s way in method " + atom + ".of(int) takes int and its way out method " + atom
				+ ".toData() of ToData<java.lang.String> returns java.lang.String: both halves of an atom carry one "
				+ "value", refusal(ToDataOfAnotherType.class));
	}

	@Test
	void aToDataOfARecordBesideAWayInIsRefused() {
		String atom = ToDataOfARecord.class.getName();
		String record = OutOfRange.class.getName();
		assertEquals(atom + "'s way in constructor " + atom + "(java.lang.String) takes java.lang.String and its way "
				+ "out method " + atom + ".toData() of ToData<" + record + "> returns " + record + ": both halves of "
				+ "an atom carry one value", refusal(ToDataOfARecord.class));
	}

	// --- refused: @Atom where it cannot apply

	@Test
	void aFactoryReturningAnotherTypeIsRefused() {
		String atom = FactoryReturningAnotherType.class.getName();
		assertEquals(atom + " marks method " + atom + ".of(int) @Atom, which returns java.lang.String: a static way "
				+ "in returns " + atom, refusal(FactoryReturningAnotherType.class));
	}

	@Test
	void anAccessorTakingAParameterIsRefused() {
		String atom = AccessorTakingAParameter.class.getName();
		assertEquals(atom + " marks method " + atom + ".code(int) @Atom, which takes parameters: an instance method "
				+ "marked @Atom is the way out, and takes none", refusal(AccessorTakingAParameter.class));
	}

	@Test
	void aConstructorThatIsNotPublicIsRefused() {
		String atom = ConstructorNotPublic.class.getName();
		assertEquals(atom + " is bound through a member that is not accessible: constructor " + atom
				+ "(java.lang.String), which is not public", refusal(ConstructorNotPublic.class));
	}

	@Test
	void aConstructorOfAnAbstractClassIsRefused() {
		String atom = AbstractWithAtomConstructor.class.getName();
		assertEquals(atom + " is abstract, so constructor " + atom + "(java.lang.String), marked @Atom, cannot build "
				+ "it: an abstract class's way in is a static method", refusal(AbstractWithAtomConstructor.class));
	}

	@Test
	void aRawToDataBesideAWayInIsRefused() {
		String atom = RawToDataAtom.class.getName();
		assertEquals(atom + " implements ToData raw: a way out through ToData names the value it returns, "
				+ "ToData<S>", refusal(RawToDataAtom.class));
	}

	@Test
	void anOpenToDataBesideAWayInIsRefused() {
		String atom = OpenToDataAtom.class.getName();
		assertEquals(atom + " implements ToData<T>: a way out through ToData names the value it returns by a class",
				refusal(OpenToDataAtom.class));
	}

	/** A refusal reaches a caller registering the class as an atom unchanged. */
	@Test
	void aRefusalPassesUpThroughRegistrationAsItself() {
		IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
				() -> DataBindContext.builder().registerAtom(BareToData.class).build());
		assertEquals(refusal(BareToData.class), thrown.getCause().getMessage());
	}

	private DataClass described(Class<?> holder, Type argument) {
		try {
			return context.getDescriptor(holder, new DataParameterizedType(holder, argument));
		} catch (DataBindException e) {
			throw new AssertionError(e);
		}
	}

	/** Registering {@code type} as an atom in a fresh context: the refusal's message and its causes'. */
	private static List<String> registration(Class<?> type) {
		IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
				() -> DataBindContext.builder().registerAtom(type).build());
		return Stream.<Throwable>iterate(thrown, Objects::nonNull, Throwable::getCause).map(Throwable::getMessage)
				.toList();
	}

	private static String refusal(Class<?> type) {
		DataBindException thrown = assertThrows(DataBindException.class,
				() -> DataBindContext.builder().build().getDescriptor(type));
		return thrown.getMessage();
	}
}
