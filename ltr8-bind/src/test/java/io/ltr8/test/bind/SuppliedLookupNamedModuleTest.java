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
import java.io.File;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Classes in a package their named module does not export, bound through a lookup that module gives the context,
 * with {@code io.ltr8.bind} itself a named module that reads no user module. The user modules are compiled here and
 * loaded in a layer of their own over the platform class loader, and the application module drives every binding,
 * since the layer holds its own {@code io.ltr8.bind}.
 */
class SuppliedLookupNamedModuleTest {

	private static final Map<String, String> SOURCES = Map.ofEntries(
			Map.entry("vault.lib/module-info.java", """
					module vault.lib {
					    exports vault.lib;
					    opens vault.lib.open to vault.app;
					}
					"""),
			Map.entry("vault.lib/vault/lib/Lib.java", """
					package vault.lib;
					import java.lang.invoke.MethodHandles;
					public final class Lib {
					    public static MethodHandles.Lookup lookup() { return MethodHandles.lookup(); }
					    public static Class<?> opened() { return vault.lib.open.Opened.class; }
					}
					"""),
			Map.entry("vault.lib/vault/lib/open/Opened.java", "package vault.lib.open; public final class Opened { }"),
			Map.entry("vault.app/module-info.java", """
					module vault.app {
					    requires io.ltr8.bind;
					    requires vault.lib;
					    exports vault.api;
					}
					"""),
			Map.entry("vault.app/vault/hidden/Secret.java", """
					package vault.hidden;
					import io.ltr8.bind.annotation.Field;
					public record Secret(String name, Code code, Shelf<String> tags, Ledger<String, Integer> counts,
					        @Field(bridge = RankText.class) Integer rank) { }
					"""),
			Map.entry("vault.app/vault/hidden/Code.java", """
					package vault.hidden;
					import io.ltr8.bind.annotation.Atom;
					public final class Code {
					    private final String text;
					    @Atom
					    public Code(String text) { this.text = text; }
					    @Atom
					    public String text() { return text; }
					    @Override public String toString() { return text; }
					}
					"""),
			Map.entry("vault.app/vault/hidden/Shelf.java", """
					package vault.hidden;
					public final class Shelf<T> extends java.util.ArrayList<T> {
					    public Shelf() { }
					}
					"""),
			Map.entry("vault.app/vault/hidden/Ledger.java", """
					package vault.hidden;
					public final class Ledger<K, V> extends java.util.LinkedHashMap<K, V> {
					    public Ledger() { }
					}
					"""),
			Map.entry("vault.app/vault/hidden/RankText.java", """
					package vault.hidden;
					final class RankText implements io.ltr8.bind.bridge.DataBridge<String, Integer> {
					    public RankText() { }
					    @Override public String toData(Integer rank) { return "#" + rank; }
					    @Override public Integer toObject(String text) { return Integer.valueOf(text.substring(1)); }
					}
					"""),
			Map.entry("vault.app/vault/hidden/Desk.java", """
					package vault.hidden;
					interface Desk {
					    Receipt file(Filing filing);
					}
					"""),
			Map.entry("vault.app/vault/hidden/Filing.java", """
					package vault.hidden;
					record Filing(String name) {
					    public Filing { }
					}
					"""),
			Map.entry("vault.app/vault/hidden/Receipt.java", """
					package vault.hidden;
					record Receipt(int number) {
					    public Receipt { }
					}
					"""),
			Map.entry("vault.app/vault/hidden/Note.java", """
					package vault.hidden;
					record Note(String text, int page) { }
					"""),
			Map.entry("vault.app/vault/hidden/Notes.java", """
					package vault.hidden;
					public final class Notes {
					    public static Class<?> type() { return Note.class; }
					}
					"""),
			Map.entry("vault.app/vault/hidden/FrontDesk.java", """
					package vault.hidden;
					public final class FrontDesk {
					    public static Object desk() { return (Desk) filing -> new Receipt(filing.name().length()); }
					    public static Class<?> type() { return Desk.class; }
					    public static Object filing(String name) { return new Filing(name); }
					}
					"""),
			Map.entry("vault.app/vault/api/Drive.java", """
					package vault.api;
					import io.ltr8.bind.DataBindContext;
					import io.ltr8.bind.DataClassArray;
					import io.ltr8.bind.DataClassAtom;
					import io.ltr8.bind.DataClassField;
					import io.ltr8.bind.DataClassMap;
					import io.ltr8.bind.DataClassRecord;
					import io.ltr8.bind.DataExchange;
					import java.lang.invoke.MethodHandles;
					import java.util.ArrayList;
					import java.util.List;
					import vault.hidden.FrontDesk;
					import vault.hidden.Notes;
					import vault.hidden.Secret;
					import vault.lib.Lib;
					public final class Drive {
					    private static DataBindContext context(String lookups) throws Exception {
					        DataBindContext.Builder builder = DataBindContext.builder();
					        switch (lookups) {
					            case "app" -> builder.lookup(MethodHandles.lookup());
					            case "lib" -> builder.lookup(Lib.lookup());
					            case "lib, app" -> builder.lookup(Lib.lookup()).lookup(MethodHandles.lookup());
					            case "opened" -> builder.lookup(MethodHandles.privateLookupIn(Lib.opened(),
					                    MethodHandles.lookup()));
					            case "none" -> { }
					            default -> throw new IllegalArgumentException(lookups);
					        }
					        return builder.build();
					    }
					    /** A secret built and read through its descriptor's handles alone. */
					    public static List<Object> secret(String lookups) throws Throwable {
					        DataClassRecord record = (DataClassRecord) context(lookups).getDescriptor(Secret.class);
					        DataClassField[] fields = record.fields();
					        DataClassAtom code = (DataClassAtom) fields[1].dataClass();
					        DataClassArray shelf = (DataClassArray) fields[2].dataClass();
					        DataClassMap ledger = (DataClassMap) fields[3].dataClass();
					        Object tags = shelf.constructor().invoke(2);
					        Object at = shelf.iterator().invoke(tags);
					        shelf.put().invoke(tags, at, "a");
					        shelf.put().invoke(tags, at, "b");
					        Object counts = ledger.constructor().invoke(1);
					        ledger.put().invoke(counts, "a", 1);
					        Object secret = record.constructor().invoke(new Object[] {
					                "pen", code.bridge().orElseThrow().toObject("X-1"), tags, counts, "#7" });
					        List<Object> read = new ArrayList<>();
					        read.add(secret.toString());
					        for (DataClassField field : fields) {
					            read.add(field.accessor().invoke(secret));
					        }
					        read.set(2, code.bridge().orElseThrow().toData(read.get(2)));
					        read.set(3, shelf.size().invoke(read.get(3)));
					        read.set(4, ledger.size().invoke(read.get(4)));
					        return read;
					    }
					    /** A note built through its descriptor's constructor and read through its accessors. */
					    public static List<Object> note(String lookups) throws Throwable {
					        DataClassRecord record = (DataClassRecord) context(lookups).getDescriptor(Notes.type());
					        Object note = record.constructor().invoke(new Object[] { "margin", 4 });
					        List<Object> read = new ArrayList<>();
					        read.add(note.toString());
					        for (DataClassField field : record.fields()) {
					            read.add(field.accessor().invoke(note));
					        }
					        return read;
					    }
					    /** A filing made through the protocol's own invoker. */
					    public static Object file(String lookups) throws Throwable {
					        DataExchange exchange = context(lookups).getProtocol(FrontDesk.type()).exchange("file")
					                .orElseThrow();
					        return exchange.invoker().invoke(FrontDesk.desk(), FrontDesk.filing("ledger")).toString();
					    }
					}
					"""));

	private static ModuleLayer layer;

	private static Class<?> drive;

	@BeforeAll
	static void compileAndLoad(@TempDir Path dir) throws IOException, URISyntaxException, ClassNotFoundException {
		Path bind = Path.of(DataBindContext.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		Path source = dir.resolve("src");
		Path out = dir.resolve("out");
		List<String> arguments = new ArrayList<>(List.of("-d", out.toString(), "--module-path", bind.toString(),
				"--module-source-path", source.toString()));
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
		Configuration configuration = boot.configuration().resolve(
				ModuleFinder.of(out.resolve("vault.app"), out.resolve("vault.lib"), bind), ModuleFinder.of(),
				Set.of("vault.app"));
		layer = boot.defineModulesWithOneLoader(configuration, ClassLoader.getPlatformClassLoader());
		drive = Class.forName("vault.api.Drive", true, layer.findLoader("vault.app"));
	}

	private static final String SECRET = "Secret[name=pen, code=X-1, tags=[a, b], counts={a=1}, rank=7]";

	@Test
	void theClassesAreInAPackageTheModuleDoesNotExportToANamedBindThatReadsNoUserModule() {
		Module bind = layer.findModule("io.ltr8.bind").orElseThrow();
		Module vault = drive.getModule();

		assertTrue(bind.isNamed());
		assertEquals(layer, bind.getLayer());
		assertFalse(vault.isExported("vault.hidden"));
		assertFalse(vault.isOpen("vault.hidden"));
		assertFalse(bind.canRead(vault));
	}

	@Test
	void aRecordInAPackageItsModuleDoesNotExportIsBoundThroughALookupTheModuleGives() throws Exception {
		assertEquals(List.of(SECRET, "pen", "X-1", 2, 1, "#7"), invoke("secret", "app"));
	}

	@Test
	void aLookupInEachOfTwoModulesServesTheClassesOfItsOwn() throws Exception {
		assertEquals(List.of(SECRET, "pen", "X-1", 2, 1, "#7"), invoke("secret", "lib, app"));
	}

	@Test
	void aRecordInAPackageItsModuleDoesNotExportIsRefusedWithoutALookupNamingTheClassAndTheFix() {
		assertEquals("vault.hidden.Secret is bound through a member that is not accessible: method "
				+ "vault.hidden.Secret.name, through no class the public lookup can access; to bind it, pass "
				+ "DataBindContext.Builder.lookup(Lookup) MethodHandles.lookup() called in module vault.app",
				refusal("secret", "none"));
	}

	@Test
	void aLookupInAnotherModuleServesNoneOfThisOnesClassesAndTheRefusalNamesTheModulesHeld() {
		assertEquals("vault.hidden.Secret is bound through a member that is not accessible: method "
				+ "vault.hidden.Secret.name, through no class the public lookup can access; to bind it, pass "
				+ "DataBindContext.Builder.lookup(Lookup) MethodHandles.lookup() called in module vault.app, where "
				+ "this context holds lookups in module vault.lib alone", refusal("secret", "lib"));
	}

	@Test
	void aLookupWithoutModuleAccessIsRefusedNamingWhatItLacks() {
		assertEquals("the lookup on vault.lib.open.Opened lacks MODULE access: DataBindContext.Builder.lookup(Lookup) "
				+ "takes a lookup with full privilege access, MethodHandles.lookup() called in the module whose "
				+ "classes it binds", refusal("secret", "opened"));
	}

	@Test
	void aRecordThatIsNotPublicIsBuiltThroughItsImplicitCanonicalConstructorAndALookupTheModuleGives()
			throws Exception {
		assertEquals(List.of("Note[text=margin, page=4]", "margin", 4), invoke("note", "app"));
	}

	@Test
	void aProtocolInAPackageItsModuleDoesNotExportIsReadThroughALookupTheModuleGives() throws Exception {
		assertEquals("Receipt[number=6]", invoke("file", "app"));
	}

	@Test
	void aProtocolInAPackageItsModuleDoesNotExportIsRefusedWithoutALookupNamingTheFix() {
		assertEquals("vault.hidden.Desk is not accessible through the public lookup, since vault.hidden.Desk is not "
				+ "public: a protocol and every class it names are public, in a package exported to every module, or "
				+ "of a module this context holds a lookup in; to bind it, pass DataBindContext.Builder.lookup(Lookup) "
				+ "MethodHandles.lookup() called in module vault.app", refusal("file", "none"));
	}

	private static Object invoke(String method, String lookups) throws Exception {
		try {
			return drive.getMethod(method, String.class).invoke(null, lookups);
		} catch (InvocationTargetException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
	}

	private static String refusal(String method, String lookups) {
		try {
			return "bound: " + invoke(method, lookups);
		} catch (Exception e) {
			return e.getMessage();
		}
	}
}
