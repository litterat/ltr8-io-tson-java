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
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.test.data.ThrowingHosts;
import io.ltr8.test.data.ThrowingHosts.Boxes;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * An annotated box's plain methods return what the handles beside them return. {@link Annotated} throws nothing of
 * its own, so the throwable rule is shown over a descriptor built by hand on members that do.
 */
class DataClassAnnotatedCallsTest {

	public record Holder(Annotated<String> label) {
	}

	private static final Annotations NOTE = Annotations.of(List.of(Annotation.of("note", "n")));

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void constructValueAndAnnotationsReturnWhatTheHandlesReturn() throws Throwable {
		DataClassAnnotated box = annotated();

		Object byHandle = box.constructor().invoke("v", NOTE);
		Object typed = box.construct("v", NOTE);
		assertEquals(byHandle, typed);
		assertEquals(box.value().invoke(byHandle), box.value(typed));
		assertEquals(box.annotations().invoke(byHandle), box.annotations(typed));

		Annotated<?> built = assertInstanceOf(Annotated.class, typed);
		assertEquals("v", built.value());
		assertSame(NOTE, box.annotations(built));
		assertEquals(Annotations.empty(), box.annotations(box.construct("v", null)));
	}

	@Test
	void anUncheckedExceptionFromTheClassPassesThroughAsItself() throws Exception {
		DataClassAnnotated box = throwing();

		assertSame(ThrowingHosts.UNCHECKED,
				assertThrows(IllegalStateException.class, () -> box.construct("unchecked", NOTE)));
		assertSame(ThrowingHosts.UNCHECKED, assertThrows(IllegalStateException.class,
				() -> box.value(Annotated.of("value-unchecked"))));
		assertSame(ThrowingHosts.UNCHECKED, assertThrows(IllegalStateException.class,
				() -> box.annotations(Annotated.of("annotations-unchecked"))));
	}

	@Test
	void aCheckedExceptionFromTheClassArrivesAsTheCauseOfAnUndeclaredThrowableException() throws Exception {
		DataClassAnnotated box = throwing();

		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> box.construct("checked", NOTE)).getCause());
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> box.value(Annotated.of("value-checked"))).getCause());
		assertSame(ThrowingHosts.CHECKED, assertThrows(UndeclaredThrowableException.class,
				() -> box.annotations(Annotated.of("annotations-checked"))).getCause());
	}

	@Test
	void anArgumentOfTheWrongClassIsAClassCastException() throws DataBindException {
		DataClassAnnotated box = annotated();

		assertThrows(ClassCastException.class, () -> box.value("not a box"));
		assertThrows(ClassCastException.class, () -> box.annotations("not a box"));
	}

	private DataClassAnnotated annotated() throws DataBindException {
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(Holder.class);
		return (DataClassAnnotated) holder.fields()[0].dataClass();
	}

	private DataClassAnnotated throwing() throws Exception {
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		return new DataClassAnnotated(Annotated.class, annotated().valueClass(),
				lookup.findStatic(Boxes.class, "box",
						MethodType.methodType(Annotated.class, Object.class, Annotations.class)),
				lookup.findStatic(Boxes.class, "value", MethodType.methodType(Object.class, Annotated.class)),
				lookup.findStatic(Boxes.class, "annotations",
						MethodType.methodType(Annotations.class, Annotated.class)));
	}
}
