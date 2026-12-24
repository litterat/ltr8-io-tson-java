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
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

/**
 * The typed reads and writes a format offers over one source, at most one of each per type, bound to a target type on
 * request.
 *
 * <p>A binding is an exact match where the type is offered; otherwise the one offered type nearest the target by a
 * lossless widening; otherwise a refusal. Lossless widening is the primitive widenings that lose nothing
 * ({@code byte} to {@code short} to {@code int} to {@code long}, {@code char} to {@code int}, {@code int} and
 * {@code float} to {@code double}), a primitive to its own box, and a reference type to a supertype, each after the
 * one before. Nothing narrows, nothing unboxes, and two equally near candidates are a refusal, never a pick.
 *
 * <pre>{@code
 * ScalarOffer<String> offer = ScalarOffer.builder(String.class)
 *         .readsInt(Integer::parseInt)
 *         .readsLong(Long::parseLong)
 *         .reads(BigInteger.class, BigInteger::new)
 *         .build();
 * MethodHandle read = offer.reader(long.class);   // (String)long, Long::parseLong
 * MethodHandle wide = offer.reader(Number.class); // refused: long and BigInteger tie
 * }</pre>
 *
 * <p>Immutable, and safe to share between threads.
 *
 * @param <S> the source the format reads from and writes to
 */
public final class ScalarOffer<S> {

	private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();

	private final Class<S> source;
	private final Map<Class<?>, MethodHandle> readers;
	private final Map<Class<?>, MethodHandle> writers;

	private ScalarOffer(Class<S> source, Map<Class<?>, MethodHandle> readers, Map<Class<?>, MethodHandle> writers) {
		this.source = source;
		this.readers = Collections.unmodifiableMap(new LinkedHashMap<>(readers));
		this.writers = Collections.unmodifiableMap(new LinkedHashMap<>(writers));
	}

	/**
	 * A builder of the offer over {@code source}.
	 *
	 * @param source the source's class, a reference type
	 * @throws IllegalArgumentException where {@code source} is a primitive type
	 */
	public static <S> Builder<S> builder(Class<S> source) {
		Objects.requireNonNull(source, "source");
		if (source.isPrimitive()) {
			throw new IllegalArgumentException(String.format("A source is a reference type, not %s", source));
		}
		return new Builder<>(source);
	}

	public Class<S> source() {
		return source;
	}

	/**
	 * A read of the source as {@code target}: the offered reader of {@code target}, or else of the one offered type
	 * nearest below it.
	 *
	 * @param target the type the caller needs, primitive or reference
	 * @return a handle of type exactly {@code (S)target}
	 * @throws ScalarBindException where no offered reader reaches {@code target}, or two or more nearest ones tie
	 */
	public MethodHandle reader(Class<?> target) throws ScalarBindException {
		Objects.requireNonNull(target, "target");
		Class<?> chosen = nearest(readers, target, "reader", "reaches", "reads", Widening::reaches);
		return Widening.returning(readers.get(chosen), target);
	}

	/**
	 * A write of {@code type} as the source: the offered writer of {@code type}, or else of the one offered type
	 * nearest above it.
	 *
	 * @param type the type the caller holds, primitive or reference
	 * @return a handle of type exactly {@code (type)S}
	 * @throws ScalarBindException where no offered writer takes {@code type}, or two or more nearest ones tie
	 */
	public MethodHandle writer(Class<?> type) throws ScalarBindException {
		Objects.requireNonNull(type, "type");
		Class<?> chosen = nearest(writers, type, "writer", "takes", "writes", (offered, from) ->
				Widening.reaches(from, offered));
		return Widening.taking(writers.get(chosen), type);
	}

	/**
	 * The one candidate, an offered type that {@code covers} {@code wanted}, that covers no other candidate: on the
	 * read side the greatest offered type below the target, on the write side the least above it. An offered
	 * {@code wanted} is always that one, since the order is antisymmetric, so exact needs no case of its own.
	 */
	private static Class<?> nearest(Map<Class<?>, MethodHandle> offered, Class<?> wanted, String kind, String verb,
			String offers, BiPredicate<Class<?>, Class<?>> covers) throws ScalarBindException {
		List<Class<?>> candidates = offered.keySet().stream().filter(type -> covers.test(type, wanted)).toList();
		List<Class<?>> nearest = candidates.stream()
				.filter(type -> candidates.stream().noneMatch(other -> other != type && covers.test(type, other)))
				.toList();
		if (nearest.size() == 1) {
			return nearest.getFirst();
		}
		String offeredTypes = offered.isEmpty() ? "nothing" : names(List.copyOf(offered.keySet()));
		if (nearest.isEmpty()) {
			throw new ScalarBindException(String.format("No %s %s %s: the format %s %s", kind, verb,
					wanted.getTypeName(), offers, offeredTypes));
		}
		throw new ScalarBindException(String.format("The %ss of %s tie for %s: the format %s %s", kind,
				names(nearest), wanted.getTypeName(), offers, offeredTypes));
	}

	private static String names(List<Class<?>> types) {
		return types.stream().map(Class::getTypeName).collect(Collectors.joining(", "));
	}

	/**
	 * The reads and writes of one offer. Each type takes at most one reader and one writer.
	 *
	 * @param <S> the source
	 */
	public static final class Builder<S> {

		private final Class<S> source;
		private final Map<Class<?>, MethodHandle> readers = new LinkedHashMap<>();
		private final Map<Class<?>, MethodHandle> writers = new LinkedHashMap<>();

		private Builder(Class<S> source) {
			this.source = source;
		}

		public Builder<S> readsBoolean(BooleanReader<S> reader) {
			return read(boolean.class, boolean.class, BooleanReader.class, reader);
		}

		public Builder<S> readsByte(ByteReader<S> reader) {
			return read(byte.class, byte.class, ByteReader.class, reader);
		}

		public Builder<S> readsChar(CharReader<S> reader) {
			return read(char.class, char.class, CharReader.class, reader);
		}

		public Builder<S> readsShort(ShortReader<S> reader) {
			return read(short.class, short.class, ShortReader.class, reader);
		}

		public Builder<S> readsInt(IntReader<S> reader) {
			return read(int.class, int.class, IntReader.class, reader);
		}

		public Builder<S> readsLong(LongReader<S> reader) {
			return read(long.class, long.class, LongReader.class, reader);
		}

		public Builder<S> readsFloat(FloatReader<S> reader) {
			return read(float.class, float.class, FloatReader.class, reader);
		}

		public Builder<S> readsDouble(DoubleReader<S> reader) {
			return read(double.class, double.class, DoubleReader.class, reader);
		}

		/**
		 * Offers a read of the source as the reference type {@code type}.
		 *
		 * @param type the type read, a reference type
		 * @param reader the read; what it answers is cast to {@code type}
		 * @return this builder
		 * @throws IllegalArgumentException where {@code type} is primitive, whose read is its own method here, or
		 *                                  {@code type} already has a reader
		 */
		public <T> Builder<S> reads(Class<T> type, ObjectReader<S, ? extends T> reader) {
			return read(reference(type), Object.class, ObjectReader.class, reader);
		}

		public Builder<S> writesBoolean(BooleanWriter<S> writer) {
			return write(boolean.class, boolean.class, BooleanWriter.class, writer);
		}

		public Builder<S> writesByte(ByteWriter<S> writer) {
			return write(byte.class, byte.class, ByteWriter.class, writer);
		}

		public Builder<S> writesChar(CharWriter<S> writer) {
			return write(char.class, char.class, CharWriter.class, writer);
		}

		public Builder<S> writesShort(ShortWriter<S> writer) {
			return write(short.class, short.class, ShortWriter.class, writer);
		}

		public Builder<S> writesInt(IntWriter<S> writer) {
			return write(int.class, int.class, IntWriter.class, writer);
		}

		public Builder<S> writesLong(LongWriter<S> writer) {
			return write(long.class, long.class, LongWriter.class, writer);
		}

		public Builder<S> writesFloat(FloatWriter<S> writer) {
			return write(float.class, float.class, FloatWriter.class, writer);
		}

		public Builder<S> writesDouble(DoubleWriter<S> writer) {
			return write(double.class, double.class, DoubleWriter.class, writer);
		}

		/**
		 * Offers a write of the reference type {@code type} as the source.
		 *
		 * @param type the type written, a reference type
		 * @param writer the write
		 * @return this builder
		 * @throws IllegalArgumentException where {@code type} is primitive, whose write is its own method here, or
		 *                                  {@code type} already has a writer
		 */
		public <T> Builder<S> writes(Class<T> type, ObjectWriter<S, ? super T> writer) {
			return write(reference(type), Object.class, ObjectWriter.class, writer);
		}

		public ScalarOffer<S> build() {
			return new ScalarOffer<>(source, readers, writers);
		}

		/** Each primitive type has its own reader and writer, so a reference offer of one would be a second. */
		private static Class<?> reference(Class<?> type) {
			Objects.requireNonNull(type, "type");
			if (type.isPrimitive()) {
				throw new IllegalArgumentException(String.format(
						"%s is a primitive type, offered by its own method, not as a reference type", type));
			}
			return type;
		}

		/** {@code erased} is the type the interface method returns once erased, which {@code type} is cast from. */
		private Builder<S> read(Class<?> type, Class<?> erased, Class<?> face, ScalarReader<S> reader) {
			MethodHandle method = virtual(face, "read", MethodType.methodType(erased, Object.class));
			return offer(readers, "reader", type, bind(method, reader).asType(MethodType.methodType(type, source)));
		}

		private Builder<S> write(Class<?> type, Class<?> erased, Class<?> face, ScalarWriter<S> writer) {
			MethodHandle method = virtual(face, "write", MethodType.methodType(Object.class, erased));
			return offer(writers, "writer", type, bind(method, writer).asType(MethodType.methodType(source, type)));
		}

		private Builder<S> offer(Map<Class<?>, MethodHandle> offers, String kind, Class<?> type, MethodHandle handle) {
			if (offers.putIfAbsent(type, handle) != null) {
				throw new IllegalArgumentException(String.format("%s already has a %s", type.getTypeName(), kind));
			}
			return this;
		}

		private static MethodHandle bind(MethodHandle method, Object instance) {
			return method.bindTo(Objects.requireNonNull(instance, "a reader or writer"));
		}

		private static MethodHandle virtual(Class<?> face, String name, MethodType type) {
			try {
				return LOOKUP.findVirtual(face, name, type);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(String.format("%s has no %s%s", face.getName(), name, type), e);
			}
		}
	}
}
