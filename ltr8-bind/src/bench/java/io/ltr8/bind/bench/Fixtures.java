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

import org.openjdk.jmh.infra.Blackhole;

/**
 * Eight record classes of four components each, primitives and a {@code String} in a different order in each, and
 * the code a person would write by hand to read and to build each: the direct baseline the descriptors are measured
 * against.
 */
public final class Fixtures {

	private Fixtures() {
	}

	public record R0(int a, long b, double c, String d) {
	}

	public record R1(long a, int b, boolean c, String d) {
	}

	public record R2(double a, String b, int c, long d) {
	}

	public record R3(String a, boolean b, double c, int d) {
	}

	public record R4(int a, int b, long c, double d) {
	}

	public record R5(boolean a, long b, String c, double d) {
	}

	public record R6(String a, int b, double c, boolean d) {
	}

	public record R7(long a, double b, int c, String d) {
	}

	static final Class<?>[] CLASSES = { R0.class, R1.class, R2.class, R3.class, R4.class, R5.class, R6.class,
			R7.class };

	/** Reads every component as an {@code Object}, as a walker over the descriptors does. */
	static void read(int i, Object o, Blackhole bh) {
		switch (i) {
			case 0 -> {
				R0 r = (R0) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			case 1 -> {
				R1 r = (R1) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			case 2 -> {
				R2 r = (R2) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			case 3 -> {
				R3 r = (R3) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			case 4 -> {
				R4 r = (R4) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			case 5 -> {
				R5 r = (R5) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			case 6 -> {
				R6 r = (R6) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			case 7 -> {
				R7 r = (R7) o;
				bh.consume((Object) r.a());
				bh.consume((Object) r.b());
				bh.consume((Object) r.c());
				bh.consume((Object) r.d());
			}
			default -> throw new IllegalArgumentException("no fixture " + i);
		}
	}

	/** Builds an instance from the values a reader fills, one per component, a primitive's boxed. */
	static Object build(int i, Object[] v) {
		return switch (i) {
			case 0 -> new R0((int) v[0], (long) v[1], (double) v[2], (String) v[3]);
			case 1 -> new R1((long) v[0], (int) v[1], (boolean) v[2], (String) v[3]);
			case 2 -> new R2((double) v[0], (String) v[1], (int) v[2], (long) v[3]);
			case 3 -> new R3((String) v[0], (boolean) v[1], (double) v[2], (int) v[3]);
			case 4 -> new R4((int) v[0], (int) v[1], (long) v[2], (double) v[3]);
			case 5 -> new R5((boolean) v[0], (long) v[1], (String) v[2], (double) v[3]);
			case 6 -> new R6((String) v[0], (int) v[1], (double) v[2], (boolean) v[3]);
			case 7 -> new R7((long) v[0], (double) v[1], (int) v[2], (String) v[3]);
			default -> throw new IllegalArgumentException("no fixture " + i);
		};
	}

	/** A value of {@code type} outside the {@code Integer} and {@code Long} caches, so a box read back allocates. */
	static Object sample(Class<?> type, int seed) {
		if (type == int.class) {
			return 100_000 + seed;
		}
		if (type == long.class) {
			return 10_000_000_000L + seed;
		}
		if (type == double.class) {
			return 1.5 + seed;
		}
		if (type == boolean.class) {
			return (seed & 1) == 0;
		}
		if (type == String.class) {
			return "s" + seed;
		}
		throw new IllegalArgumentException(type.toString());
	}
}
