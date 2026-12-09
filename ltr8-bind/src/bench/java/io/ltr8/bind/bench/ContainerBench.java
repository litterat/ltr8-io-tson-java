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
package io.ltr8.bind.bench;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.annotation.AnnotatedMap;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Walking and filling arrays and maps of eight elements through their descriptors: the handles called with
 * {@code invoke}, threading the object {@code iterator} returns, against the plain methods, by index and by
 * iterator. One op is one container walked or filled. The {@code Mixed} benchmarks walk a {@code String[]}, an
 * {@code int[]}, an {@code ArrayList} and a {@code HashSet} per invocation, so their call sites see four shapes, as a
 * writer's do; {@code mapDirect_forEach} is the internal iteration a map offers, for comparison with an iterator.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(2)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
public class ContainerBench {

	private static final int SIZE = 8;

	public record Holder(String[] names, int[] counts, List<String> list, Set<String> set, Map<String, String> map,
			AnnotatedMap<String, String> annotated) {
	}

	private DataClassArray names;
	private DataClassArray counts;
	private DataClassArray list;
	private DataClassArray set;
	private DataClassMap map;
	private DataClassMap annotated;

	private String[] someNames;
	private int[] someCounts;
	private List<String> aList;
	private Set<String> aSet;
	private Map<String, String> aMap;
	private AnnotatedMap<String, String> anAnnotatedMap;

	private DataClassArray[] mixedClasses;
	private Object[] mixedValues;

	@Setup
	public void setup() throws Throwable {
		DataBindContext context = DataBindContext.builder().build();
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(Holder.class);
		names = (DataClassArray) holder.fields()[holder.fieldIndex().get("names")].dataClass();
		counts = (DataClassArray) holder.fields()[holder.fieldIndex().get("counts")].dataClass();
		list = (DataClassArray) holder.fields()[holder.fieldIndex().get("list")].dataClass();
		set = (DataClassArray) holder.fields()[holder.fieldIndex().get("set")].dataClass();
		map = (DataClassMap) holder.fields()[holder.fieldIndex().get("map")].dataClass();
		annotated = (DataClassMap) holder.fields()[holder.fieldIndex().get("annotated")].dataClass();

		someNames = new String[SIZE];
		someCounts = new int[SIZE];
		aList = new ArrayList<>();
		aSet = new HashSet<>();
		aMap = new HashMap<>();
		anAnnotatedMap = new AnnotatedMap<>();
		for (int i = 0; i < SIZE; i++) {
			someNames[i] = "n" + i;
			someCounts[i] = 100_000 + i;
			aList.add("l" + i);
			aSet.add("s" + i);
			aMap.put("k" + i, "v" + i);
			anAnnotatedMap.put("k" + i, "v" + i);
		}
		mixedClasses = new DataClassArray[] { names, counts, list, set };
		mixedValues = new Object[] { someNames, someCounts, aList, aSet };
	}

	// ---------------------------------------------------------------- read a String[]

	@Benchmark
	public void arrayRead_handleInvoke(Blackhole bh) throws Throwable {
		readByHandles(names, someNames, bh);
	}

	@Benchmark
	public void arrayRead_typedIndex(Blackhole bh) {
		readByIndex(names, someNames, bh);
	}

	@Benchmark
	public void arrayRead_typedIterator(Blackhole bh) {
		readByIterator(names, someNames, bh);
	}

	// ---------------------------------------------------------------- read an ArrayList

	@Benchmark
	public void listRead_handleInvoke(Blackhole bh) throws Throwable {
		readByHandles(list, aList, bh);
	}

	@Benchmark
	public void listRead_typedIndex(Blackhole bh) {
		readByIndex(list, aList, bh);
	}

	@Benchmark
	public void listRead_typedIterator(Blackhole bh) {
		readByIterator(list, aList, bh);
	}

	// ---------------------------------------------------------------- read a HashSet

	@Benchmark
	public void setRead_handleInvoke(Blackhole bh) throws Throwable {
		readByHandles(set, aSet, bh);
	}

	@Benchmark
	public void setRead_typedIterator(Blackhole bh) {
		readByIterator(set, aSet, bh);
	}

	// ---------------------------------------------------------------- read four kinds at one call site

	@Benchmark
	@OperationsPerInvocation(4)
	public void mixedRead_handleInvoke(Blackhole bh) throws Throwable {
		for (int i = 0; i < mixedClasses.length; i++) {
			readByHandles(mixedClasses[i], mixedValues[i], bh);
		}
	}

	@Benchmark
	@OperationsPerInvocation(4)
	public void mixedRead_typedIndexWhereIndexed(Blackhole bh) {
		for (int i = 0; i < mixedClasses.length; i++) {
			DataClassArray arrayClass = mixedClasses[i];
			Object value = mixedValues[i];
			if (arrayClass.indexed(value)) {
				readByIndex(arrayClass, value, bh);
			} else {
				readByIterator(arrayClass, value, bh);
			}
		}
	}

	@Benchmark
	@OperationsPerInvocation(4)
	public void mixedRead_typedIterator(Blackhole bh) {
		for (int i = 0; i < mixedClasses.length; i++) {
			readByIterator(mixedClasses[i], mixedValues[i], bh);
		}
	}

	// ---------------------------------------------------------------- fill a String[] and an ArrayList

	@Benchmark
	public Object arrayFill_handleInvoke() throws Throwable {
		return fillByHandles(names, someNames);
	}

	@Benchmark
	public Object arrayFill_typed() {
		return fillTyped(names, someNames);
	}

	@Benchmark
	public Object listFill_handleInvoke() throws Throwable {
		return fillByHandles(list, someNames);
	}

	@Benchmark
	public Object listFill_typed() {
		return fillTyped(list, someNames);
	}

	// ---------------------------------------------------------------- read a HashMap and an AnnotatedMap

	@Benchmark
	public void mapRead_handleInvoke(Blackhole bh) throws Throwable {
		readByHandles(map, aMap, bh);
	}

	@Benchmark
	public void mapRead_typed(Blackhole bh) {
		readTyped(map, aMap, bh);
	}

	@Benchmark
	public void mapDirect_forEach(Blackhole bh) {
		aMap.forEach((key, value) -> {
			bh.consume(key);
			bh.consume(value);
		});
	}

	@Benchmark
	public void annotatedMapRead_handleInvoke(Blackhole bh) throws Throwable {
		readByHandles(annotated, anAnnotatedMap, bh);
	}

	@Benchmark
	public void annotatedMapRead_typed(Blackhole bh) {
		readTyped(annotated, anAnnotatedMap, bh);
	}

	// ---------------------------------------------------------------- fill a HashMap

	@Benchmark
	public Object mapFill_handleInvoke() throws Throwable {
		Object filled = map.constructor().invoke(SIZE);
		for (int i = 0; i < SIZE; i++) {
			map.put().invoke(filled, someNames[i], someNames[i]);
		}
		return filled;
	}

	@Benchmark
	public Object mapFill_typed() {
		Object filled = map.create(SIZE);
		for (int i = 0; i < SIZE; i++) {
			map.put(filled, someNames[i], someNames[i]);
		}
		return filled;
	}

	private static void readByHandles(DataClassArray arrayClass, Object value, Blackhole bh) throws Throwable {
		int size = (int) arrayClass.size().invoke(value);
		Object iterator = arrayClass.iterator().invoke(value);
		for (int i = 0; i < size; i++) {
			bh.consume(arrayClass.get().invoke(value, iterator));
		}
	}

	private static void readByIndex(DataClassArray arrayClass, Object value, Blackhole bh) {
		for (int i = 0, size = arrayClass.size(value); i < size; i++) {
			bh.consume(arrayClass.get(value, i));
		}
	}

	private static void readByIterator(DataClassArray arrayClass, Object value, Blackhole bh) {
		for (Iterator<Object> elements = arrayClass.iterator(value); elements.hasNext(); ) {
			bh.consume(elements.next());
		}
	}

	private static Object fillByHandles(DataClassArray arrayClass, String[] elements) throws Throwable {
		Object filled = arrayClass.constructor().invoke(elements.length);
		Object iterator = arrayClass.iterator().invoke(filled);
		for (String element : elements) {
			arrayClass.put().invoke(filled, iterator, element);
		}
		return filled;
	}

	private static Object fillTyped(DataClassArray arrayClass, String[] elements) {
		Object filled = arrayClass.create(elements.length);
		for (int i = 0; i < elements.length; i++) {
			arrayClass.put(filled, i, elements[i]);
		}
		return filled;
	}

	private static void readByHandles(DataClassMap mapClass, Object value, Blackhole bh) throws Throwable {
		Object iterator = mapClass.iterator().invoke(value);
		Object entry;
		while ((entry = mapClass.next().invoke(iterator)) != null) {
			bh.consume(mapClass.key().invoke(entry));
			bh.consume(mapClass.value().invoke(entry));
		}
	}

	private static void readTyped(DataClassMap mapClass, Object value, Blackhole bh) {
		for (Iterator<Map.Entry<Object, Object>> entries = mapClass.iterator(value); entries.hasNext(); ) {
			Map.Entry<Object, Object> entry = entries.next();
			bh.consume(entry.getKey());
			bh.consume(entry.getValue());
		}
	}
}
