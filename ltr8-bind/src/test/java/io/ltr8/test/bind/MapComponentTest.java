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

import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.MapComponents.AnnotatedKeys;
import io.ltr8.test.data.MapComponents.AnnotatedRecordKeys;
import io.ltr8.test.data.MapComponents.Point;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An {@link AnnotatedMap} component is a map whose key is a boxed position: its key's descriptor is an
 * {@link Annotated} box around the key's own, its entries are iterated with each key boxed with its annotations, and
 * a put takes a key so boxed apart. It keeps the order it is filled in.
 */
class MapComponentTest {

	private static final Annotations DOCUMENTED = Annotations.of(List.of(Annotation.of("doc", "last")));

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void anAnnotatedMapsKeyIsABoxAroundTheKeysOwnDescriptor() throws DataBindException {
		DataClassMap counts = map(AnnotatedKeys.class);
		DataClassMap labels = map(AnnotatedRecordKeys.class);
		assertAll(
				() -> assertEquals(AnnotatedMap.class, counts.typeClass()),
				() -> assertTrue(counts.ordered()),
				() -> assertSame(context.getDescriptor(String.class),
						assertInstanceOf(DataClassAnnotated.class, counts.keyDataClass()).valueClass()),
				() -> assertSame(context.getDescriptor(Integer.class), counts.valueDataClass()),
				() -> assertSame(context.getDescriptor(Point.class),
						assertInstanceOf(DataClassAnnotated.class, labels.keyDataClass()).valueClass()));
	}

	@Test
	void eachEntryIsIteratedWithItsKeyBoxedWithItsAnnotations() throws Throwable {
		AnnotatedMap<String, Integer> filled = new AnnotatedMap<>();
		filled.put("z", 1, DOCUMENTED);
		filled.put("a", 2);
		DataClassMap counts = map(AnnotatedKeys.class);
		DataClassAnnotated key = (DataClassAnnotated) counts.keyDataClass();

		List<Object> keys = new ArrayList<>();
		List<Annotations> annotations = new ArrayList<>();
		List<Object> values = new ArrayList<>();
		Object iterator = counts.iterator().invoke(filled);
		Object entry;
		while ((entry = counts.next().invoke(iterator)) != null) {
			Object box = counts.key().invoke(entry);
			keys.add(key.value().invoke(box));
			annotations.add((Annotations) key.annotations().invoke(box));
			values.add(counts.value().invoke(entry));
		}
		assertAll(
				() -> assertEquals(List.of("z", "a"), keys),
				() -> assertEquals(List.of(DOCUMENTED, Annotations.empty()), annotations),
				() -> assertEquals(List.of(1, 2), values));
	}

	@Test
	void aPutTakesABoxedKeyApartKeepingItsAnnotationsAndTheOrder() throws Throwable {
		DataClassMap counts = map(AnnotatedKeys.class);
		DataClassAnnotated key = (DataClassAnnotated) counts.keyDataClass();

		Object built = counts.constructor().invoke(2);
		counts.put().invoke(built, key.constructor().invoke("z", DOCUMENTED), 1);
		counts.put().invoke(built, key.constructor().invoke("a", Annotations.empty()), 2);

		AnnotatedMap<?, ?> read = assertInstanceOf(AnnotatedMap.class, built);
		assertAll(
				() -> assertEquals(List.of("z", "a"), List.copyOf(read.keySet())),
				() -> assertEquals(2, read.get("a")),
				() -> assertEquals(DOCUMENTED, read.getAnnotations("z")),
				() -> assertTrue(read.getAnnotations("a").isEmpty()),
				() -> assertEquals(List.of("z"), List.copyOf(read.annotatedKeys())),
				() -> assertEquals(2, (int) counts.size().invoke(built)));
	}

	private DataClassMap map(Class<?> holder) throws DataBindException {
		return (DataClassMap) ((DataClassRecord) context.getDescriptor(holder)).fields()[0].dataClass();
	}
}
