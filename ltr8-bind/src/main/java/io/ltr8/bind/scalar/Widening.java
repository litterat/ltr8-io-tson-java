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
package io.ltr8.bind.scalar;

import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The lossless-widening order over Java types: {@code A} reaches {@code B} where a value of {@code A} becomes one of
 * {@code B} by primitive widenings that lose nothing, then at most one boxing, then reference widening. Unboxing is
 * never a step, so no reference type reaches a primitive one.
 *
 * <p>{@code MethodHandle.asType} also performs the widenings this order excludes, so the order alone decides a pair,
 * and {@code asType} only carries out a pair the order has approved.
 */
final class Widening {

	/**
	 * Each primitive type's lossless widenings, transitively and nearest first. Built from the direct steps rather than
	 * JLS 5.1.2's table: {@code int} to {@code float}, and {@code long} to {@code float} or {@code double}, are
	 * widenings there that round, and are not steps here.
	 */
	private static final Map<Class<?>, List<Class<?>>> WIDER = closure(Map.of(
			boolean.class, List.of(),
			byte.class, List.of(short.class),
			short.class, List.of(int.class),
			char.class, List.of(int.class),
			int.class, List.of(long.class, double.class),
			long.class, List.of(),
			float.class, List.of(double.class),
			double.class, List.of()));

	private static final Map<Class<?>, Class<?>> BOX = Map.of(
			boolean.class, Boolean.class,
			byte.class, Byte.class,
			short.class, Short.class,
			char.class, Character.class,
			int.class, Integer.class,
			long.class, Long.class,
			float.class, Float.class,
			double.class, Double.class);

	private Widening() {
	}

	static boolean reaches(Class<?> from, Class<?> to) {
		if (from == to) {
			return true;
		}
		if (!from.isPrimitive()) {
			return !to.isPrimitive() && to.isAssignableFrom(from);
		}
		if (to.isPrimitive()) {
			return WIDER.get(from).contains(to);
		}
		return boxedThrough(from, to) != null;
	}

	/** {@code handle} answering {@code to}, where its return type reaches {@code to}. */
	static MethodHandle returning(MethodHandle handle, Class<?> to) {
		Class<?> from = handle.type().returnType();
		if (from.isPrimitive() && !to.isPrimitive()) {
			handle = handle.asType(handle.type().changeReturnType(boxedThrough(from, to)));
		}
		return handle.asType(handle.type().changeReturnType(to));
	}

	/** {@code handle} taking {@code from} as its one parameter, where {@code from} reaches its parameter type. */
	static MethodHandle taking(MethodHandle handle, Class<?> from) {
		Class<?> to = handle.type().parameterType(0);
		if (from.isPrimitive() && !to.isPrimitive()) {
			handle = handle.asType(handle.type().changeParameterType(0, boxedThrough(from, to)));
		}
		return handle.asType(handle.type().changeParameterType(0, from));
	}

	/**
	 * The nearest primitive type {@code from} widens to whose box reaches the reference type {@code to}, or
	 * {@code null} where none does. {@code asType} boxes a primitive only to its own box, so a path such as
	 * {@code int} to {@code Long} widens to {@code long} first.
	 */
	private static Class<?> boxedThrough(Class<?> from, Class<?> to) {
		if (to.isAssignableFrom(BOX.get(from))) {
			return from;
		}
		for (Class<?> wider : WIDER.get(from)) {
			if (to.isAssignableFrom(BOX.get(wider))) {
				return wider;
			}
		}
		return null;
	}

	private static Map<Class<?>, List<Class<?>>> closure(Map<Class<?>, List<Class<?>>> steps) {
		Map<Class<?>, List<Class<?>>> closed = new HashMap<>();
		for (Class<?> start : steps.keySet()) {
			List<Class<?>> reached = new ArrayList<>(steps.get(start));
			for (int i = 0; i < reached.size(); i++) {
				for (Class<?> next : steps.get(reached.get(i))) {
					if (!reached.contains(next)) {
						reached.add(next);
					}
				}
			}
			closed.put(start, List.copyOf(reached));
		}
		return Map.copyOf(closed);
	}
}
