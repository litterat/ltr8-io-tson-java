/*
 * Copyright (c) 2020-2021, Litterat Pty Ltd. All Rights Reserved.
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
package io.ltr8.bind;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.Optional;
import java.util.function.Supplier;
import io.ltr8.bind.internal.Memoized;

/**
 * 
 * This is analogous to the Java reflection RecordComponent of a Record class but for Data classes.
 * It provides an isPresent method handle, to check if a value is present/non-null. If a value is
 * present the accessor MethodHandle can be called to return the value. The accessor returns the
 * value as primitive or class object. If a method to set the value is present a MethodHandle for
 * setter is available.
 * <p>
 * The field wraps Optional, OptionalInt, OptionalLong, and OptionalDouble so that isPresent will
 * proxy the call through to the Optional object. Calling the accessor will proxy the call to the
 * Optional.get call.
 * <p>
 * If the dataClass type is a Record or Atom then toData and toObject methodhandles should be
 * called. Here's an example from the MapMapper.
 * 
 * <pre>
 * DataClassField field = fields[fieldIndex];
 * 
 * if (field.isPresent(data)) {
 * 	DataClass fieldDataClass = field.dataClass();
 * 	Object fv = toMap(fieldDataClass, field.get(data));
 * 	map.put(field.name(), fv);
 * }
 * </pre>
 */
public class DataClassField {

	// constructor index.
	private final int index;

	// name of the field
	private final String name;

	// type of the field
	private final Class<?> type;

	/**
	 * Kept memoised rather than resolved, because a cyclic type graph has one edge that cannot be resolved
	 * while the descriptor it points back to is still being built. Known at construction on every other edge,
	 * which is all of them but that one -- see {@code DataBindContext.componentSource}.
	 */
	private final Memoized<DataClass> dataClass;



	// Is the field required to be set.
	private final boolean isRequired;

	private final MethodHandle isPresent;

	// accessor read handle. signature: type t = object.getT();
	private final MethodHandle accessor;

	// setter write handle. signature object.setT( type t);
	private final Optional<MethodHandle> setter;

	// The handles above adapted once, for the plain methods: (Object)boolean, (Object)Object, (Object, Object)void.
	private final MethodHandle isPresentCall;
	private final MethodHandle getCall;
	private final MethodHandle setCall;

	// (Object)type where type is primitive, for getInt, getLong, getDouble and getBoolean; null otherwise.
	private final MethodHandle primitiveCall;

	/** The same, for a component on a cycle in the type graph -- see {@link #dataClass}. */
	public DataClassField(int index, String name, Class<?> type, Supplier<DataClass> dataClassSource,
			boolean isRequired, MethodHandle isPresent, MethodHandle readHandle, MethodHandle setter) {
		this(index, name, type, Memoized.deferred(dataClassSource), isRequired, isPresent, readHandle, setter);
	}

	public DataClassField(int index, String name, Class<?> type, DataClass dataClass, boolean isRequired,
			MethodHandle isPresent, MethodHandle readHandle, MethodHandle setter) {
		this(index, name, type, Memoized.of(dataClass), isRequired, isPresent, readHandle, setter);
	}

	private DataClassField(int index, String name, Class<?> type, Memoized<DataClass> dataClass, boolean isRequired,
			MethodHandle isPresent, MethodHandle readHandle, MethodHandle setter) {
		this.index = index;
		this.name = name;
		this.type = type;
		this.dataClass = dataClass;
		this.isRequired = isRequired;
		this.isPresent = isPresent;
		this.accessor = readHandle;
		this.setter = Optional.ofNullable(setter);
		this.isPresentCall = Calls.adapt(isPresent, MethodType.methodType(boolean.class, Object.class));
		this.getCall = Calls.adapt(readHandle, MethodType.methodType(Object.class, Object.class));
		this.setCall = Calls.adapt(setter, MethodType.methodType(void.class, Object.class, Object.class));
		this.primitiveCall = type != null && type.isPrimitive() && type != void.class
				? Calls.adapt(readHandle, MethodType.methodType(type, Object.class)) : null;
	}

	public int index() {
		return index;
	}

	public String name() {
		return name;
	}

	public Class<?> type() {
		return type;
	}

	public DataClass dataClass() {
		return dataClass.get();
	}

	/**
	 * A field is required automatically for primitive classes. For Nullable classes the Field
	 * annotation can be used to set the field to be required. Optional fields are by definition
	 * optional.
	 * 
	 * @return true if field is required to be set with a value.
	 */
	public boolean isRequired() {
		return isRequired;
	}

	/**
	 * Using the same naming as Optional.isPresent, returns a method handle that checks
	 * if the specific field has a non-null value. Will always return true for primitive types.
	 *
	 * @return MethodHandle that has signature, boolean isPresent(Object o);
	 */
	public MethodHandle isPresent() {
		return isPresent;
	}

	/**
	 * Whether {@code record} holds a value for this field, through {@link #isPresent()}: always true for a
	 * primitive.
	 *
	 * @param record an instance of the class this field belongs to
	 * @throws ClassCastException           where {@code record} is not an instance of that class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	public boolean isPresent(Object record) {
		try {
			return (boolean) isPresentCall.invokeExact(record);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	public MethodHandle accessor() {
		return accessor;
	}

	/**
	 * This field's value in {@code record}, through {@link #accessor()}: a primitive comes back boxed, which
	 * {@link #getInt}, {@link #getLong}, {@link #getDouble} and {@link #getBoolean} avoid.
	 *
	 * @param record an instance of the class this field belongs to
	 * @return the value, an instance of {@link #type()} or its box
	 * @throws ClassCastException           where {@code record} is not an instance of that class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw, or the
	 *                                      {@link DataBindException} a union field refuses a value of no member's
	 *                                      class with; an unchecked one passes through as itself
	 */
	public Object get(Object record) {
		try {
			return (Object) getCall.invokeExact(record);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * As {@link #get(Object)}, unboxed, for a field whose {@link #type()} is {@code int}.
	 *
	 * @throws IllegalArgumentException where this field's type is not {@code int}
	 */
	public int getInt(Object record) {
		requirePrimitive(int.class);
		try {
			return (int) primitiveCall.invokeExact(record);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * As {@link #get(Object)}, unboxed, for a field whose {@link #type()} is {@code long}.
	 *
	 * @throws IllegalArgumentException where this field's type is not {@code long}
	 */
	public long getLong(Object record) {
		requirePrimitive(long.class);
		try {
			return (long) primitiveCall.invokeExact(record);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * As {@link #get(Object)}, unboxed, for a field whose {@link #type()} is {@code double}.
	 *
	 * @throws IllegalArgumentException where this field's type is not {@code double}
	 */
	public double getDouble(Object record) {
		requirePrimitive(double.class);
		try {
			return (double) primitiveCall.invokeExact(record);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * As {@link #get(Object)}, unboxed, for a field whose {@link #type()} is {@code boolean}.
	 *
	 * @throws IllegalArgumentException where this field's type is not {@code boolean}
	 */
	public boolean getBoolean(Object record) {
		requirePrimitive(boolean.class);
		try {
			return (boolean) primitiveCall.invokeExact(record);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	private void requirePrimitive(Class<?> primitive) {
		if (type != primitive) {
			throw new IllegalArgumentException(String.format("field '%s' has type %s, not %s", name,
					type.getName(), primitive.getName()));
		}
	}

	public Optional<MethodHandle> setter() {
		return setter;
	}

	/**
	 * Sets this field of {@code record} to {@code value}, through {@link #setter()}.
	 *
	 * @param record an instance of the class this field belongs to
	 * @param value  an instance of {@link #type()}, or its box for a primitive
	 * @throws IllegalStateException         where this field has no setter
	 * @throws ClassCastException            where {@code record} or {@code value} is of the wrong class
	 * @throws UndeclaredThrowableException  carrying a checked throwable the class threw; an unchecked one passes
	 *                                       through as itself
	 */
	public void set(Object record, Object value) {
		if (setCall == null) {
			throw new IllegalStateException("field '" + name + "' has no setter");
		}
		try {
			setCall.invokeExact(record, value);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}


	@Override
	public String toString() {
		return "DataClassField [index=" + index + ", name=" + name + ", type=" + dataClass + ", isRequired="
				+ isRequired + "]";
	}
}
