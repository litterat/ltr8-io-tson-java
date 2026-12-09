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
import java.lang.invoke.MethodType;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Supplier;
import io.ltr8.bind.internal.Memoized;

/**
 *
 * Represents a Map data class -- a keyed collection, distinct from {@link DataClassArray}'s
 * sequential one. This provides an interface made up of MethodHandles to interact with the map
 * implementation, following the same shape as {@link DataClassArray} but with a key/value pair per
 * entry instead of a single element.
 * <p>
 * Reading the entries, through the map's own entry iterator:
 * <pre>{@code
 * DataClassMap mapClass = (DataClassMap) dataClass;
 *
 * Iterator<Map.Entry<Object, Object>> entries = mapClass.iterator(mapData);
 * while (entries.hasNext()) {
 *     Map.Entry<Object, Object> entry = entries.next();
 *     Object k = entry.getKey();
 *     Object v = entry.getValue();
 *     ...
 * }
 * }</pre>
 * <p>
 * Filling one:
 * <pre>{@code
 * Object mapData = mapClass.create(size);
 * for (each source entry) {
 *     mapClass.put(mapData, key, value);
 * }
 * }</pre>
 * <p>
 * The handles stay for a caller composing handles. Iterating through them is a two-stage
 * {@code next(iter):entry} (advance once, or {@code null} once exhausted) followed by
 * {@code key(entry):key}/{@code value(entry):value}, since an entry's two values come from one step. Their
 * signatures are:
 * <ul>
 * <li>constructor( int size ):Map;
 * <li>size( Map ):int;
 * <li>iterator( Map ):Iterator;
 * <li>next( Iterator ):Entry (or null once exhausted);
 * <li>key( Entry ):key;
 * <li>value( Entry ):value;
 * <li>put( Map, key, value ):void;
 * </ul>
 * <p>
 * {@link #ordered()} says whether the map {@code constructor} builds keeps its entries in the order they were
 * {@code put} -- insertion order, which is the order a document writes them in. It never means ordered by key:
 * a {@code SortedMap} re-sorts what it is given, so it is not ordered in this sense.
 *
 */
public class DataClassMap extends DataClass {

	// data class for the map's key type.
	/**
	 * Kept memoised rather than resolved, because a cyclic type graph has one edge that cannot be resolved
	 * while the descriptor it points back to is still being built. Known at construction on every other edge,
	 * which is all of them but that one -- see {@code DataBindContext.componentSource}.
	 */
	private final Memoized<DataClass> keyDataClass;



	// data class for the map's value type.
	/**
	 * Kept memoised rather than resolved, because a cyclic type graph has one edge that cannot be resolved
	 * while the descriptor it points back to is still being built. Known at construction on every other edge,
	 * which is all of them but that one -- see {@code DataBindContext.componentSource}.
	 */
	private final Memoized<DataClass> valueDataClass;

	// whether the constructed map keeps insertion order.
	private final boolean ordered;

	// <map> constructor( int size );
	private final MethodHandle constructor;

	// int size( <map> );
	private final MethodHandle size;

	// <iter> iterator( <map> );
	private final MethodHandle iterator;

	// <entry> next( <iter> ); -- null once exhausted.
	private final MethodHandle next;

	// <key> key( <entry> );
	private final MethodHandle key;

	// <value> value( <entry> );
	private final MethodHandle value;

	// void put( <map>, <key>, <value> );
	private final MethodHandle put;

	// The handles above adapted once, for the plain methods: (int)Object, (Object)int, (Object)Iterator and
	// (Object, Object, Object)void.
	private final MethodHandle createCall;
	private final MethodHandle sizeCall;
	private final MethodHandle iteratorCall;
	private final MethodHandle putCall;


	/** The same, for a component on a cycle in the type graph -- see {@code DataBindContext.componentSource}. */
	public DataClassMap(Class<?> targetType, Supplier<DataClass> keyDataClass,
			Supplier<DataClass> valueDataClass, boolean ordered, MethodHandle constructor, MethodHandle size,
			MethodHandle iterator, MethodHandle next, MethodHandle key, MethodHandle value, MethodHandle put) {
		this(targetType, Memoized.deferred(keyDataClass), Memoized.deferred(valueDataClass), ordered, constructor,
				size, iterator, next, key, value, put);
	}

	public DataClassMap(Class<?> targetType, DataClass keyDataClass, DataClass valueDataClass, boolean ordered,
			MethodHandle constructor, MethodHandle size, MethodHandle iterator, MethodHandle next,
			MethodHandle key, MethodHandle value, MethodHandle put) {
		this(targetType, Memoized.of(keyDataClass), Memoized.of(valueDataClass), ordered, constructor, size,
				iterator, next, key, value, put);
	}

	private DataClassMap(Class<?> targetType, Memoized<DataClass> keyDataClass, Memoized<DataClass> valueDataClass,
			boolean ordered, MethodHandle constructor, MethodHandle size, MethodHandle iterator, MethodHandle next,
			MethodHandle key, MethodHandle value, MethodHandle put) {
		super(targetType);

		this.keyDataClass = keyDataClass;
		this.valueDataClass = valueDataClass;
		this.ordered = ordered;
		this.constructor = constructor;
		this.size = size;
		this.iterator = iterator;
		this.next = next;
		this.key = key;
		this.value = value;
		this.put = put;

		this.createCall = Calls.adapt(constructor, MethodType.methodType(Object.class, int.class));
		this.sizeCall = Calls.adapt(size, MethodType.methodType(int.class, Object.class));
		this.iteratorCall = Calls.adapt(iterator, MethodType.methodType(Iterator.class, Object.class));
		this.putCall = Calls.adapt(put, MethodType.methodType(void.class, Object.class, Object.class, Object.class));
	}


	/**
	 * @return The DataClass type for the map's keys.
	 */
	public DataClass keyDataClass() {
		return keyDataClass.get();
	}

	/**
	 * @return The DataClass type for the map's values.
	 */
	public DataClass valueDataClass() {
		return valueDataClass.get();
	}

	/**
	 * @return whether the map {@link #constructor()} builds keeps its entries in insertion order -- the order
	 *         they were {@code put}, never an order by key.
	 */
	public boolean ordered() {
		return ordered;
	}

	/**
	 * @return A MethodHandle that creates the map. constructor(int size):type;
	 */
	public MethodHandle constructor() {
		return constructor;
	}

	/**
	 * @return a MethodHandle that returns the number of entries in the map. size( map ):int;
	 */
	public MethodHandle size() {
		return size;
	}

	/**
	 * @return a MethodHandle that returns an entry iterator to be used with next(). iterator( map
	 *         ):iter;
	 */
	public MethodHandle iterator() {
		return iterator;
	}

	/**
	 * @return a MethodHandle that advances the iterator and returns the next entry, or {@code null}
	 *         once exhausted. next( iter ):entry;
	 */
	public MethodHandle next() {
		return next;
	}

	/**
	 * @return a MethodHandle for extracting an entry's key. key( entry ):key;
	 */
	public MethodHandle key() {
		return key;
	}

	/**
	 * @return a MethodHandle for extracting an entry's value. value( entry ):value;
	 */
	public MethodHandle value() {
		return value;
	}

	/**
	 * @return a MethodHandle for adding an entry to the map. put( map, key, value ):void;
	 */
	public MethodHandle put() {
		return put;
	}

	/**
	 * A new, empty map, through {@link #constructor()}, for {@link #put(Object, Object, Object)} to fill.
	 *
	 * @param size a capacity hint: the number of entries to come
	 * @return a new instance of the map class, or of the class built for it where it is an interface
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
	 * The number of entries in {@code map}, through {@link #size()}.
	 *
	 * @throws ClassCastException           where {@code map} is not an instance of the map class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	public int size(Object map) {
		try {
			return (int) sizeCall.invokeExact(map);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * The entries of {@code map}, through {@link #iterator()}: the map's own entry iterator, whose entries' keys
	 * are instances of {@link #keyDataClass()}'s class -- the box, for a map keeping its keys' annotations -- and
	 * whose values are instances of {@link #valueDataClass()}'s.
	 *
	 * @throws ClassCastException           where {@code map} is not an instance of the map class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	@SuppressWarnings("unchecked")
	public Iterator<Map.Entry<Object, Object>> iterator(Object map) {
		try {
			return (Iterator<Map.Entry<Object, Object>>) iteratorCall.invokeExact(map);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * Adds the entry {@code key} to {@code value} to {@code map}, through {@link #put()}.
	 *
	 * @param map   a map {@link #create(int)} returned
	 * @param key   an instance of {@link #keyDataClass()}'s class -- the box, for a map keeping its keys'
	 *              annotations
	 * @param value an instance of {@link #valueDataClass()}'s class
	 * @throws ClassCastException           where an argument is of the wrong class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw; an unchecked one passes
	 *                                      through as itself
	 */
	public void put(Object map, Object key, Object value) {
		try {
			putCall.invokeExact(map, key, value);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	@Override
	public String toString() {
		return "DataClassMap [ typeClass=" + typeClass().getName() + ", keyDataClass="
				+ shown(keyDataClass) + ", valueDataClass=" + shown(valueDataClass)
				+ ", ordered=" + ordered + "]";
	}

}
