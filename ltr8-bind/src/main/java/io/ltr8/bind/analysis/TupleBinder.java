package io.ltr8.bind.analysis;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassElement;
import io.ltr8.bind.DataClassTuple;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.RecordComponent;
import java.util.function.Supplier;

/**
 * Resolves an {@code @Tuple}-annotated genuine Java {@code record} into a {@link DataClassTuple}.
 * Deliberately narrower than {@link RecordBinder}: no setters, no {@code Optional}
 * unwrapping, no bridges, no unions -- a record used as a tuple always has exactly its canonical
 * constructor and its {@link RecordComponent}s, so there's nothing here that {@link
 * RecordComponentFinder}'s fuller {@code ComponentInfo}/{@code DataClassField} machinery would add
 * beyond what {@code Class#getRecordComponents()} already gives directly.
 */
public class TupleBinder {

	public TupleBinder() {

	}

	public DataClassTuple resolveTuple(DataBindContext context, ClassSignals signals) throws DataBindException {
		Class<?> targetClass = signals.type();
		RecordComponent[] components = targetClass.getRecordComponents();

		DataClassElement[] elements = new DataClassElement[components.length];
		for (int i = 0; i < components.length; i++) {
			RecordComponent component = components[i];
			Supplier<DataClass> elementDataClass =
					context.componentSource(component.getType(), component.getGenericType());
			MethodHandle accessor = Members.virtual(targetClass, component.getAccessor());
			elements[i] = new DataClassElement(i, elementDataClass, accessor);
		}

		MethodHandle constructor = Members.constructor(targetClass, RecordConstructors.canonical(targetClass))
				.asSpreader(Object[].class, components.length);
		return new DataClassTuple(targetClass, constructor, elements);
	}

}
