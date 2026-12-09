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
import java.util.Optional;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * A DataClassRecord provides a descriptor for record data classes projected/embedded pair for use
 * in serialization libraries.
 */
public class DataClassRecord extends DataClass {

	private final boolean isMutable;

	// Empty constructor/acquirer for data object mutable objects.
	private final MethodHandle creator;

	// Constructor for the data object.
	private final MethodHandle constructor;

	// The fields that are on the wire -- every component except those the class marked @Unbound, which
	// belong to the class and never appear in a document or in written output.
	private final DataClassField[] fields;

	// The one field (if any) whose declared type is Annotations -- see annotationsCarrier().
	private final DataClassField annotationsCarrier;

	// Wire name -> index into fields(), the carrier excluded -- see fieldIndex().
	private final Map<String, Integer> fieldIndex;

	// The handles above adapted once, for the plain methods: (Object[])Object, and ()Object or null.
	private final MethodHandle constructCall;
	private final MethodHandle createCall;

	public DataClassRecord( Class<?> targetType, DataClassBridge bridge, boolean isMutable, MethodHandle creator, MethodHandle constructor,  DataClassField[] fields) {
		this(targetType, bridge, isMutable, creator, constructor, fields, null);
	}

	public DataClassRecord(Class<?> targetType, DataClassBridge bridge, boolean isMutable, MethodHandle creator,
			MethodHandle constructor, DataClassField[] fields, DataClassField annotationsCarrier) {
		super(targetType, bridge);
		this.fields = fields;
		this.isMutable = isMutable;
		this.creator = creator;
		this.constructor = constructor;
		this.annotationsCarrier = annotationsCarrier;
		this.fieldIndex = indexByName(fields, annotationsCarrier);
		this.constructCall = Calls.adapt(constructor, MethodType.methodType(Object.class, Object[].class));
		this.createCall = Calls.adapt(creator, MethodType.methodType(Object.class));
	}

	private static Map<String, Integer> indexByName(DataClassField[] fields, DataClassField carrier) {
		Map<String, Integer> index = new HashMap<>(fields.length);
		for (int i = 0; i < fields.length; i++) {
			if (fields[i] != carrier) {
				index.put(fields[i].name(), i);
			}
		}
		return Collections.unmodifiableMap(index);
	}

	public boolean isMutable() {
		return isMutable;
	}

	/**
	 * @return a MethodHandle that builds an empty instance through the class's public no-argument constructor,
	 *         creator():T, or {@code null} where it has none
	 */
	public MethodHandle creator() {
		return creator;
	}

	/**
	 * An empty instance, through {@link #creator()}: the class's public no-argument constructor, its fields left
	 * as that constructor leaves them.
	 *
	 * @return a new instance of {@link #dataClass()}
	 * @throws IllegalStateException where the class has no public no-argument constructor
	 * @throws UndeclaredThrowableException  carrying a checked throwable the constructor threw; an unchecked one
	 *                                       passes through as itself
	 */
	public Object create() {
		if (createCall == null) {
			throw new IllegalStateException(dataClass().getName() + " has no public no-argument constructor");
		}
		try {
			return (Object) createCall.invokeExact();
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * @return A MethodHandle that has the signature T constructor(Object[] values).
	 */
	public MethodHandle constructor() {
		return constructor;
	}

	/**
	 * An instance built from {@code values} through {@link #constructor()}: its constructor given the values it
	 * takes, then the setter of each other field.
	 *
	 * @param values one value per entry of {@link #fields()}, at the same index, a primitive's boxed; {@code null}
	 *               where a field is absent
	 * @return a new instance of {@link #dataClass()}
	 * @throws ClassCastException           where a value is not of its field's class
	 * @throws UndeclaredThrowableException carrying a checked throwable the class threw, or the
	 *                                      {@link DataBindException} a union field refuses a value of no member's
	 *                                      class with; an unchecked one passes through as itself
	 */
	public Object construct(Object[] values) {
		try {
			return (Object) constructCall.invokeExact(values);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * @return The list of fields and their types returned by the embed function.
	 */
	public DataClassField[] fields() {
		return fields;
	}

	/**
	 * Each wire field name to its index in {@link #fields()}, with {@link #annotationsCarrier()} left out --
	 * it is matched against nothing on the wire.
	 *
	 * <p><b>Here rather than in the reader that wants it</b>, because it is a function of this descriptor and
	 * of nothing a document carries: a reader building it per value builds the same map for every record it
	 * reads. A descriptor is resolved once per class per {@code DataBindContext} and this is final, so every
	 * reader over that context shares one map with no memo to make safe under concurrent reads.
	 *
	 * <p>Unmodifiable, and empty for a class whose only component is the carrier.
	 */
	public Map<String, Integer> fieldIndex() {
		return fieldIndex;
	}


	/**
	 * The field, if any, that receives the annotations written on this value rather than being bound
	 * from an authored field -- the one component whose declared type is {@code io.ltr8.bind.annotation.Annotations}
	 * (at most one; a second is an analysis error). Absent for the overwhelming majority of classes.
	 *
	 * <p>It appears in {@link #fields()} too, because it still occupies a constructor slot that has to be
	 * filled. <b>Every caller iterating {@code fields()} must exclude it</b>: it is not matched by name against
	 * anything on the wire, and its {@code dataClass()} is {@code null} because there is no authored value to
	 * resolve a descriptor for. Asking the record which field it is beats asking each field whether it is the
	 * one -- the answer is settled once, during analysis, and a reader needs it before it starts matching
	 * rather than while walking.
	 *
	 * @return the carrier field, or empty when this class opted out by simply not declaring one
	 */
	public Optional<DataClassField> annotationsCarrier() {
		return Optional.ofNullable(annotationsCarrier);
	}

	@Override
	public String toString() {
		return "DataClassRecord [ typeClass=" + typeClass().getName() + ", fields=" + Arrays.toString(fields) + "]";
	}

}
