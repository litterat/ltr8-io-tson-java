/*
 * Copyright (c) 2020, Litterat Pty Ltd. All Rights Reserved.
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
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.lang.invoke.MethodType;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.RandomAccess;
import java.util.function.Supplier;
import io.ltr8.bind.internal.Memoized;

/**
 * Represents an Array data class, implemented by either a Java array or a collection.
 * <p>
 * Reading the elements: {@link #get(Object, int)} where {@link #indexed(Object)} says it is constant time, and
 * otherwise the collection's own {@link #iterator(Object)}. Neither allocates for a Java array or a
 * {@code RandomAccess} list read by index.
 * <pre>{@code
 * DataClassArray arrayClass = (DataClassArray) dataClass;
 * DataClass elementClass = arrayClass.arrayDataClass();
 *
 * int length = arrayClass.size(arrayData);
 * Object[] outputArray = new Object[length];
 * if (arrayClass.indexed(arrayData)) {
 *     for (int x = 0; x < length; x++) {
 *         outputArray[x] = toMap(elementClass, arrayClass.get(arrayData, x));
 *     }
 * } else {
 *     Iterator<Object> elements = arrayClass.iterator(arrayData);
 *     for (int x = 0; x < length; x++) {
 *         outputArray[x] = toMap(elementClass, elements.next());
 *     }
 * }
 * }</pre>
 * <p>
 * Filling one: {@link #create(int)}, then {@link #put(Object, int, Object)} at each index from 0 up.
 * <pre>{@code
 * Object arrayData = arrayClass.create(inputArray.length);
 * for (int x = 0; x < inputArray.length; x++) {
 *     arrayClass.put(arrayData, x, toObject(elementClass, inputArray[x]));
 * }
 * }</pre>
 *
 * The handles stay for a caller composing handles; their signatures are:
 * <ul>
 * <li>constructor( int size ):Array;
 * <li>size( Array ):int;
 * <li>iterator( Array ):Iterator;
 * <li>put( Array, Iterator, Value ):void;
 * <li>get( Array, Iterator ):value;
 * </ul>
 * where the iterator is the object {@code iterator} returned for that array, threaded back into each call.
 */
public class DataClassArray extends DataClass {

	// data class.
	/**
	 * Kept memoised rather than resolved, because a cyclic type graph has one edge that cannot be resolved
	 * while the descriptor it points back to is still being built. Known at construction on every other edge,
	 * which is all of them but that one -- see {@code DataBindContext.componentSource}.
	 */
	private final Memoized<DataClass> arrayDataClass;



	// <array> constructor( int size );
	private final MethodHandle constructor;

	// int size( <array> );
	private final MethodHandle size;

	// <iter> iterator( <array> );
	private final MethodHandle iterator;

	// void put( <array>, <iter>, <value> );
	private final MethodHandle put;

	// <value> get( <array>, <iter> );
	private final MethodHandle get;

	// The plain methods' handles, adapted once: (int)Object, (Object)int, (Object, int)Object, (Object, int, Object)void,
	// and (Object)Iterator for a collection -- a Java array is iterated by ArrayIterator, over elementCall.
	private final MethodHandle createCall;
	private final MethodHandle sizeCall;
	private final MethodHandle elementCall;
	private final MethodHandle putCall;
	private final MethodHandle iteratorCall;

	/** The same, for an element type on a cycle in the type graph -- see {@link #arrayDataClass}. */
	public DataClassArray(Class<?> targetType, Supplier<DataClass> arrayDataClassSource,
			MethodHandle constructor, MethodHandle size, MethodHandle iterator, MethodHandle get, MethodHandle put)
			throws NoSuchMethodException, IllegalAccessException {
		this(targetType, Memoized.deferred(arrayDataClassSource), constructor, size, iterator, get, put);
	}

	public DataClassArray(Class<?> targetType, DataClass arrayDataClass,
			MethodHandle constructor, MethodHandle size, MethodHandle iterator, MethodHandle get, MethodHandle put)
			throws NoSuchMethodException, IllegalAccessException {
		this(targetType, Memoized.of(arrayDataClass), constructor, size, iterator, get, put);
	}

	private DataClassArray(Class<?> targetType, Memoized<DataClass> arrayDataClass,
			MethodHandle constructor, MethodHandle size, MethodHandle iterator, MethodHandle get, MethodHandle put)
			throws NoSuchMethodException, IllegalAccessException {
		super(targetType);

		this.arrayDataClass = arrayDataClass;
		this.constructor = constructor;
		this.iterator = iterator;
		this.size = size;
		this.get = get;
		this.put = put;

		this.createCall = Calls.adapt(constructor, MethodType.methodType(Object.class, int.class));
		this.sizeCall = Calls.adapt(size, MethodType.methodType(int.class, Object.class));
		// The iterator the get and put handles take is state of the handles' own; the plain methods reach an element
		// by its index, a Java array's own or a list's, and append to any other collection, so they need none.
		Lookup lookup = MethodHandles.publicLookup();
		if (targetType.isArray()) {
			this.elementCall = MethodHandles.arrayElementGetter(targetType)
					.asType(MethodType.methodType(Object.class, Object.class, int.class));
			this.putCall = MethodHandles.arrayElementSetter(targetType)
					.asType(MethodType.methodType(void.class, Object.class, int.class, Object.class));
			this.iteratorCall = null;
		} else {
			this.elementCall = lookup.findVirtual(List.class, "get", MethodType.methodType(Object.class, int.class))
					.asType(MethodType.methodType(Object.class, Object.class, int.class));
			this.putCall = MethodHandles.dropArguments(lookup.findVirtual(Collection.class, "add",
					MethodType.methodType(boolean.class, Object.class)), 1, int.class)
					.asType(MethodType.methodType(void.class, Object.class, int.class, Object.class));
			this.iteratorCall = Calls.adapt(iterator, MethodType.methodType(Iterator.class, Object.class));
		}
	}

	/**
	 * @return A MethodHandle that creates the array. constructor(int size):type;
	 */
	public MethodHandle constructor() {
		return constructor;
	}

	/**
	 * @return The DataClass type for the array.
	 */
	public DataClass arrayDataClass() {
		return arrayDataClass.get();
	}

	/**
	 * 
	 * @return a MethodHandle that returns the size of the array. size( array ):int;
	 */
	public MethodHandle size() {
		return this.size;
	}

	/**
	 * @return a MethodHandle that returns an iterator to be used with put/get MethodHandles. iterator(
	 *         array ):iter;
	 */
	public MethodHandle iterator() {
		return this.iterator;
	}

	/**
	 * @return a MethodHandle for adding values to the array. put( array, iter, value ):void;
	 */
	public MethodHandle put() {
		return this.put;
	}

	/**
	 * @return a MethodHandle for getting values from the array. get( array, iter ):value;
	 */
	public MethodHandle get() {
		return this.get;
	}

	/**
	 * A new, empty array, through {@link #constructor()}, for {@link #put(Object, int, Object)} to fill.
	 *
	 * @param size the number of elements: a Java array's length, and a collection's capacity hint
	 * @return a new instance of the array class, or of the class built for it where it is an interface
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	public Object create(int size) {
		try {
			return (Object) createCall.invokeExact(size);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * The number of elements in {@code array}, through {@link #size()}.
	 *
	 * @throws ClassCastException           where {@code array} is not an instance of the array class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	public int size(Object array) {
		try {
			return (int) sizeCall.invokeExact(array);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * Whether {@link #get(Object, int)} reaches an element of {@code array} in constant time: a Java array, or a
	 * {@code List} that is {@code RandomAccess}. Asked of the instance, since a {@code List} position may hold
	 * either kind of list.
	 */
	public boolean indexed(Object array) {
		return typeClass().isArray() || array instanceof List<?> && array instanceof RandomAccess;
	}

	/**
	 * The element of {@code array} at {@code index}: a Java array's own, or a {@code List}'s {@code get}, which is
	 * constant time only where {@link #indexed(Object)} says so.
	 *
	 * @param array an instance of the array class: a Java array, or a {@code List}
	 * @return the element, a primitive's boxed
	 * @throws ClassCastException             where {@code array} is neither an instance of the Java array class nor
	 *                                        a {@code List}
	 * @throws IndexOutOfBoundsException      where {@code index} is outside the array
	 * @throws UndeclaredThrowableException   carrying a checked throwable the class threw; an unchecked one passes
	 *                                        through as itself
	 */
	public Object get(Object array, int index) {
		try {
			return (Object) elementCall.invokeExact(array, index);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * The elements of {@code array}, in order: a collection's own iterator, and for a Java array an iterator
	 * over its elements, a new object for each call where {@link #get(Object, int)} allocates nothing.
	 *
	 * @throws ClassCastException           where {@code array} is not an instance of the array class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	@SuppressWarnings("unchecked")
	public Iterator<Object> iterator(Object array) {
		if (iteratorCall == null) {
			return new ArrayIterator(array, size(array), elementCall);
		}
		try {
			return (Iterator<Object>) iteratorCall.invokeExact(array);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * Sets the element at {@code index} of an array {@link #create(int)} built: a Java array's own slot, and for a
	 * collection, which has no slot to set, an append. Called at each index from 0 up, once each, both build the
	 * same sequence.
	 *
	 * @param array   an array {@link #create(int)} returned
	 * @param element an instance of the element class, a primitive's boxed
	 * @throws ClassCastException           where {@code array} or {@code element} is of the wrong class
	 * @throws IndexOutOfBoundsException    where {@code index} is outside a Java array
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	public void put(Object array, int index, Object element) {
		try {
			putCall.invokeExact(array, index, element);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/** A Java array's elements, read through its element getter as {@link #get(Object, int)} reads them. */
	private static final class ArrayIterator implements Iterator<Object> {

		private final Object array;
		private final int length;
		private final MethodHandle element;
		private int next;

		ArrayIterator(Object array, int length, MethodHandle element) {
			this.array = array;
			this.length = length;
			this.element = element;
		}

		@Override
		public boolean hasNext() {
			return next < length;
		}

		@Override
		public Object next() {
			if (next >= length) {
				throw new NoSuchElementException();
			}
			try {
				return (Object) element.invokeExact(array, next++);
			} catch (Throwable e) {
				throw Calls.unchecked(e);
			}
		}
	}

	@Override
	public String toString() {
		return "DataClassArray [ typeClass=" + typeClass().getName() + ", arrayDataClass="
				+ shown(arrayDataClass) + "]";
	}

}
