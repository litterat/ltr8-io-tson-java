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
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataParameterizedType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A map or a collection subclass binds at the type arguments its supertype is given: fixed by the subclass, or passed
 * on from its own parameters and supplied where it is described.
 */
class ContainerSubclassTest {

	public static class Names extends ArrayList<String> {
		private static final long serialVersionUID = 1L;
	}

	public static class Counts extends HashMap<String, Integer> {
		private static final long serialVersionUID = 1L;
	}

	/** Its own parameter is the map's value, not its key. */
	public static class Labels<V> extends HashMap<String, V> {
		private static final long serialVersionUID = 1L;
	}

	public static class Open<E> extends ArrayList<E> {
		private static final long serialVersionUID = 1L;
	}

	public record Holder(Names names, Counts counts, Labels<Integer> labels) {
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void aSubclassFixingItsSupertypesArgumentsBindsAtThem() throws DataBindException {
		DataClassArray names = assertInstanceOf(DataClassArray.class, context.getDescriptor(Names.class));
		assertEquals(String.class, names.arrayDataClass().typeClass());
		DataClassMap counts = assertInstanceOf(DataClassMap.class, context.getDescriptor(Counts.class));
		assertEquals(String.class, counts.keyDataClass().typeClass());
		assertEquals(Integer.class, counts.valueDataClass().typeClass());
	}

	@Test
	void aSubclassPassingItsParameterOnBindsItWhereTheSupertypeTakesIt() throws DataBindException {
		DataClassMap labels = assertInstanceOf(DataClassMap.class, context.getDescriptor(Labels.class,
				new DataParameterizedType(Labels.class, Integer.class)));
		assertEquals(String.class, labels.keyDataClass().typeClass());
		assertEquals(Integer.class, labels.valueDataClass().typeClass());
	}

	@Test
	void aSubclassLeavingItsParameterOpenStillNeedsOne() {
		assertEquals("Collection must provide parameterized type information",
				assertThrows(DataBindException.class, () -> context.getDescriptor(Open.class)).getMessage());
		assertEquals("Map must provide parameterized type information",
				assertThrows(DataBindException.class, () -> context.getDescriptor(Labels.class)).getMessage());
	}

	@Test
	void eachComponentIsDescribedAsItsOwnSubclassAtItsArguments() throws DataBindException {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(Holder.class)).fields();

		DataClassArray names = assertInstanceOf(DataClassArray.class, fields[0].dataClass());
		DataClassMap counts = assertInstanceOf(DataClassMap.class, fields[1].dataClass());
		DataClassMap labels = assertInstanceOf(DataClassMap.class, fields[2].dataClass());
		assertAll(
				() -> assertEquals(Names.class, names.typeClass()),
				() -> assertEquals(String.class, names.arrayDataClass().typeClass()),
				() -> assertEquals(Counts.class, counts.typeClass()),
				() -> assertEquals(Labels.class, labels.typeClass()),
				() -> assertEquals(String.class, labels.keyDataClass().typeClass()),
				() -> assertEquals(Integer.class, labels.valueDataClass().typeClass()));
	}

	@Test
	void aCollectionSubclassIsBuiltAndReadAsItself() throws Throwable {
		DataClassArray names = (DataClassArray) context.getDescriptor(Names.class);

		Object built = names.constructor().invoke(2);
		Object into = names.iterator().invoke(built);
		names.put().invoke(built, into, "a");
		names.put().invoke(built, into, "b");
		assertInstanceOf(Names.class, built);
		assertEquals(List.of("a", "b"), built);

		assertEquals(2, (int) names.size().invoke(built));
		Object from = names.iterator().invoke(built);
		assertEquals(List.of("a", "b"),
				Arrays.asList(names.get().invoke(built, from), names.get().invoke(built, from)));
	}

	@Test
	void aMapSubclassIsBuiltAndReadAsItself() throws Throwable {
		DataClassMap labels = (DataClassMap) context.getDescriptor(Labels.class,
				new DataParameterizedType(Labels.class, Integer.class));

		Object built = labels.constructor().invoke(1);
		labels.put().invoke(built, "y", 2);
		assertInstanceOf(Labels.class, built);
		assertEquals(Map.of("y", 2), built);

		assertEquals(1, (int) labels.size().invoke(built));
		Object entry = labels.next().invoke(labels.iterator().invoke(built));
		assertEquals(List.of("y", 2), List.of(labels.key().invoke(entry), labels.value().invoke(entry)));
	}

	@Test
	void theRecordsConstructorTakesEachSubclassAsItIs() throws Throwable {
		Names names = new Names();
		names.add("a");
		Counts counts = new Counts();
		counts.put("x", 1);
		Labels<Integer> labels = new Labels<>();
		labels.put("y", 2);
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(Holder.class);

		Holder built = (Holder) holder.constructor().invoke(new Object[] { names, counts, labels });

		assertAll(
				() -> assertSame(names, built.names()),
				() -> assertSame(counts, built.counts()),
				() -> assertSame(labels, built.labels()),
				() -> assertSame(names, holder.fields()[0].accessor().invoke(built)),
				() -> assertEquals(true, holder.fields()[0].isPresent().invoke(built)),
				() -> assertSame(labels, holder.fields()[2].get(built)));
	}
}
