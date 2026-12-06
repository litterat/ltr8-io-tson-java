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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Handles on a public member of a described class, or a record's canonical constructor that is not private
 * ({@link RecordConstructors}), reached as the JVM reaches it: looked up by name and type through the first class or
 * interface from its declarer down to the described class that the lookup serving it ({@link HostLookups}) can
 * access. The JVM resolves a public member of a type that is not public through a public subtype, but unreflecting
 * resolves it against its declaring type alone.
 *
 * <p>A field is refused as hidden where, from a class it would be looked up through, its name and type resolve to
 * another field: the JVM resolves them so from every class further down too. A method needs no such check, since a
 * call dispatches to the same override whichever declaration it resolves to. A constructor is not inherited and a
 * static method may be hidden by one below it, so each is reached through its own class alone. A member no such
 * class reaches is refused naming the member, with the lookup's refusal as the cause, and one that is not public is
 * refused as such. Each is looked up by name and type rather than unreflected: an unreflected member's refusal names
 * its type by identity, so differs from run to run.
 */
final class Members {

	private Members() {
	}

	record FieldHandles(MethodHandle read, MethodHandle write) {
	}

	static MethodHandle getter(Class<?> described, Field field) throws CodeAnalysisException {
		return reach(described, field, declarerDownTo(described, field),
				through -> HostLookups.lookupFor(through).findGetter(through, field.getName(), field.getType()));
	}

	/** Read and write are reached together, through one class. */
	static FieldHandles getterAndSetter(Class<?> described, Field field) throws CodeAnalysisException {
		return reach(described, field, declarerDownTo(described, field), through -> new FieldHandles(
				HostLookups.lookupFor(through).findGetter(through, field.getName(), field.getType()),
				HostLookups.lookupFor(through).findSetter(through, field.getName(), field.getType())));
	}

	static MethodHandle virtual(Class<?> described, Method method) throws CodeAnalysisException {
		return reach(described, method, declarerDownTo(described, method), through -> HostLookups.lookupFor(through)
				.findVirtual(through, method.getName(), typeOf(method)));
	}

	static MethodHandle staticMethod(Class<?> described, Method method) throws CodeAnalysisException {
		return reach(described, method, List.of(method.getDeclaringClass()), through -> HostLookups.lookupFor(through)
				.findStatic(through, method.getName(), typeOf(method)));
	}

	private static MethodType typeOf(Method method) {
		return MethodType.methodType(method.getReturnType(), method.getParameterTypes());
	}

	static MethodHandle constructor(Class<?> described, Constructor<?> constructor) throws CodeAnalysisException {
		Class<?> declarer = constructor.getDeclaringClass();
		if (!RecordConstructors.binds(constructor)) {
			throw new CodeAnalysisException(String.format("%s is bound through a member that is not accessible: "
					+ "constructor %s(%s), %s", described.getName(), declarer.getName(), parameterNames(constructor),
					RecordConstructors.isCanonical(constructor) ? "the canonical constructor of a private record; to "
							+ "bind it, make the record at least package-private" : "which is not public"));
		}
		boolean isPublic = Modifier.isPublic(constructor.getModifiers());
		try {
			return HostLookups.lookupFor(declarer).findConstructor(declarer,
					MethodType.methodType(void.class, constructor.getParameterTypes()));
		} catch (IllegalAccessException e) {
			// Only the public lookup refuses: a held one has package access in the declarer's own package.
			throw new CodeAnalysisException(String.format("%s is bound through a member that is not accessible: "
					+ "constructor %s(%s), %s%s", described.getName(), declarer.getName(), parameterNames(constructor),
					isPublic ? "of a class the public lookup cannot access"
							: "which is not public, so the public lookup cannot access it", HostLookups.fix(declarer)),
					e);
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(declarer.getName() + "'s constructor is not found by its own type", e);
		}
	}

	private static String parameterNames(Constructor<?> constructor) {
		return Arrays.stream(constructor.getParameterTypes()).map(Class::getTypeName).collect(Collectors.joining(", "));
	}

	private interface Reach<T> {
		T through(Class<?> through) throws ReflectiveOperationException;
	}

	private static <T> T reach(Class<?> described, Member member, List<Class<?>> classes, Reach<T> reach)
			throws CodeAnalysisException {
		if (!Modifier.isPublic(member.getModifiers())) {
			// Refused unlooked: the lookup's refusal of a member that is not public names its class loader, by
			// identity where the loader has no name.
			throw notAccessible(described, member, "which is not public", null);
		}
		IllegalAccessException refused = null;
		for (Class<?> through : classes) {
			if (member instanceof Field field) {
				Field resolved = resolveField(through, field.getName(), field.getType());
				if (!field.equals(resolved)) {
					throw new CodeAnalysisException(String.format("%s is bound through field %s.%s, which a field "
							+ "of %s hides from %s", described.getName(), field.getDeclaringClass().getName(),
							field.getName(), resolved.getDeclaringClass().getName(), HostLookups.nameFor(through)));
				}
			}
			try {
				return reach.through(through);
			} catch (IllegalAccessException e) {
				// The member is public, so the class it is resolved from is what the lookup cannot access.
				if (refused == null) {
					refused = e;
				}
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(String.format("%s.%s resolves from %s to no member",
						member.getDeclaringClass().getName(), member.getName(), through.getName()), e);
			}
		}
		throw notAccessible(described, member, "through no class the public lookup can access"
				+ HostLookups.fix(described), refused);
	}

	private static CodeAnalysisException notAccessible(Class<?> described, Member member, String why,
			IllegalAccessException cause) {
		return new CodeAnalysisException(String.format("%s is bound through a member that is not accessible: %s %s.%s, "
				+ "%s", described.getName(), member instanceof Field ? "field" : "method",
				member.getDeclaringClass().getName(), member.getName(), why), cause);
	}

	/**
	 * Resolves a field reference as the JVM does (JVMS 5.4.3.2): a field the class declares, then one its super
	 * interfaces resolve, then one its super class resolves.
	 *
	 * @return the field, or null where none of this name and type is reached
	 */
	private static Field resolveField(Class<?> from, String name, Class<?> type) {
		for (Field field : from.getDeclaredFields()) {
			if (field.getName().equals(name) && field.getType() == type) {
				return field;
			}
		}
		for (Class<?> superInterface : from.getInterfaces()) {
			Field field = resolveField(superInterface, name, type);
			if (field != null) {
				return field;
			}
		}
		return from.getSuperclass() == null ? null : resolveField(from.getSuperclass(), name, type);
	}

	/**
	 * @return {@code member}'s declarer and the classes and interfaces below it that {@code described} is or
	 *         extends, each after every one of them above it, so the declarer first
	 */
	private static List<Class<?>> declarerDownTo(Class<?> described, Member member) {
		List<Class<?>> through = new ArrayList<>();
		addFromTop(described, member.getDeclaringClass(), through);
		return through;
	}

	private static void addFromTop(Class<?> type, Class<?> declarer, List<Class<?>> through) {
		if (type == null || !declarer.isAssignableFrom(type) || through.contains(type)) {
			return;
		}
		addFromTop(type.getSuperclass(), declarer, through);
		for (Class<?> superInterface : type.getInterfaces()) {
			addFromTop(superInterface, declarer, through);
		}
		through.add(type);
	}
}
