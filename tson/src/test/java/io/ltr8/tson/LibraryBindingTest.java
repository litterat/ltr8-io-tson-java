package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.compiler.ast.schema.SchemaMapDef;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.library.KernelNamed;
import io.ltr8.tson.library.RivalWaypoint;
import io.ltr8.tson.library.Waypoint;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.temporal.TsonTemporal;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A library states the classes its entries bind to and the scalars it reads, and a {@code Tson} built over it binds
 * through them: the names a library fixes are its own, and a consumer's binder answering another class for one is
 * refused when the processor is built.
 */
class LibraryBindingTest {

    private static final String GEO = """
            !!id:"https://example.test/lib/geo.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema
            {
              geo => !schema {
                waypoint => { x: meta.count  y: meta.count }
              }
            }
            """;

    /** A second document declaring {@code geo.waypoint}, and a name beside it. */
    private static final String MARKS = """
            !!id:"https://example.test/lib/marks.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema
            {
              geo => !schema {
                waypoint => { x: meta.count  y: meta.count }
                marker => { x: meta.count  y: meta.count }
              }
            }
            """;

    private static final String TRIP_ID = "https://example.test/app/trip.tn";

    /** A consumer's schema over a library's type. */
    private static final String TRIP = """
            !!id:"https://example.test/app/trip.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://example.test/lib/geo.tn"
            !schema
            {
              trip => { from: geo.waypoint  to: geo.waypoint  stops: [geo.waypoint] }
            }
            """;

    private static final String ATLAS = """
            !!id:"https://example.test/lib/atlas.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema
            {
              place => { x: meta.count  y: meta.count }
            }
            """;

    /** A class no library binds, standing for whatever a consumer's binder would answer. */
    private record ConsumerClass() {
    }

    /** A class a library binds and does not own, so declares no name of its own. */
    public record Point(long x, long y) {
    }

    /** A second class declaring no name. */
    public record Spot(long x, long y) {
    }

    /** A consumer's class over the library's. */
    public record Trip(Point from, Point to, List<Point> stops) {
    }

    /**
     * A consumer's binder answering {@link ConsumerClass} for every name but those {@code libraries} bind, where it
     * answers the library's own class.
     */
    private static DataNameBinder answeringEverything(List<TsonLibrary> libraries) {
        DataNameBinder fixed = SchemaModelNameBinder.of(libraries);
        return name -> {
            try {
                return fixed.resolve(name);
            } catch (DataBindException unbound) {
                return ConsumerClass.class;
            }
        };
    }

    private static List<TsonLibrary> standardWithTemporal() {
        List<TsonLibrary> libraries = new ArrayList<>(StandardLibraries.ALL);
        libraries.add(TsonTemporal.LIBRARY);
        return libraries;
    }

    private static TsonLibrary.Builder library(String text) {
        return TsonLibrary.of(new TsonSchemaParser(text).parseSchemaDocument().id().orElseThrow(),
                new TsonSchemaParser(text).contentHash().orElseThrow(), () -> text);
    }

    private static ProcessorConfig consumerBinding(DataNameBinder binder) {
        return ProcessorConfig.defaults().withDataBindContext(DataBindContext.builder().nameBinder(binder).build());
    }

    @Test
    void everyEntryAStandardLibraryDeclaresAtAPathBindsItsClassOrIsRefusedBeforeTheConsumer() throws Exception {
        DataBindContext context = Tson.builder().standard().library(TsonTemporal.LIBRARY)
                .config(consumerBinding(answeringEverything(standardWithTemporal()))).build().dataBindContext();
        List<String> classless = new ArrayList<>();

        for (TsonLibrary library : List.of(StandardLibraries.NUMERIC, TsonTemporal.LIBRARY,
                StandardLibraries.NET)) {
            for (var declared : new TsonSchemaParser(library.text()).parseSchemaDocument().body().declarations()
                    .entrySet()) {
                String name = declared.getKey();
                if (declared.getValue().typeDef() instanceof SchemaMapDef || name.indexOf('.') < 0) {
                    continue;
                }
                Class<?> bound;
                try {
                    bound = context.nameBinder().resolve(name);
                } catch (DataBindException refused) {
                    classless.add(name);
                    continue;
                }
                assertNotEquals(ConsumerClass.class, bound, name);
                assertEquals(Optional.of(name), context.getDescriptor(bound).typeName(), name);
            }
        }

        assertEquals(List.of("numeric.integer_member_set", "numeric.ieee_format", "numeric.decimal_member_set",
                "numeric.complex_component", "net.scheme_set", "net.scheme_name"), classless);
    }

    @Test
    void aLibraryWhoseClassesAreNoneOfTheModelsBindsDataTheConsumerBinds() throws Exception {
        DataBindContext context = Tson.builder().standard().library(TsonTemporal.LIBRARY)
                .config(consumerBinding(answeringEverything(standardWithTemporal()))).build().dataBindContext();

        assertEquals(ConsumerClass.class, context.nameBinder().resolve("policy.processor"));
    }

    @Test
    void aConsumerBindingAnotherClassForANameALibraryBindsIsRefusedAtBuildNamingBothAndTheFix() {
        TsonLibrary geo = library(GEO).binds(Waypoint.class).build();
        ProcessorConfig rival = consumerBinding(DataNameBinder.ofMap(Map.of("geo.waypoint", RivalWaypoint.class)));

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(geo).config(rival).build());

        assertTrue(refused.getMessage().contains("'geo.waypoint'"), refused.getMessage());
        assertTrue(refused.getMessage().contains("https://example.test/lib/geo.tn"), refused.getMessage());
        assertTrue(refused.getMessage().contains(Waypoint.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains(RivalWaypoint.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("drop the consumer's binding of the name, or build the processor "
                + "without the library binding it"), refused.getMessage());
    }

    @Test
    void aConsumerBindingAnotherClassOnlyWithinTheLibrarysNamespaceIsRefused() {
        TsonLibrary geo = library(GEO).binds(Waypoint.class).build();
        DataNameBinder rejecting = name -> {
            throw new DataBindException("'" + name + "' is not bound");
        };
        ProcessorConfig rival = consumerBinding(DataNameBinder.byNamespace(Map.of("example.test/lib/geo.tn",
                DataNameBinder.ofMap(Map.of("geo.waypoint", RivalWaypoint.class))), rejecting));

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(geo).config(rival).build());

        assertTrue(refused.getMessage().contains(RivalWaypoint.class.getName()), refused.getMessage());
    }

    @Test
    void aConsumerBindingTheLibrarysOwnClassForItsNameIsNoConflict() throws Exception {
        TsonLibrary geo = library(GEO).binds(Waypoint.class).build();

        Tson tson = Tson.builder().library(geo)
                .config(consumerBinding(DataNameBinder.ofMap(Map.of("geo.waypoint", Waypoint.class))))
                .build();

        assertEquals(Waypoint.class, tson.dataBindContext().nameBinder().resolve("geo.waypoint"));
    }

    @Test
    void aNameNoLibraryBindsIsTheConsumersBesideALibraryBindingItsOwn() throws Exception {
        TsonLibrary geo = library(GEO).binds(Waypoint.class).build();

        Tson tson = Tson.builder().library(geo)
                .config(consumerBinding(DataNameBinder.ofMap(Map.of("route", RivalWaypoint.class))))
                .build();

        assertEquals(Waypoint.class, tson.dataBindContext().nameBinder().resolve("geo.waypoint"));
        assertEquals(RivalWaypoint.class, tson.dataBindContext().nameBinder().resolve("route"));
    }

    @Test
    void twoLibrariesBindingOneNameAreRefusedNamingBoth() {
        TsonLibrary geo = library(GEO).binds(Waypoint.class).build();
        TsonLibrary marks = library(MARKS).binds(RivalWaypoint.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(geo).library(marks).build());

        assertTrue(refused.getMessage().contains(Waypoint.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains(RivalWaypoint.class.getName()), refused.getMessage());
    }

    @Test
    void aLibraryBindingANameOnlyAnotherLibrarysDocumentDeclaresIsRefused() {
        TsonLibrary geo = library(GEO).binds(Waypoint.class).build();
        TsonLibrary atlas = library(ATLAS).binds("geo.waypoint", Point.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(geo).library(atlas).build());

        assertTrue(refused.getMessage().contains(Point.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("example.test/lib/atlas.tn"), refused.getMessage());
        assertTrue(refused.getMessage().contains("no entry of its document declares"), refused.getMessage());
    }

    @Test
    void aLibraryBindingAClassUnderANameNoEntryDeclaresIsRefusedNamingTheClass() {
        TsonLibrary atlas = library(ATLAS).binds(Waypoint.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(atlas).build());

        assertTrue(refused.getMessage().contains(Waypoint.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("example.test/lib/atlas.tn"), refused.getMessage());
    }

    @Test
    void aLibraryBindingANameTheKernelDeclaresIsRefused() {
        TsonLibrary atlas = library(ATLAS).binds(KernelNamed.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(atlas).build());

        assertTrue(refused.getMessage().contains(KernelNamed.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("meta.record"), refused.getMessage());
    }

    @Test
    void aBoundClassDeclaringNoNameIsRefusedWhenTheLibraryIsBuiltNamingTheStatedForm() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> library(ATLAS).binds(ConsumerClass.class).build());

        assertTrue(refused.getMessage().contains(ConsumerClass.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("binds(name, class)"), refused.getMessage());
    }

    @Test
    void aLibraryBindsAClassDeclaringNoNameToTheEntryItStates() throws Exception {
        TsonLibrary geo = library(GEO).binds("geo.waypoint", Point.class).build();

        Tson tson = Tson.builder().library(geo).build();

        assertEquals(Map.of("geo.waypoint", Point.class), geo.bound());
        assertEquals(Point.class, tson.dataBindContext().nameBinder().resolve("geo.waypoint"));
    }

    @Test
    void boundIsEveryNameAndClassInTheOrderFirstStated() {
        TsonLibrary marks = library(MARKS).binds("geo.marker", Point.class).binds(Waypoint.class)
                .binds("geo.marker", Point.class).build();

        assertEquals(List.of(Map.entry("geo.marker", Point.class), Map.entry("geo.waypoint", Waypoint.class)),
                List.copyOf(marks.bound().entrySet()));
    }

    @Test
    void aLibrarysTypeBoundByStatedNameReadsInBindModeAtTheRootAndUnderAConsumersSchemaAndWritesBack() {
        TsonLibrary geo = library(GEO).binds("geo.waypoint", Point.class).build();
        Tson tson = Tson.builder().standard().library(geo)
                .config(consumerBinding(DataNameBinder.ofMap(Map.of("trip", Trip.class)))).build();
        tson.resolve(TRIP);

        Point root = tson.objectReader().read("""
                !!import:"https://example.test/lib/geo.tn"
                !geo.waypoint { x: 1  y: 2 }
                """, Point.class);
        Trip trip = tson.objectReader().read("!!import:\"" + TRIP_ID + "\"\n"
                + "!trip { from: { x: 1  y: 2 }  to: { x: 3  y: 4 }  stops: [{ x: 5  y: 6 }] }", Trip.class);

        assertEquals(new Point(1, 2), root);
        assertEquals(new Trip(new Point(1, 2), new Point(3, 4), List.of(new Point(5, 6))), trip);
        assertEquals(trip, tson.objectReader().read(tson.objectWriter().describing(TRIP_ID, "trip").toTson(trip),
                Trip.class));
    }

    @Test
    void twoClassesStatedUnderOneNameInOneLibraryAreRefusedNamingBoth() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> library(GEO).binds("geo.waypoint", Point.class).binds("geo.waypoint", Spot.class).build());

        assertTrue(refused.getMessage().contains(Point.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains(Spot.class.getName()), refused.getMessage());
    }

    @Test
    void aStatedClassAndOneDeclaringTheSameNameAreRefusedNamingBoth() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> library(GEO).binds(Waypoint.class).binds("geo.waypoint", Point.class).build());

        assertTrue(refused.getMessage().contains(Waypoint.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains(Point.class.getName()), refused.getMessage());
    }

    @Test
    void oneClassStatedUnderTwoNamesIsRefusedNamingBoth() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> library(MARKS).binds("geo.waypoint", Point.class).binds("geo.marker", Point.class).build());

        assertTrue(refused.getMessage().contains("'geo.waypoint'"), refused.getMessage());
        assertTrue(refused.getMessage().contains("'geo.marker'"), refused.getMessage());
    }

    @Test
    void aClassStatedUnderANameOtherThanTheOneItDeclaresIsRefusedNamingBoth() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> library(MARKS).binds("geo.marker", Waypoint.class).build());

        assertTrue(refused.getMessage().contains("'geo.marker'"), refused.getMessage());
        assertTrue(refused.getMessage().contains("'geo.waypoint'"), refused.getMessage());
    }

    @Test
    void aClassStatedUnderTheNameItDeclaresIsNoConflict() {
        TsonLibrary geo = library(GEO).binds(Waypoint.class).binds("geo.waypoint", Waypoint.class).build();

        assertEquals(Map.of("geo.waypoint", Waypoint.class), geo.bound());
    }

    @Test
    void aBlankStatedNameIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> library(GEO).binds(" ", Point.class));
    }

    @Test
    void twoLibrariesStatingOneNameForTwoClassesAreRefusedNamingBoth() {
        TsonLibrary geo = library(GEO).binds("geo.waypoint", Point.class).build();
        TsonLibrary marks = library(MARKS).binds("geo.waypoint", Spot.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(geo).library(marks).build());

        assertTrue(refused.getMessage().contains(Point.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains(Spot.class.getName()), refused.getMessage());
    }

    @Test
    void twoLibrariesStatingOneClassUnderTwoNamesAreRefusedNamingBoth() {
        TsonLibrary geo = library(GEO).binds("geo.waypoint", Point.class).build();
        TsonLibrary atlas = library(ATLAS).binds("place", Point.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(geo).library(atlas).build());

        assertTrue(refused.getMessage().contains("'geo.waypoint'"), refused.getMessage());
        assertTrue(refused.getMessage().contains("'place'"), refused.getMessage());
    }

    @Test
    void aClassStatedUnderAKernelNameIsRefused() {
        TsonLibrary atlas = library(ATLAS).binds("meta.record", Point.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(atlas).build());

        assertTrue(refused.getMessage().contains(Point.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("'meta.record'"), refused.getMessage());
        assertTrue(refused.getMessage().contains("kernel"), refused.getMessage());
    }

    @Test
    void aClassStatedUnderANameNoEntryOfItsDocumentDeclaresIsRefused() {
        TsonLibrary atlas = library(ATLAS).binds("atlas.place", Point.class).build();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(atlas).build());

        assertTrue(refused.getMessage().contains(Point.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("'atlas.place'"), refused.getMessage());
        assertTrue(refused.getMessage().contains("no entry of its document declares"), refused.getMessage());
    }

    @Test
    void aConsumerBindingAnotherClassForANameALibraryStatesIsRefusedAtBuild() {
        TsonLibrary geo = library(GEO).binds("geo.waypoint", Point.class).build();
        ProcessorConfig rival = consumerBinding(DataNameBinder.ofMap(Map.of("geo.waypoint", Spot.class)));

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(geo).config(rival).build());

        assertTrue(refused.getMessage().contains(Point.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains(Spot.class.getName()), refused.getMessage());
    }

    @Test
    void aHostClassIsAScalarWhereALibraryReadsItAndNotWhereNoneDoes() throws Exception {
        ProcessorConfig bare = ProcessorConfig.defaults().withDataBindContext(DataBindContext.builder().build());

        DataBindContext withTemporal = Tson.builder().library(TsonTemporal.LIBRARY).config(bare).build()
                .dataBindContext();
        DataBindContext without = Tson.builder().config(bare).build().dataBindContext();

        assertInstanceOf(DataClassAtom.class, withTemporal.getDescriptor(LocalDate.class));
        assertThrows(DataBindException.class, () -> without.getDescriptor(LocalDate.class));
    }
}
