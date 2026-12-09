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
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassElement;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassTuple;
import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Transparent;
import io.ltr8.bind.annotation.Tuple;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.ltr8.test.bind.Allocations.perRun;
import static io.ltr8.test.bind.Allocations.sink;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What a call through a descriptor's plain methods allocates. The mechanism allocates nothing of its own: a read
 * of a reference or through a primitive getter, a set, an element read by index and a fill allocate nothing; a
 * primitive returned as {@code Object} allocates its box; a collection's or a map's iterator allocates what that
 * class's own iterator allocates; and a build allocates what the same build written directly allocates. An iterator
 * over a Java array is one object, which reading it by index avoids.
 *
 * <p>Each figure that is not zero is compared with the same work written directly, measured the same way, so no
 * assumption about object layout enters a test.
 */
class TypedCallAllocationTest {

	public record Point(int x, long y, double z, boolean flag, String name) {
	}

	@Record
	public static class Counter {

		private int count;
		private String label;

		public int getCount() {
			return count;
		}

		public void setCount(int count) {
			this.count = count;
		}

		public String getLabel() {
			return label;
		}

		public void setLabel(String label) {
			this.label = label;
		}
	}

	@Tuple
	public record Pair(int left, String right) {
	}

	@Transparent
	public record Name(String value) {
	}

	public record Holder(String[] names, int[] counts, List<String> list, Set<String> set, Map<String, String> map,
			AnnotatedMap<String, String> annotated, Annotated<String> label, Name name) {
	}

	/** The shape of the iterator over a Java array: the array, its length, the element getter and a position. */
	record ArrayIteratorShape(Object array, int length, Object element, int next) {
	}

	@BeforeAll
	static void measurable() {
		assumeTrue(Allocations.supported(), "this JVM does not count a thread's allocated bytes");
	}

	private DataClassRecord point;
	private DataClassRecord counter;
	private DataClassTuple pair;
	private DataClassRecord holder;

	// Values outside the Integer and Long caches, held in fields so no box is folded to a constant.
	private int bigInt = 100_000;
	private long bigLong = 10_000_000_000L;
	private double aDouble = 1.5;
	private final Point aPoint = new Point(100_000, 10_000_000_000L, 1.5, true, "p");
	private final Object[] pointValues = { 100_000, 10_000_000_000L, 1.5, true, "p" };

	@BeforeEach
	void describe() throws DataBindException {
		DataBindContext context = DataBindContext.builder().build();
		point = (DataClassRecord) context.getDescriptor(Point.class);
		counter = (DataClassRecord) context.getDescriptor(Counter.class);
		pair = (DataClassTuple) context.getDescriptor(Pair.class);
		holder = (DataClassRecord) context.getDescriptor(Holder.class);
	}

	@Test
	void readingAReferenceFieldOrAPrimitiveThroughItsGetterAllocatesNothing() {
		DataClassField x = field(point, "x");
		DataClassField y = field(point, "y");
		DataClassField z = field(point, "z");
		DataClassField flag = field(point, "flag");
		DataClassField name = field(point, "name");

		assertAll(
				() -> assertEquals(0, perRun(() -> sink = name.get(aPoint)), "get"),
				() -> assertEquals(0, perRun(() -> sink = name.isPresent(aPoint) ? aPoint : null), "isPresent"),
				() -> assertEquals(0, perRun(() -> bigInt = x.getInt(aPoint)), "getInt"),
				() -> assertEquals(0, perRun(() -> bigLong = y.getLong(aPoint)), "getLong"),
				() -> assertEquals(0, perRun(() -> aDouble = z.getDouble(aPoint)), "getDouble"),
				() -> assertEquals(0, perRun(() -> sink = flag.getBoolean(aPoint) ? aPoint : null), "getBoolean"));
	}

	@Test
	void readingAPrimitiveFieldAsAnObjectAllocatesExactlyItsBox() {
		DataClassField x = field(point, "x");
		DataClassField y = field(point, "y");
		DataClassField z = field(point, "z");

		assertAll(
				() -> assertTrue(perRun(() -> sink = Integer.valueOf(bigInt)) > 0, "an Integer box is counted"),
				() -> assertEquals(perRun(() -> sink = Integer.valueOf(bigInt)), perRun(() -> sink = x.get(aPoint)),
						"int"),
				() -> assertEquals(perRun(() -> sink = Long.valueOf(bigLong)), perRun(() -> sink = y.get(aPoint)),
						"long"),
				() -> assertEquals(perRun(() -> sink = Double.valueOf(aDouble)), perRun(() -> sink = z.get(aPoint)),
						"double"));
	}

	@Test
	void settingAFieldAllocatesNothing() {
		Counter target = new Counter();
		DataClassField count = field(counter, "count");
		DataClassField label = field(counter, "label");
		Object boxed = 100_000;

		assertAll(
				() -> assertEquals(0, perRun(() -> label.set(target, "c")), "a reference"),
				() -> assertEquals(0, perRun(() -> count.set(target, boxed)), "a primitive, given its box"));
	}

	@Test
	void readingATupleElementABoxOrThroughABridgeToItsDataAllocatesNothing() {
		DataClassElement right = pair.elements()[1];
		Pair aPair = new Pair(1, "r");
		DataClassAnnotated label = (DataClassAnnotated) component("label");
		Object box = new Annotated<>("v", Annotations.of(List.of(Annotation.of("note"))));
		DataClassBridge name = component("name").bridge().orElseThrow();
		Name aName = new Name("n");

		assertAll(
				() -> assertEquals(0, perRun(() -> sink = right.get(aPair)), "element get"),
				() -> assertEquals(0, perRun(() -> sink = label.value(box)), "annotated value"),
				() -> assertEquals(0, perRun(() -> sink = label.annotations(box)), "annotated annotations"),
				() -> assertEquals(0, perRun(() -> sink = name.toData(aName)), "bridge toData"));
	}

	@Test
	void readingAnArrayBySizeAndIndexAllocatesNothingSaveAPrimitiveElementsBox() {
		DataClassArray names = (DataClassArray) component("names");
		DataClassArray counts = (DataClassArray) component("counts");
		DataClassArray list = (DataClassArray) component("list");
		String[] someNames = { "a", "b", "c" };
		int[] someCounts = { 100_000, 100_001 };
		List<String> aList = new ArrayList<>(List.of("a", "b", "c"));

		assertAll(
				() -> assertEquals(0, perRun(() -> bigInt = names.size(someNames)), "Java array size"),
				() -> assertEquals(0, perRun(() -> sink = names.get(someNames, 1)), "Java array get"),
				() -> assertEquals(0, perRun(() -> sink = names.indexed(someNames) ? someNames : null), "indexed"),
				() -> assertEquals(0, perRun(() -> bigInt = list.size(aList)), "list size"),
				() -> assertEquals(0, perRun(() -> sink = list.get(aList, 1)), "list get"),
				() -> assertEquals(0, perRun(() -> sink = list.indexed(aList) ? aList : null), "list indexed"),
				() -> assertEquals(perRun(() -> sink = Integer.valueOf(someCounts[1])),
						perRun(() -> sink = counts.get(someCounts, 1)), "a primitive element, its box"));
	}

	@Test
	void fillingAnArrayAllocatesNothing() {
		DataClassArray names = (DataClassArray) component("names");
		DataClassArray counts = (DataClassArray) component("counts");
		DataClassArray set = (DataClassArray) component("set");
		String[] someNames = new String[3];
		int[] someCounts = new int[3];
		Set<String> aSet = new HashSet<>(Set.of("a"));
		Object boxed = 100_000;

		assertAll(
				() -> assertEquals(0, perRun(() -> names.put(someNames, 1, "b")), "Java array put"),
				() -> assertEquals(0, perRun(() -> counts.put(someCounts, 1, boxed)), "primitive array put"),
				// An element the set holds already, so the set itself stores nothing new.
				() -> assertEquals(0, perRun(() -> set.put(aSet, 0, "a")), "collection put"));
	}

	@Test
	void readingAndFillingAMapAllocatesNothingOfItsOwn() {
		DataClassMap map = (DataClassMap) component("map");
		Map<String, String> aMap = new HashMap<>(Map.of("k", "v"));

		assertAll(
				() -> assertEquals(0, perRun(() -> bigInt = map.size(aMap)), "size"),
				// A key the map holds already, so the map itself stores nothing new.
				() -> assertEquals(0, perRun(() -> map.put(aMap, "k", "w")), "put"));
	}

	@Test
	void anIteratorOverAJavaArrayAllocatesOnlyItselfWhereReadingByIndexAllocatesNothing() {
		DataClassArray names = (DataClassArray) component("names");
		String[] someNames = { "a", "b", "c" };
		long shape = perRun(() -> sink = new ArrayIteratorShape(someNames, 3, names, 0));

		assertAll(
				() -> assertTrue(shape > 0, "an object of the iterator's shape is counted"),
				() -> assertEquals(shape, perRun(() -> sink = names.iterator(someNames)), "the iterator"),
				() -> assertEquals(0, perRun(() -> {
					for (int i = 0, size = names.size(someNames); i < size; i++) {
						sink = names.get(someNames, i);
					}
				}), "a walk by index"));
	}

	@Test
	void aCollectionsOrAMapsIteratorAllocatesWhatItsOwnIteratorAllocates() {
		DataClassArray list = (DataClassArray) component("list");
		DataClassArray set = (DataClassArray) component("set");
		DataClassMap map = (DataClassMap) component("map");
		DataClassMap annotated = (DataClassMap) component("annotated");
		List<String> aList = new ArrayList<>(List.of("a", "b"));
		Set<String> aSet = new HashSet<>(Set.of("a", "b"));
		Map<String, String> aMap = new HashMap<>(Map.of("k", "v"));
		AnnotatedMap<String, String> anAnnotatedMap = new AnnotatedMap<>();
		anAnnotatedMap.put("k", "v", Annotations.of(List.of(Annotation.of("note"))));

		assertAll(
				() -> assertEquals(perRun(() -> sink = aList.iterator()), perRun(() -> sink = list.iterator(aList)),
						"list"),
				() -> assertEquals(perRun(() -> sink = aSet.iterator()), perRun(() -> sink = set.iterator(aSet)),
						"set"),
				() -> assertEquals(perRun(() -> sink = aMap.entrySet().iterator()),
						perRun(() -> sink = map.iterator(aMap)), "map"),
				() -> assertEquals(perRun(() -> sink = anAnnotatedMap.annotatedEntrySet().iterator()),
						perRun(() -> sink = annotated.iterator(anAnnotatedMap)), "annotated map"));
	}

	@Test
	void aBuildAllocatesWhatTheSameBuildWrittenDirectlyAllocates() {
		DataClassArray names = (DataClassArray) component("names");
		DataClassArray list = (DataClassArray) component("list");
		DataClassMap map = (DataClassMap) component("map");
		DataClassAnnotated label = (DataClassAnnotated) component("label");
		DataClassBridge name = component("name").bridge().orElseThrow();
		Annotations note = Annotations.of(List.of(Annotation.of("note")));
		Object[] pairValues = { 100_000, "r" };

		assertAll(
				() -> assertEquals(perRun(() -> sink = new Point((int) pointValues[0], (long) pointValues[1],
						(double) pointValues[2], (boolean) pointValues[3], (String) pointValues[4])),
						perRun(() -> sink = point.construct(pointValues)), "a record"),
				() -> assertEquals(perRun(() -> sink = new Counter()), perRun(() -> sink = counter.create()),
						"an empty instance"),
				() -> assertEquals(perRun(() -> sink = new Pair((int) pairValues[0], (String) pairValues[1])),
						perRun(() -> sink = pair.construct(pairValues)), "a tuple"),
				() -> assertEquals(perRun(() -> sink = new String[4]), perRun(() -> sink = names.create(4)),
						"a Java array"),
				() -> assertEquals(perRun(() -> sink = new ArrayList<>(4)), perRun(() -> sink = list.create(4)),
						"a list"),
				() -> assertEquals(perRun(() -> sink = new HashMap<>(4)), perRun(() -> sink = map.create(4)),
						"a map"),
				() -> assertEquals(perRun(() -> sink = new Annotated<>("v", note)),
						perRun(() -> sink = label.construct("v", note)), "a box"),
				() -> assertEquals(perRun(() -> sink = new Name("n")), perRun(() -> sink = name.toObject("n")),
						"through a bridge"));
	}

	private DataClass component(String name) {
		return field(holder, name).dataClass();
	}

	private static DataClassField field(DataClassRecord record, String name) {
		return record.fields()[record.fieldIndex().get(name)];
	}
}
