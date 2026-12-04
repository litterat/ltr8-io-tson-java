package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.compiler.TsonObjectWriter;
import io.ltr8.tson.schema.TsonSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import static io.ltr8.tson.ExternWorld.extern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A writer describing a schema reads the tags at an extern boundary ([TSON-SCHEMA] §7.9) from the bind registry it is
 * over, whose compiled schemas the readers bind by: it describes no class of its own, binds under no context but the
 * registry's, and describes no schema but the one the registry holds.
 */
class ObjectWriterOverBindRegistryTest {

    static final String PETS = "https://example.test/pets.tn";
    static final String HOME = "https://example.test/home.tn";
    static final String VALUED = "https://example.test/valued.tn";

    public sealed interface Pet permits Dog, Cat {
    }

    public record Dog(String name, boolean barks) implements Pet {
    }

    public record Cat(String name, boolean purrs) implements Pet {
    }

    public record Home(String owner, Pet pet, List<Pet> pets) {
    }

    public record Noted(String n) {
    }

    private final ExternWorld world = new ExternWorld()
            .schema(PETS, """
                    pet => abstract { name: text }
                    dog => pet & { barks: boolean }
                    cat => pet & { purrs: boolean }
                    """)
            .schema(HOME, extern("pet_x", PETS, "pet") + extern("dog_x", PETS, "dog") + extern("cat_x", PETS, "cat")
                    + "home => { owner: text  pet: pet_x  pets: [pet_x] }\n")
            .schema(VALUED, """
                    noted => { n: text }
                    usual => !noted { n: x }
                    """);

    private static final Home HOME_VALUE = new Home("o", new Dog("rex", true), List.of(new Cat("tom", false)));

    /** Every question a bind context puts to its binder, counted. */
    private static final class Counting implements DataNameBinder {
        final AtomicInteger asks = new AtomicInteger();
        private final DataNameBinder binder;

        Counting(DataNameBinder binder) {
            this.binder = binder;
        }

        @Override
        public Class<?> resolve(String name) throws DataBindException {
            asks.incrementAndGet();
            return binder.resolve(name);
        }

        @Override
        public Class<?> resolve(String namespace, String name) throws DataBindException {
            asks.incrementAndGet();
            return binder.resolve(namespace, name);
        }
    }

    private static DataNameBinder pets(Class<?> dog, Class<?> cat) {
        return DataNameBinder.byNamespace(Map.of(
                CanonicalIdentity.canonicalize(HOME), DataNameBinder.ofMap(Map.of("home", Home.class)),
                CanonicalIdentity.canonicalize(PETS), DataNameBinder.ofMap(Map.of("pet", Pet.class, "dog", dog,
                        "cat", cat))), DataNameBinder.ofMap(Map.of()));
    }

    private static String document(String body) {
        return "!!import:\"" + HOME + "\"\n" + body;
    }

    @Test
    void aUnionMemberAtTheBoundaryWritesTheTagTheReadBindsAndReadsBackEqual() {
        Counting binder = new Counting(pets(Dog.class, Cat.class));
        Tson tson = world.tson(binder);
        assertEquals(HOME_VALUE, tson.objectReader().read(document("!home { owner: o  pet: !dog_x { name: rex  "
                + "barks: true }  pets: [!cat_x { name: tom  purrs: false }] }"), Home.class));
        TsonSchema home = tson.loader().resolveLinked(HOME);
        int beforeDescribing = binder.asks.get();

        TsonObjectWriter writer = tson.objectWriter().describing(home, "home");

        assertEquals(beforeDescribing, binder.asks.get(), "the read compiled every scope, so describing asks nothing");
        String written = writer.toTson(HOME_VALUE);
        assertTrue(written.contains("pet: !dog_x"), written);
        assertTrue(written.contains("!cat_x"), written);
        assertEquals(List.of(), tson.validate(written), written);
        assertEquals(HOME_VALUE, tson.objectReader().read(written, Home.class), written);
    }

    @Test
    void aSecondDescribingOfTheSameSchemaDescribesNoClass() {
        Counting binder = new Counting(pets(Dog.class, Cat.class));
        Tson tson = world.tson(binder);
        TsonSchema home = tson.loader().resolveLinked(HOME);
        int beforeFirst = binder.asks.get();
        tson.objectWriter().describing(home, "home");
        int afterFirst = binder.asks.get();

        tson.objectWriter().describing(home, "home");

        assertTrue(afterFirst > beforeFirst, "the first describing compiles the schema in the bind registry");
        assertEquals(afterFirst, binder.asks.get());
        assertEquals(home, tson.bindRegistry().get(HOME).schema());
    }

    /**
     * Whatever context a writer is built over, a schema's tags are its registry's: a writer over a context alone has
     * no registry to read them from, so it cannot tag by a binding the read does not invert.
     */
    @Test
    void aWriterOverAContextAloneCannotDescribeASchema() {
        Tson tson = world.tson(pets(Dog.class, Cat.class));
        TsonSchema home = tson.loader().resolveLinked(HOME);
        DataBindContext swapped = DataBindContext.builder().nameBinder(pets(Cat.class, Dog.class))
                .registerAtoms(AtomContext.hostTypes()).build();

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> new TsonObjectWriter(swapped).describing(home, "home"));

        assertEquals("a schemaless TsonObjectWriter has no bind registry to read the bindings of '" + HOME
                + "' from -- obtain one from Tson.objectWriter()", refused.getMessage());
        String written = tson.objectWriter().describing(home, "home").toTson(HOME_VALUE);
        assertEquals(HOME_VALUE, tson.objectReader().read(written, Home.class), written);
    }

    @Test
    void aTreeRegistryIsRefusedAsTheObjectReaderRefusesOne() {
        Tson tson = world.tson();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> new TsonObjectWriter(tson.treeRegistry()));

        assertEquals("a TsonObjectWriter needs an object-binding registry (TsonCompiledSchemaRegistry.bind(core)) -- "
                + "a tree-mode one reads to TsonNodes", refused.getMessage());
    }

    @Test
    void aSchemaTheRegistryDoesNotHoldIsRefused() {
        Tson tson = world.tson(pets(Dog.class, Cat.class));
        tson.loader().resolveLinked(HOME);
        TsonSchema elsewhere = world.tson(pets(Dog.class, Cat.class)).loader().resolveLinked(HOME);

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> tson.objectWriter().describing(elsewhere, "home"));

        assertTrue(refused.getMessage().startsWith("'" + HOME + "' is not the schema "), refused.getMessage());
    }

    @Test
    void aLockedRegistryDescribesWhatItHoldsAndRefusesWhatItDoesNot() {
        Counting binder = new Counting(pets(Dog.class, Cat.class));
        Tson tson = world.tson(binder);
        TsonSchema home = tson.loader().resolveLinked(HOME);
        TsonSchema unheld = world.tson(pets(Dog.class, Cat.class)).loader().resolveLinked(PETS);
        tson.lock();
        int locked = binder.asks.get();

        String written = tson.objectWriter().describing(home, "home").toTson(HOME_VALUE);

        assertEquals(locked, binder.asks.get(), "the lock compiled every schema, so describing asks nothing");
        assertEquals(HOME_VALUE, tson.objectReader().read(written, Home.class), written);
        assertThrows(IllegalArgumentException.class, () -> tson.objectWriter().describing(unheld, "pet"));
    }

    /** A fork holds its own copy of each schema its base held, and its writer describes that copy, never the base's. */
    @Test
    void aForkDescribesItsOwnCopyOfASchemaItsBaseLoaded() {
        Tson base = world.tson(pets(Dog.class, Cat.class));
        TsonSchema basesHome = base.loader().resolveLinked(HOME);
        Tson fork = base.fork();
        TsonSchema forksHome = fork.schemaRegistry().get(HOME).orElseThrow();
        assertSame(fork.schemaRegistry(), forksHome.registry());
        assertSame(fork.schemaRegistry(), fork.schemaRegistry().get(ExternWorld.CORE).orElseThrow().registry());

        String written = fork.objectWriter().describing(forksHome, "home").toTson(HOME_VALUE);

        assertTrue(written.contains("pet: !dog_x"), written);
        assertEquals(HOME_VALUE, fork.objectReader().read(written, Home.class), written);
        assertThrows(IllegalArgumentException.class, () -> fork.objectWriter().describing(basesHome, "home"));
    }

    /** A value entry no class binds refuses the writer as it refuses a bind read of the schema, by one exception. */
    @Test
    void aValueEntryNoClassBindsRefusesDescribingAsItRefusesABindRead() {
        Tson tson = world.tson(DataNameBinder.ofMap(Map.of()));
        TsonSchema valued = tson.loader().resolveLinked(VALUED);
        List<Diagnostic> read = new ArrayList<>();
        tson.objectReader().withDiagnostics(read::add).read("!!import:\"" + VALUED + "\"\n!noted { n: y }",
                Noted.class);

        MissingBindingException refused = assertThrows(MissingBindingException.class,
                () -> tson.objectWriter().describing(valued, "noted"));

        assertEquals(1, read.size(), read.toString());
        assertEquals(Diagnostic.Code.BIND_MISMATCH, read.getFirst().code());
        assertEquals(read.getFirst().message(), refused.getMessage());
        assertEquals(refused.getMessage(), assertThrows(MissingBindingException.class,
                () -> tson.bindRegistry().get(VALUED)).getMessage());
    }
}
