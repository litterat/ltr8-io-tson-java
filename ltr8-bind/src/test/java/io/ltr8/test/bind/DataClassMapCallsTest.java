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
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.test.data.ThrowingHosts;
import io.ltr8.test.data.ThrowingHosts.Dictionary;
import org.junit.jupiter.api.Test;

import java.lang.reflect.UndeclaredThrowableException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A map's plain methods, over a {@code Map}, an {@code AnnotatedMap} and a map class of its own: each returns what
 * the handles beside it return, and follows the one rule for a throwable.
 */
class DataClassMapCallsTest {

	public record Holder(Map<String, Integer> plain, AnnotatedMap<String, String> annotated, Dictionary dictionary) {
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void createBuildsWhatTheConstructorHandleBuilds() throws Throwable {
		for (String name : new String[] { "plain", "annotated", "dictionary" }) {
			DataClassMap map = map(name);

			assertEquals(map.constructor().invoke(4).getClass(), map.create(4).getClass(), name);
		}
		assertInstanceOf(HashMap.class, map("plain").create(4));
	}

	@Test
	void sizeAndIteratorReturnWhatTheHandlesReturn() throws Throwable {
		Map<String, Integer> plain = new LinkedHashMap<>(Map.of("a", 1));
		plain.put("b", 100_000);
		AnnotatedMap<String, String> annotated = new AnnotatedMap<>();
		annotated.put("k", "v", Annotations.of(List.of(Annotation.of("note", "n"))));
		annotated.put("j", "w");

		assertReadsAsTheHandlesDo(map("plain"), plain);
		assertReadsAsTheHandlesDo(map("annotated"), annotated);
	}

	@Test
	void anAnnotatedMapsEntriesCarryTheirKeysBoxedWithTheirAnnotations() throws DataBindException {
		AnnotatedMap<String, String> annotated = new AnnotatedMap<>();
		Annotations note = Annotations.of(List.of(Annotation.of("note", "n")));
		annotated.put("k", "v", note);

		Map.Entry<Object, Object> entry = map("annotated").iterator(annotated).next();
		Annotated<?> key = assertInstanceOf(Annotated.class, entry.getKey());
		assertEquals("k", key.value());
		assertEquals(note, key.annotations());
		assertEquals("v", entry.getValue());
	}

	@Test
	void putFillsAsTheHandleFills() throws Throwable {
		DataClassMap plain = map("plain");
		Object byHandle = plain.constructor().invoke(2);
		Object typed = plain.create(2);
		plain.put().invoke(byHandle, "a", 100_000);
		plain.put(typed, "a", 100_000);
		assertEquals(byHandle, typed);

		DataClassMap annotated = map("annotated");
		Annotations note = Annotations.of(List.of(Annotation.of("note")));
		Object box = new Annotated<>("k", note);
		AnnotatedMap<?, ?> filledByHandle = (AnnotatedMap<?, ?>) annotated.constructor().invoke(1);
		AnnotatedMap<?, ?> filled = (AnnotatedMap<?, ?>) annotated.create(1);
		annotated.put().invoke(filledByHandle, box, "v");
		annotated.put(filled, box, "v");
		assertEquals(filledByHandle, filled);
		assertEquals("v", filled.get("k"));
		assertEquals(note, filled.getAnnotations("k"));
	}

	@Test
	void anUncheckedExceptionFromTheClassPassesThroughAsItself() throws DataBindException {
		DataClassMap dictionary = map("dictionary");

		assertSame(ThrowingHosts.UNCHECKED,
				assertThrows(IllegalStateException.class, () -> dictionary.create(ThrowingHosts.UNCHECKED_SIZE)));
		assertSame(ThrowingHosts.UNCHECKED, assertThrows(IllegalStateException.class,
				() -> dictionary.size(holding("size-unchecked"))));
		assertSame(ThrowingHosts.UNCHECKED, assertThrows(IllegalStateException.class,
				() -> dictionary.iterator(holding("iterator-unchecked"))));
		assertSame(ThrowingHosts.UNCHECKED, assertThrows(IllegalStateException.class,
				() -> dictionary.put(new Dictionary(0), "unchecked", "v")));
	}

	@Test
	void aCheckedExceptionFromTheClassArrivesAsTheCauseOfAnUndeclaredThrowableException()
			throws DataBindException {
		DataClassMap dictionary = map("dictionary");

		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> dictionary.create(ThrowingHosts.CHECKED_SIZE)).getCause());
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> dictionary.size(holding("size-checked"))).getCause());
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> dictionary.iterator(holding("iterator-checked"))).getCause());
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> dictionary.put(new Dictionary(0), "checked", "v")).getCause());
	}

	@Test
	void anArgumentOfTheWrongClassIsAClassCastException() throws DataBindException {
		DataClassMap dictionary = map("dictionary");

		assertThrows(ClassCastException.class, () -> dictionary.size(new HashMap<>()));
		assertThrows(ClassCastException.class, () -> dictionary.iterator(new HashMap<>()));
		assertThrows(ClassCastException.class, () -> dictionary.put(new HashMap<>(), "k", "v"));
		assertThrows(ClassCastException.class, () -> map("annotated").put(new AnnotatedMap<>(), "not a box", "v"));
	}

	private static void assertReadsAsTheHandlesDo(DataClassMap map, Object value) throws Throwable {
		assertEquals((int) map.size().invoke(value), map.size(value));

		List<List<Object>> byHandles = new ArrayList<>();
		Object cursor = map.iterator().invoke(value);
		Object entry;
		while ((entry = map.next().invoke(cursor)) != null) {
			byHandles.add(List.of(map.key().invoke(entry), map.value().invoke(entry)));
		}
		List<List<Object>> typed = new ArrayList<>();
		for (Iterator<Map.Entry<Object, Object>> entries = map.iterator(value); entries.hasNext(); ) {
			Map.Entry<Object, Object> next = entries.next();
			typed.add(List.of(next.getKey(), next.getValue()));
		}
		assertEquals(byHandles, typed);
	}

	private static Dictionary holding(String key) {
		Dictionary dictionary = new Dictionary(0);
		dictionary.put(key, "v");
		return dictionary;
	}

	private DataClassMap map(String component) throws DataBindException {
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(Holder.class);
		return (DataClassMap) holder.fields()[holder.fieldIndex().get(component)].dataClass();
	}
}
