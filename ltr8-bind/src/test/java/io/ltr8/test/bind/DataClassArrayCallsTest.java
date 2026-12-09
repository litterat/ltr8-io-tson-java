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
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.ThrowingHosts;
import io.ltr8.test.data.ThrowingHosts.Strings;
import org.junit.jupiter.api.Test;

import java.lang.reflect.UndeclaredThrowableException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An array's plain methods, over a Java array of objects and of a primitive, a {@code List}, a {@code Set} and a
 * collection class of its own: each returns what the handles beside it return, reads by index where
 * {@code indexed} says so, fills by index, and follows the one rule for a throwable.
 */
class DataClassArrayCallsTest {

	public record Holder(String[] names, int[] counts, List<String> list, Set<String> set, Strings strings) {
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void createBuildsWhatTheConstructorHandleBuilds() throws Throwable {
		for (String name : new String[] { "names", "counts", "list", "set", "strings" }) {
			DataClassArray array = array(name);
			Object typed = array.create(3);

			assertEquals(array.constructor().invoke(3).getClass(), typed.getClass(), name);
			assertEquals(array.size().invoke(array.constructor().invoke(3)), array.size(typed), name);
		}
		assertEquals(3, ((String[]) array("names").create(3)).length);
		assertEquals(3, ((int[]) array("counts").create(3)).length);
		assertInstanceOf(ArrayList.class, array("list").create(3));
	}

	@Test
	void sizeAndGetReturnWhatTheHandlesReturn() throws Throwable {
		assertReadsAsTheHandlesDo(array("names"), new String[] { "a", "b", "c" });
		assertReadsAsTheHandlesDo(array("counts"), new int[] { 100_000, 2, 3 });
		assertReadsAsTheHandlesDo(array("list"), new ArrayList<>(List.of("a", "b", "c")));
		assertReadsAsTheHandlesDo(array("list"), List.of("a", "b", "c"));
		assertReadsAsTheHandlesDo(array("list"), new LinkedList<>(List.of("a", "b", "c")));
		assertReadsAsTheHandlesDo(array("set"), new LinkedHashSet<>(List.of("a", "b", "c")));
	}

	@Test
	void indexedIsAJavaArrayOrARandomAccessList() throws DataBindException {
		assertTrue(array("names").indexed(new String[0]));
		assertTrue(array("counts").indexed(new int[0]));
		assertTrue(array("list").indexed(new ArrayList<>()));
		assertTrue(array("list").indexed(List.of("a")));
		assertFalse(array("list").indexed(new LinkedList<>()));
		assertFalse(array("set").indexed(new LinkedHashSet<>()));
	}

	@Test
	void getReachesAnElementByIndexOfAJavaArrayOrAList() throws DataBindException {
		assertEquals("b", array("names").get(new String[] { "a", "b" }, 1));
		assertEquals(100_000, array("counts").get(new int[] { 1, 100_000 }, 1));
		assertEquals("b", array("list").get(List.of("a", "b"), 1));
		assertEquals("b", array("list").get(new LinkedList<>(List.of("a", "b")), 1));
		assertThrows(IndexOutOfBoundsException.class, () -> array("names").get(new String[1], 1));
	}

	@Test
	void anIteratorOverAJavaArrayEndsAfterItsLastElement() throws DataBindException {
		Iterator<Object> elements = array("counts").iterator(new int[] { 7 });

		assertEquals(7, elements.next());
		assertFalse(elements.hasNext());
		assertThrows(NoSuchElementException.class, elements::next);
	}

	@Test
	void aCollectionsIteratorIsItsOwn() throws DataBindException {
		List<String> list = List.of("a", "b");

		assertEquals(list.iterator().getClass(), array("list").iterator(list).getClass());
	}

	@Test
	void putFillsAsTheHandlesFill() throws Throwable {
		assertFillsAsTheHandlesDo(array("names"), "a", "b", "c");
		assertFillsAsTheHandlesDo(array("counts"), 100_000, 2, 3);
		assertFillsAsTheHandlesDo(array("list"), "a", "b", "c");
		assertFillsAsTheHandlesDo(array("set"), "a", "b", "c");
		assertFillsAsTheHandlesDo(array("strings"), "a", "b", "c");

		DataClassArray names = array("names");
		Object filled = names.create(2);
		names.put(filled, 0, "x");
		names.put(filled, 1, "y");
		assertArrayEquals(new String[] { "x", "y" }, (String[]) filled);
	}

	@Test
	void anUncheckedExceptionFromTheClassPassesThroughAsItself() throws DataBindException {
		DataClassArray strings = array("strings");

		assertSame(ThrowingHosts.UNCHECKED,
				assertThrows(IllegalStateException.class, () -> strings.create(ThrowingHosts.UNCHECKED_SIZE)));
		for (String operation : new String[] { "size-", "get-", "iterator-" }) {
			Strings holding = holding(operation + "unchecked");
			assertSame(ThrowingHosts.UNCHECKED, assertThrows(IllegalStateException.class,
					() -> call(strings, operation, holding)), operation);
		}
		assertSame(ThrowingHosts.UNCHECKED,
				assertThrows(IllegalStateException.class, () -> strings.put(new Strings(0), 0, "unchecked")));
	}

	@Test
	void aCheckedExceptionFromTheClassArrivesAsTheCauseOfAnUndeclaredThrowableException()
			throws DataBindException {
		DataClassArray strings = array("strings");

		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> strings.create(ThrowingHosts.CHECKED_SIZE)).getCause());
		for (String operation : new String[] { "size-", "get-", "iterator-" }) {
			Strings holding = holding(operation + "checked");
			assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
					() -> call(strings, operation, holding)).getCause(), operation);
		}
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> strings.put(new Strings(0), 0, "checked")).getCause());
	}

	@Test
	void anArgumentOfTheWrongClassIsAClassCastException() throws DataBindException {
		DataClassArray names = array("names");
		DataClassArray counts = array("counts");
		DataClassArray set = array("set");

		assertThrows(ClassCastException.class, () -> names.size(List.of()));
		assertThrows(ClassCastException.class, () -> names.get(new int[1], 0));
		assertThrows(ClassCastException.class, () -> names.put(new String[1], 0, 1));
		assertThrows(ClassCastException.class, () -> counts.put(new int[1], 0, "1"));
		assertThrows(ClassCastException.class, () -> set.get(Set.of("a"), 0));
		assertThrows(ClassCastException.class, () -> set.put("not a set", 0, "a"));
		assertThrows(ClassCastException.class, () -> set.iterator("not a set"));
	}

	private static void assertReadsAsTheHandlesDo(DataClassArray array, Object value) throws Throwable {
		int size = (int) array.size().invoke(value);
		assertEquals(size, array.size(value));

		Object cursor = array.iterator().invoke(value);
		Iterator<Object> elements = array.iterator(value);
		for (int i = 0; i < size; i++) {
			Object byHandle = array.get().invoke(value, cursor);
			assertEquals(byHandle, elements.next());
			if (!(value instanceof Set)) {
				assertEquals(byHandle, array.get(value, i));
			}
		}
		assertFalse(elements.hasNext());
	}

	private static void assertFillsAsTheHandlesDo(DataClassArray array, Object... elements) throws Throwable {
		Object byHandles = array.constructor().invoke(elements.length);
		Object cursor = array.iterator().invoke(byHandles);
		Object typed = array.create(elements.length);
		for (int i = 0; i < elements.length; i++) {
			array.put().invoke(byHandles, cursor, elements[i]);
			array.put(typed, i, elements[i]);
		}
		assertEquals(contents(array, byHandles), contents(array, typed));
		assertEquals(List.of(elements), contents(array, typed));
	}

	private static List<Object> contents(DataClassArray array, Object value) {
		List<Object> contents = new ArrayList<>();
		array.iterator(value).forEachRemaining(contents::add);
		return contents;
	}

	private static Strings holding(String first) {
		Strings strings = new Strings(0);
		strings.add(first);
		return strings;
	}

	private static Object call(DataClassArray array, String operation, Object value) {
		return switch (operation) {
			case "size-" -> array.size(value);
			case "get-" -> array.get(value, 0);
			default -> array.iterator(value);
		};
	}

	private DataClassArray array(String component) throws DataBindException {
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(Holder.class);
		return (DataClassArray) holder.fields()[holder.fieldIndex().get(component)].dataClass();
	}
}
