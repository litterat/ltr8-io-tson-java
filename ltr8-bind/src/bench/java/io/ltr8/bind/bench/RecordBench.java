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
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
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

import java.lang.reflect.RecordComponent;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Reading and building a record through its descriptor: the handle called with {@code invoke}, the plain method,
 * and code written by hand. One op is one record: all four components read as {@code Object}, or one instance built
 * from a prepared values array. The {@code Mega} benchmarks walk all eight classes per invocation, so their call
 * sites see eight shapes, and divide by eight, so their figures compare with the {@code Mono} ones over one class.
 * The {@code Primitive} benchmarks read each component through its primitive getter where it has one.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(2)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
public class RecordBench {

	// Fixtures.CLASSES.length, written out because @OperationsPerInvocation takes a constant.
	private static final int N = 8;

	private static final int REFERENCE = 0;
	private static final int INT = 1;
	private static final int LONG = 2;
	private static final int DOUBLE = 3;
	private static final int BOOLEAN = 4;

	private DataClassRecord[] descriptors;
	private Object[] instances;
	private Object[][] values;
	private int[][] kinds;

	private DataClassRecord monoDescriptor;
	private Object monoInstance;
	private Object[] monoValues;
	private int[] monoKinds;

	@Setup
	public void setup() throws Throwable {
		if (Fixtures.CLASSES.length != N) {
			throw new IllegalStateException("N is not the number of fixture classes");
		}
		DataBindContext context = DataBindContext.builder().build();
		descriptors = new DataClassRecord[N];
		instances = new Object[N];
		values = new Object[N][];
		kinds = new int[N][];
		for (int i = 0; i < N; i++) {
			Class<?> type = Fixtures.CLASSES[i];
			DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(type);
			RecordComponent[] components = type.getRecordComponents();
			DataClassField[] fields = descriptor.fields();
			Object[] v = new Object[fields.length];
			int[] k = new int[fields.length];
			for (int c = 0; c < components.length; c++) {
				v[c] = Fixtures.sample(components[c].getType(), i * 10 + c);
				k[c] = kind(fields[c].type());
			}
			descriptors[i] = descriptor;
			values[i] = v;
			kinds[i] = k;
			instances[i] = descriptor.construct(v);
			if (!instances[i].equals(Fixtures.build(i, v)) || !instances[i].equals(descriptor.constructor().invoke(v))) {
				throw new IllegalStateException(type + " builds differently through its descriptor");
			}
			for (int c = 0; c < fields.length; c++) {
				if (!Objects.equals(v[c], fields[c].get(instances[i]))) {
					throw new IllegalStateException(type + " reads differently through its descriptor");
				}
			}
		}
		monoDescriptor = descriptors[0];
		monoInstance = instances[0];
		monoValues = values[0];
		monoKinds = kinds[0];
	}

	private static int kind(Class<?> type) {
		if (type == int.class) {
			return INT;
		}
		if (type == long.class) {
			return LONG;
		}
		if (type == double.class) {
			return DOUBLE;
		}
		return type == boolean.class ? BOOLEAN : REFERENCE;
	}

	// ---------------------------------------------------------------- read, one class

	@Benchmark
	public void readMono_handleInvoke(Blackhole bh) throws Throwable {
		for (DataClassField field : monoDescriptor.fields()) {
			bh.consume(field.accessor().invoke(monoInstance));
		}
	}

	@Benchmark
	public void readMono_typed(Blackhole bh) {
		for (DataClassField field : monoDescriptor.fields()) {
			bh.consume(field.get(monoInstance));
		}
	}

	@Benchmark
	public void readMono_direct(Blackhole bh) {
		Fixtures.read(0, monoInstance, bh);
	}

	@Benchmark
	public void readMonoPrimitive_typed(Blackhole bh) {
		readPrimitives(monoDescriptor.fields(), monoKinds, monoInstance, bh);
	}

	// ---------------------------------------------------------------- read, eight classes

	@Benchmark
	@OperationsPerInvocation(N)
	public void readMega_handleInvoke(Blackhole bh) throws Throwable {
		for (int i = 0; i < N; i++) {
			Object instance = instances[i];
			for (DataClassField field : descriptors[i].fields()) {
				bh.consume(field.accessor().invoke(instance));
			}
		}
	}

	@Benchmark
	@OperationsPerInvocation(N)
	public void readMega_typed(Blackhole bh) {
		for (int i = 0; i < N; i++) {
			Object instance = instances[i];
			for (DataClassField field : descriptors[i].fields()) {
				bh.consume(field.get(instance));
			}
		}
	}

	@Benchmark
	@OperationsPerInvocation(N)
	public void readMega_direct(Blackhole bh) {
		for (int i = 0; i < N; i++) {
			Fixtures.read(i, instances[i], bh);
		}
	}

	@Benchmark
	@OperationsPerInvocation(N)
	public void readMegaPrimitive_typed(Blackhole bh) {
		for (int i = 0; i < N; i++) {
			readPrimitives(descriptors[i].fields(), kinds[i], instances[i], bh);
		}
	}

	private static void readPrimitives(DataClassField[] fields, int[] kinds, Object instance, Blackhole bh) {
		for (int c = 0; c < fields.length; c++) {
			DataClassField field = fields[c];
			switch (kinds[c]) {
				case INT -> bh.consume(field.getInt(instance));
				case LONG -> bh.consume(field.getLong(instance));
				case DOUBLE -> bh.consume(field.getDouble(instance));
				case BOOLEAN -> bh.consume(field.getBoolean(instance));
				default -> bh.consume(field.get(instance));
			}
		}
	}

	// ---------------------------------------------------------------- build, one class

	@Benchmark
	public Object buildMono_handleInvoke() throws Throwable {
		return monoDescriptor.constructor().invoke(monoValues);
	}

	@Benchmark
	public Object buildMono_typed() {
		return monoDescriptor.construct(monoValues);
	}

	@Benchmark
	public Object buildMono_direct() {
		return Fixtures.build(0, monoValues);
	}

	// ---------------------------------------------------------------- build, eight classes

	@Benchmark
	@OperationsPerInvocation(N)
	public void buildMega_handleInvoke(Blackhole bh) throws Throwable {
		for (int i = 0; i < N; i++) {
			bh.consume(descriptors[i].constructor().invoke(values[i]));
		}
	}

	@Benchmark
	@OperationsPerInvocation(N)
	public void buildMega_typed(Blackhole bh) {
		for (int i = 0; i < N; i++) {
			bh.consume(descriptors[i].construct(values[i]));
		}
	}

	@Benchmark
	@OperationsPerInvocation(N)
	public void buildMega_direct(Blackhole bh) {
		for (int i = 0; i < N; i++) {
			bh.consume(Fixtures.build(i, values[i]));
		}
	}
}
