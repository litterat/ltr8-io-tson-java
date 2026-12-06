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
package io.ltr8.test.bind;

import io.ltr8.bind.DataBindContext;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.module.Configuration;
import java.lang.module.ModuleFinder;
import java.lang.reflect.InvocationTargetException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A binding run with {@code io.ltr8.bind} itself a named module, as on an application's module path. Bind's tests run
 * on the class path, where its unnamed module reads every module, so a member found through bind's own lookup is
 * reached there and refused here: a named {@code io.ltr8.bind} reads no user module. Bind and a user module are
 * loaded in a layer of their own, over the platform class loader, and the user module works each descriptor's handles
 * itself.
 */
class NamedModuleBindingTest {

	private static final Map<String, String> SOURCES = Map.ofEntries(
			Map.entry("module-info.java", """
					module shelf.app {
					    requires io.ltr8.bind;
					    exports shelf.api;
					}
					"""),
			Map.entry("shelf/api/Item.java", "package shelf.api; public record Item(String name, int count) { }"),
			Map.entry("shelf/api/Point.java", """
					package shelf.api;
					@io.ltr8.bind.annotation.Tuple
					public record Point(int x, int y) { }
					"""),
			Map.entry("shelf/api/Code.java", """
					package shelf.api;
					import io.ltr8.bind.annotation.Atom;
					@Atom
					public final class Code {
					    private final String text;
					    @Atom
					    public Code(String text) { this.text = text; }
					    @Atom
					    public String toData() { return text; }
					    @Override public boolean equals(Object o) { return o instanceof Code c && c.text.equals(text); }
					    @Override public int hashCode() { return text.hashCode(); }
					}
					"""),
			Map.entry("shelf/api/Bag.java", """
					package shelf.api;
					public final class Bag<T> extends java.util.ArrayList<T> {
					    public Bag() { }
					}
					"""),
			Map.entry("shelf/api/Bagged.java", "package shelf.api; public record Bagged(Bag<String> items) { }"),
			Map.entry("shelf/api/Index.java", """
					package shelf.api;
					public final class Index<K, V> extends java.util.LinkedHashMap<K, V> {
					    public Index() { }
					}
					"""),
			Map.entry("shelf/api/Indexed.java",
					"package shelf.api; public record Indexed(Index<String, Integer> entries) { }"),
			Map.entry("shelf/hidden/Secrets.java", """
					package shelf.hidden;
					public final class Secrets<T> extends java.util.ArrayList<T> {
					    public Secrets() { }
					}
					"""),
			Map.entry("shelf/api/Kept.java",
					"package shelf.api; public record Kept(shelf.hidden.Secrets<String> secrets) { }"),
			// Each method reads its sample's parts through the descriptor's handles and builds the sample back through
			// them: a method per sample, so each says which handles its kind offers.
			Map.entry("shelf/api/Drive.java", """
					package shelf.api;
					import io.ltr8.bind.*;
					import java.util.*;
					public final class Drive {
					    private static DataBindContext context() {
					        return DataBindContext.builder().build();
					    }
					    private static Object checked(Object value, Object back, Object parts) {
					        if (!back.equals(value) || back.getClass() != value.getClass()) {
					            throw new AssertionError(back + " is built back for " + value);
					        }
					        return parts;
					    }
					    public static Object item() throws Throwable {
					        Item value = new Item("pen", 3);
					        DataClassRecord record = (DataClassRecord) context().getDescriptor(Item.class);
					        DataClassField[] fields = record.fields();
					        Map<String, Object> parts = new LinkedHashMap<>();
					        Object[] values = new Object[fields.length];
					        for (int i = 0; i < fields.length; i++) {
					            values[i] = fields[i].get(value);
					            parts.put(fields[i].name(), values[i]);
					        }
					        return checked(value, record.constructor().invoke(values), parts);
					    }
					    public static Object point() throws Throwable {
					        Point value = new Point(1, 2);
					        DataClassTuple tuple = (DataClassTuple) context().getDescriptor(Point.class);
					        DataClassElement[] elements = tuple.elements();
					        Object[] values = new Object[elements.length];
					        for (int i = 0; i < elements.length; i++) {
					            values[i] = elements[i].accessor().invoke(value);
					        }
					        return checked(value, tuple.constructor().invoke(values), List.of(values));
					    }
					    public static Object code() throws Throwable {
					        Code value = new Code("X-1");
					        DataClassAtom atom = (DataClassAtom) context().getDescriptor(Code.class);
					        DataClassBridge bridge = atom.bridge().orElseThrow();
					        Object data = bridge.toData(value);
					        return checked(value, bridge.toObject(data), data);
					    }
					    public static Object bag() throws Throwable {
					        Bag<String> bag = new Bag<>();
					        bag.add("a");
					        bag.add("b");
					        Bagged value = new Bagged(bag);
					        DataClassRecord record = (DataClassRecord) context().getDescriptor(Bagged.class);
					        DataClassField field = record.fields()[0];
					        DataClassArray array = (DataClassArray) field.dataClass();
					        Object items = field.get(value);
					        int size = (int) array.size().invoke(items);
					        Object read = array.iterator().invoke(items);
					        List<Object> parts = new ArrayList<>();
					        for (int i = 0; i < size; i++) {
					            parts.add(array.get().invoke(items, read));
					        }
					        Object built = array.constructor().invoke(size);
					        Object written = array.iterator().invoke(built);
					        for (Object element : parts) {
					            array.put().invoke(built, written, element);
					        }
					        checked(bag, built, parts);
					        return checked(value, record.constructor().invoke(new Object[] { built }), parts);
					    }
					    public static Object index() throws Throwable {
					        Index<String, Integer> index = new Index<>();
					        index.put("a", 1);
					        index.put("b", 2);
					        Indexed value = new Indexed(index);
					        DataClassRecord record = (DataClassRecord) context().getDescriptor(Indexed.class);
					        DataClassField field = record.fields()[0];
					        DataClassMap map = (DataClassMap) field.dataClass();
					        Object entries = field.get(value);
					        Object read = map.iterator().invoke(entries);
					        Map<Object, Object> parts = new LinkedHashMap<>();
					        Object entry;
					        while ((entry = map.next().invoke(read)) != null) {
					            parts.put(map.key().invoke(entry), map.value().invoke(entry));
					        }
					        Object built = map.constructor().invoke(parts.size());
					        for (Map.Entry<Object, Object> part : parts.entrySet()) {
					            map.put().invoke(built, part.getKey(), part.getValue());
					        }
					        checked(index, built, parts);
					        return checked(value, record.constructor().invoke(new Object[] { built }), parts);
					    }
					    public static Object kept() throws Throwable {
					        return context().getDescriptor(Kept.class);
					    }
					}
					"""));

	private static ModuleLayer layer;

	private static Class<?> drive;

	@BeforeAll
	static void compileAndLoad(@TempDir Path dir) throws IOException, URISyntaxException, ClassNotFoundException {
		Path bind = location(DataBindContext.class);
		Path source = dir.resolve("src");
		Path out = dir.resolve("out");
		List<String> arguments = new ArrayList<>(List.of("-d", out.toString(), "--module-path", bind.toString()));
		for (Map.Entry<String, String> file : SOURCES.entrySet()) {
			Path path = source.resolve(file.getKey());
			Files.createDirectories(path.getParent());
			Files.writeString(path, file.getValue());
			arguments.add(path.toString());
		}
		JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
		ByteArrayOutputStream diagnostics = new ByteArrayOutputStream();
		int status = javac.run(null, null, new PrintStream(diagnostics, true, StandardCharsets.UTF_8),
				arguments.toArray(String[]::new));
		assertEquals(0, status, diagnostics.toString(StandardCharsets.UTF_8));

		ModuleLayer boot = ModuleLayer.boot();
		Configuration configuration = boot.configuration().resolve(ModuleFinder.of(out, bind),
				ModuleFinder.of(), Set.of("shelf.app"));
		// Over the platform loader, so no class of bind's is found on the class path the tests run on.
		layer = boot.defineModulesWithOneLoader(configuration, ClassLoader.getPlatformClassLoader());
		drive = Class.forName("shelf.api.Drive", true, layer.findLoader("shelf.app"));
	}

	@Test
	void bindIsANamedModuleThatReadsNoUserModule() {
		Module bind = layer.findModule("io.ltr8.bind").orElseThrow();
		Module shelf = drive.getModule();

		assertTrue(bind.isNamed());
		assertEquals(layer, bind.getLayer());
		assertEquals("shelf.app", shelf.getName());
		assertTrue(shelf.isExported("shelf.api"));
		assertFalse(bind.canRead(shelf));
	}

	@Test
	void aRecordIsReadAndBuiltThroughItsFieldsAndConstructor() throws Throwable {
		assertEquals(Map.of("name", "pen", "count", 3), drive("item"));
	}

	@Test
	void aTupleIsReadAndBuiltThroughItsElementsAndConstructor() throws Throwable {
		assertEquals(List.of(1, 2), drive("point"));
	}

	@Test
	void anAtomClassCrossesItsBridgeBothWays() throws Throwable {
		assertEquals("X-1", drive("code"));
	}

	@Test
	void aCollectionClassIsReadAndBuiltThroughItsArrayHandles() throws Throwable {
		assertEquals(List.of("a", "b"), drive("bag"));
	}

	@Test
	void aMapClassIsReadAndBuiltThroughItsMapHandles() throws Throwable {
		assertEquals(Map.of("a", 1, "b", 2), drive("index"));
	}

	/** Refused where the class holding it is described, before any handle is invoked. */
	@Test
	void aCollectionClassInAPackageTheModuleDoesNotExportIsRefusedNamingIt() throws ClassNotFoundException {
		Throwable refused = assertThrows(Throwable.class, () -> drive("kept"));

		assertTrue(layer.findLoader("io.ltr8.bind").loadClass("io.ltr8.bind.DataBindException").isInstance(refused));
		List<String> messages = new ArrayList<>();
		for (Throwable at = refused; at != null; at = at.getCause()) {
			messages.add(at.getMessage());
		}
		assertEquals(List.of("shelf.hidden.Secrets is bound through a member that is not accessible: constructor "
						+ "shelf.hidden.Secrets(), of a class the public lookup cannot access; to bind it, pass "
						+ "DataBindContext.Builder.lookup(Lookup) MethodHandles.lookup() called in module shelf.app",
				"symbolic reference class is not accessible: class shelf.hidden.Secrets, from public Lookup"),
				messages);
	}

	/** The parts {@code Drive}'s method of that name reads of its sample, which it builds back equal. */
	private static Object drive(String sample) throws Throwable {
		try {
			return drive.getMethod(sample).invoke(null);
		} catch (InvocationTargetException e) {
			throw e.getCause();
		}
	}

	private static Path location(Class<?> type) throws URISyntaxException {
		return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
	}
}
