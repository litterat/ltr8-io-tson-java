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

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The lookups one context builds its handles over host classes through: a class of a module the context holds a
 * lookup for is reached through that lookup, and every other class through the public lookup.
 *
 * <p><b>Keyed by the class's own module</b>, never by the class that reached it, so a class's descriptor is the
 * same whichever class asks for it first, and the context's cache holds one answer per class.
 *
 * <p><b>A held lookup changes which classes are reached, never which members bind.</b> The member rules choose the
 * members before any lookup is asked: public ones, and a record's canonical constructor unless private, since it is
 * as accessible as its record ({@link RecordConstructors}). The lookup a class is reached through is one on the class
 * itself without {@code PRIVATE}, so even a rule that let a member through by mistake would not reach a private one.
 *
 * <p><b>Scoped and not passed</b>: the finders and binders that build handles are shared by every kind and take no
 * context, and every handle is built beneath one of the context's entry points ({@link #within}). A handle asked
 * for outside one is an internal fault, not a reason to fall back to the public lookup.
 */
public final class HostLookups {

	private static final ScopedValue<HostLookups> CURRENT = ScopedValue.newInstance();

	private final Map<Module, Lookup> byModule;

	/** @param byModule each lookup by its lookup class's module, each with full privilege access */
	public HostLookups(Map<Module, Lookup> byModule) {
		this.byModule = Map.copyOf(byModule);
	}

	<R, X extends Throwable> R within(ScopedValue.CallableOp<R, X> op) throws X {
		return ScopedValue.where(CURRENT, this).call(op);
	}

	static Lookup lookupFor(Class<?> type) {
		Class<?> element = type;
		while (element.isArray()) {
			element = element.getComponentType();
		}
		Lookup held = current().byModule.get(element.getModule());
		if (held == null || element.isPrimitive()) {
			return MethodHandles.publicLookup();
		}
		try {
			return MethodHandles.privateLookupIn(element, held).dropLookupMode(Lookup.PRIVATE);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(held + " has full privilege access in the module of " + type.getName()
					+ " and is refused a lookup in it", e);
		}
	}

	/** {@code "the public lookup"}, or the held lookup {@code through} is reached by. */
	static String nameFor(Class<?> through) {
		return current().byModule.containsKey(through.getModule())
				? "this context's lookup in " + moduleName(through.getModule())
				: "the public lookup";
	}

	/**
	 * What a refusal of {@code type}, unreachable through the public lookup, appends to name the fix: empty for a
	 * class of the JDK, which no caller holds a lookup in.
	 */
	static String fix(Class<?> type) {
		Module module = type.getModule();
		ClassLoader loader = module.getClassLoader();
		if (module.isNamed() && module.getLayer() == ModuleLayer.boot()
				&& (loader == null || loader == ClassLoader.getPlatformClassLoader())) {
			return "";
		}
		Map<Module, Lookup> held = current().byModule;
		return String.format("; to bind it, pass DataBindContext.Builder.lookup(Lookup) MethodHandles.lookup() "
				+ "called in %s%s", moduleName(module), held.isEmpty() ? ""
				: held.keySet().stream().map(HostLookups::moduleName).sorted()
						.collect(Collectors.joining(", ", ", where this context holds lookups in ", " alone")));
	}

	/** A module as a message names it, the same from run to run. */
	public static String moduleName(Module module) {
		if (module.isNamed()) {
			return "module " + module.getName();
		}
		ClassLoader loader = module.getClassLoader();
		return loader != null && loader.getName() != null
				? "the unnamed module of class loader '" + loader.getName() + "'"
				: "an unnamed module";
	}

	private static HostLookups current() {
		return CURRENT.orElseThrow(() -> new IllegalStateException("a handle over a host class is built outside "
				+ "a context's analysis, with no lookups to build it through"));
	}
}
