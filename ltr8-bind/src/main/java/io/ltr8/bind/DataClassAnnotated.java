package io.ltr8.bind;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.function.Supplier;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.internal.Memoized;

/**
 * A position declared as {@code io.ltr8.bind.annotation.Annotated<T>} -- the value's own descriptor, plus the
 * knowledge that a reader must wrap what it produces together with the annotations written at that position.
 *
 * <p>Modelled as a {@link DataClass} rather than a flag on {@link DataClassField} so that every position
 * which resolves a descriptor gets it the same way: a record field, an array element, a tuple position and
 * either side of a map entry all ask the context for a descriptor, and all of them find this one. A flag
 * would have had to be added to each of those position models separately.
 *
 * <p>{@link #valueClass()} is the descriptor for {@code T} -- what actually reads and writes the value; this
 * type adds no encoding of its own, since the annotations it carries are not part of the value's own
 * representation but of the framing around it.
 *
 * <p><b>{@link #construct}, {@link #value(Object)} and {@link #annotations(Object)} are the interface</b>, with the
 * handles beside them for a caller composing handles. A reader builds and reads a box through them and never names
 * the carrier class, which is what keeps the serialization layer free of any particular Java representation
 * -- the same air gap every other {@code DataClass} provides.
 */
public final class DataClassAnnotated extends DataClass {

	/**
	 * Kept memoised rather than resolved, because a cyclic type graph has one edge that cannot be resolved
	 * while the descriptor it points back to is still being built. Known at construction on every other edge,
	 * which is all of them but that one -- see {@code DataBindContext.componentSource}.
	 */
	private final Memoized<DataClass> valueClass;



	private final MethodHandle constructor;

	private final MethodHandle value;

	private final MethodHandle annotations;

	// The handles above adapted once, for the plain methods: (Object, Annotations)Object, (Object)Object and
	// (Object)Annotations.
	private final MethodHandle constructCall;
	private final MethodHandle valueCall;
	private final MethodHandle annotationsCall;

	/** The same, for a component on a cycle in the type graph -- see {@code DataBindContext.componentSource}. */
	public DataClassAnnotated(Class<?> targetType, Supplier<DataClass> valueClass, MethodHandle constructor,
			MethodHandle value, MethodHandle annotations) {
		this(targetType, Memoized.deferred(valueClass), constructor, value, annotations);
	}

	public DataClassAnnotated(Class<?> targetType, DataClass valueClass, MethodHandle constructor,
			MethodHandle value, MethodHandle annotations) {
		this(targetType, Memoized.of(valueClass), constructor, value, annotations);
	}

	private DataClassAnnotated(Class<?> targetType, Memoized<DataClass> valueClass, MethodHandle constructor,
			MethodHandle value, MethodHandle annotations) {
		super(targetType, null);
		this.valueClass = valueClass;
		this.constructor = constructor;
		this.value = value;
		this.annotations = annotations;
		this.constructCall = Calls.adapt(constructor,
				MethodType.methodType(Object.class, Object.class, Annotations.class));
		this.valueCall = Calls.adapt(value, MethodType.methodType(Object.class, Object.class));
		this.annotationsCall = Calls.adapt(annotations, MethodType.methodType(Annotations.class, Object.class));
	}

	/** The descriptor for {@code T}, the value inside the box. */
	public DataClass valueClass() {
		return valueClass.get();
	}

	/** {@code box(value, annotations)} -- how a reader builds one without naming the carrier class. */
	public MethodHandle constructor() {
		return constructor;
	}

	/** {@code value(box)} -- the value inside. */
	public MethodHandle value() {
		return value;
	}

	/** {@code annotations(box)} -- the metadata written at the position it came from. */
	public MethodHandle annotations() {
		return annotations;
	}

	/**
	 * A box of {@code value} and {@code annotations}, through {@link #constructor()}.
	 *
	 * @param value       an instance of {@link #valueClass()}'s class, or {@code null}
	 * @param annotations the annotations written at the position; {@code null} is taken as none
	 * @return a new box
	 * @throws UndeclaredThrowableException carrying a checked throwable the box threw; an unchecked one passes
	 *                                      through as itself
	 */
	public Object construct(Object value, Annotations annotations) {
		try {
			return (Object) constructCall.invokeExact(value, annotations);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * The value inside {@code box}, through {@link #value()}.
	 *
	 * @throws ClassCastException           where {@code box} is not a box of this descriptor's class
	 * @throws UndeclaredThrowableException carrying a checked throwable the box threw; an unchecked one passes
	 *                                      through as itself
	 */
	public Object value(Object box) {
		try {
			return (Object) valueCall.invokeExact(box);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	/**
	 * The annotations {@code box} carries, through {@link #annotations()}.
	 *
	 * @throws ClassCastException           where {@code box} is not a box of this descriptor's class
	 * @throws UndeclaredThrowableException carrying a checked throwable the box threw; an unchecked one passes
	 *                                      through as itself
	 */
	public Annotations annotations(Object box) {
		try {
			return (Annotations) annotationsCall.invokeExact(box);
		} catch (Throwable e) {
			throw Calls.unchecked(e);
		}
	}

	@Override
	public String toString() {
		return "DataClassAnnotated [value=" + valueClass + "]";
	}
}
