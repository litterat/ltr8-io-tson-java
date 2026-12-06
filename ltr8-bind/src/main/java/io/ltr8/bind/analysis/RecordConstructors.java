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
package io.ltr8.bind.analysis;

import io.ltr8.bind.annotation.Profile;
import io.ltr8.bind.annotation.Record;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The constructor a record class is built through, chosen by the context's {@link Profile} and the class's
 * {@link Record}, and failing both, a lone constructor or a Java record's canonical one.
 *
 * <p><b>The candidates are the public constructors and a Java record's canonical one, whatever its access.</b> A
 * canonical constructor is at least as accessible as its record (JLS 8.10.4), and an implicit one takes the record's
 * own access, so the lookup that reaches the record reaches it, and its author has nowhere to write {@code public}.
 * Nothing ties another constructor's access to its class's. A private canonical constructor stays a candidate, so
 * that selection reads the same declarations whatever the record's access, and {@link Members#constructor} refuses
 * it.
 */
final class RecordConstructors {

	private RecordConstructors() {
	}

	static Constructor<?> getConstructor(Class<?> dataClass, String profile) throws CodeAnalysisException {
		Constructor<?> canonical = canonical(dataClass);
		Constructor<?>[] declared = canonical == null || Modifier.isPublic(canonical.getModifiers())
				? dataClass.getConstructors()
				: Stream.concat(Stream.of(dataClass.getConstructors()), Stream.of(canonical))
						.toArray(Constructor<?>[]::new);
		Constructor<?>[] constructors = declared;

		// A profiled constructor wins, and wins ahead of everything -- including the single-constructor
		// shortcut, so a class with one constructor and a profile on it still means what it says. Selection
		// is by name equality and nothing here knows what the name stands for; see @Profile.
		if (profile != null) {
			for (Constructor<?> constructor : constructors) {
				Profile annotation = constructor.getAnnotation(Profile.class);
				if (annotation != null && List.of(annotation.value()).contains(profile)) {
					return constructor;
				}
			}
		}

		// Nothing serves this profile, so fall back -- but only among the constructors that claim no profile
		// of their own. Another profile's constructor is not a candidate for this one: it exists to bind a
		// shape this context is not asking for, and picking it would quietly bind the wrong version. With
		// those set aside a record's canonical constructor is the ordinary fallback, so naming a context
		// costs nothing for the classes that do not care.
		constructors = unprofiled(constructors, profile != null);

		// only one custructor. this must be it.
		if (constructors.length == 1) {
			return constructors[0];
		}

		// Does it have an annotation?
		for (Constructor<?> constructor : constructors) {
			Record dataAnnotation = constructor
					.getAnnotation(Record.class);
			if (dataAnnotation != null) {
				return constructor;
			}
		}

		if (canonical != null && canonical.getAnnotation(Profile.class) == null) {
			return canonical;
		}

		// Nothing designated at all -- not even a single unprofiled constructor, or a record's canonical one, to fall
		// back to. When the context named a profile, say so and list what the class does offer: the likeliest cause
		// is a name that disagrees in one of the two places it has to match, and the fallback would otherwise
		// surface later as a field mismatch against the wrong constructor.
		if (profile != null) {
			List<String> offered = new ArrayList<>();
			for (Constructor<?> constructor : declared) {
				Profile annotation = constructor.getAnnotation(Profile.class);
				if (annotation != null) {
					offered.addAll(List.of(annotation.value()));
				}
			}
			throw new CodeAnalysisException("No constructor for profile '" + profile + "' on " + dataClass.getName()
					+ (offered.isEmpty()
							? " -- it declares no @Profile constructors, and none is designated with @Record"
							: ", which offers " + offered + " -- and none is designated with @Record as the "
									+ "fallback for profiles it does not name"));
		}

		throw new CodeAnalysisException("Could not find constructor: " + dataClass);

	}

	/** @return {@code type}'s canonical constructor, or {@code null} where it is no record */
	static Constructor<?> canonical(Class<?> type) {
		if (!type.isRecord()) {
			return null;
		}
		try {
			return type.getDeclaredConstructor(Stream.of(type.getRecordComponents()).map(RecordComponent::getType)
					.toArray(Class<?>[]::new));
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(String.format("Record %s declares no canonical constructor",
					type.getName()), e);
		}
	}

	static boolean isCanonical(Constructor<?> constructor) {
		return constructor.equals(canonical(constructor.getDeclaringClass()));
	}

	/** Whether {@code constructor} is one a class is built through: public, or a record's canonical one not private. */
	static boolean binds(Constructor<?> constructor) {
		int modifiers = constructor.getModifiers();
		return Modifier.isPublic(modifiers) || !Modifier.isPrivate(modifiers) && isCanonical(constructor);
	}

	/**
	 * {@code constructors} minus the ones claiming a {@link Profile}, for the fallback path. A constructor
	 * built for another profile is not a candidate for this one -- it binds a shape this context is not
	 * asking for.
	 *
	 * <p><b>An empty result is left empty when a profile was asked for</b>, so a class whose every
	 * constructor is profiled and none of them this one fails rather than binding whichever shape happens to
	 * be the only candidate. It would otherwise silently bind another version's fields. With no profile
	 * asked for there is nothing to be wrong about, so the constructors stand as they are.
	 */
	private static Constructor<?>[] unprofiled(Constructor<?>[] constructors, boolean profileAsked) {
		List<Constructor<?>> plain = new ArrayList<>();
		for (Constructor<?> constructor : constructors) {
			if (constructor.getAnnotation(Profile.class) == null) {
				plain.add(constructor);
			}
		}
		return plain.isEmpty() && !profileAsked ? constructors : plain.toArray(new Constructor<?>[0]);
	}
}
