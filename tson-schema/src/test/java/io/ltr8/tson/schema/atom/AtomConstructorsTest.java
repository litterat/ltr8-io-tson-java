package io.ltr8.tson.schema.atom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.RuntimeAtomTest.CountAtom;
import io.ltr8.tson.schema.atom.RuntimeAtomTest.PlainAtom;
import io.ltr8.tson.schema.meta.CountType;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AtomConstructorsTest {

    private static final AtomRead<CountAtom, BigInteger> BIG =
            (atom, text, begin, end) -> new BigInteger(text.subSequence(begin, end).toString());

    private static final AtomWrite<CountAtom, BigInteger> BIG_WRITE = (atom, sink, value) -> sink.append(value);

    public static final class CountConstructor extends AtomTypeConstructor<CountType, CountAtom> {

        private CountConstructor(AtomMethods<CountAtom> methods) {
            super(CountType.class, methods);
        }

        static Builder<CountType, CountAtom> builder() {
            return builder(CountAtom.METHODS, CountConstructor::new);
        }

        @Override
        public CountAtom construct(CountType definition) {
            return new CountAtom(methods());
        }
    }

    private static AtomConstructors library(AtomTypeConstructor.Builder<CountType, CountAtom> constructor) {
        AtomLibrary.Builder builder = AtomLibrary.declaredBy("test");
        builder.constructors().constructor(constructor).instance("count", CountType.UNCONSTRAINED);
        return builder.build().constructors();
    }

    @Test
    void aRegistrationReachesEveryAtomTheBuiltConstructorConstructsAndNoAtomBuiltWithoutIt() throws Throwable {
        AtomLibrary.Builder builder = AtomLibrary.declaredBy("test");
        builder.constructors().constructor(CountConstructor.builder()).instance("count", CountType.UNCONSTRAINED);
        builder.constructors().constructor(CountConstructor.class).reads(BigInteger.class, BIG);
        AtomConstructors built = builder.build().constructors();

        RuntimeAtom<?, ?> named = built.instance("count");
        assertSame(CountAtom.class, named.getClass());
        assertEquals(Set.of(Long.class, long.class, BigInteger.class), named.readTypes());
        assertEquals(Set.of(Long.class, long.class), named.writeTypes());
        assertEquals(BigInteger.TEN.pow(30), (BigInteger) named.bindReaderTo(BigInteger.class)
                .invokeExact((CharSequence) ("1" + "0".repeat(30)), 0, 31));
        assertEquals(Set.of(Long.class, long.class, BigInteger.class),
                built.construct(CountType.UNCONSTRAINED).readTypes());
        assertEquals(Set.of(Long.class, long.class), new CountAtom().readTypes());
        assertEquals(Set.of(Long.class, long.class),
                CountConstructor.builder().build().construct(CountType.UNCONSTRAINED).readTypes());
        assertNull(built.instance("other"));
    }

    @Test
    void aBuilderBuildsAConstructorOnItsOwnAndALaterRegistrationReachesOnlyALaterBuild() throws Throwable {
        AtomTypeConstructor.Builder<CountType, CountAtom> builder = CountConstructor.builder()
                .reads(BigInteger.class, BIG);
        AtomTypeConstructor<CountType, CountAtom> first = builder.build();
        CountAtom early = first.construct(CountType.UNCONSTRAINED);
        MethodHandle read = early.bindReaderTo(BigInteger.class);
        builder.writes(BigInteger.class, BIG_WRITE);
        CountAtom late = builder.build().construct(CountType.UNCONSTRAINED);
        library(CountConstructor.builder().writes(BigInteger.class, BIG_WRITE));

        assertEquals(Set.of(Long.class, long.class), early.writeTypes());
        assertEquals(Set.of(Long.class, long.class), first.construct(CountType.UNCONSTRAINED).writeTypes());
        assertEquals(Set.of(Long.class, long.class, BigInteger.class), late.writeTypes());
        assertEquals(BigInteger.TWO, (BigInteger) read.invokeExact((CharSequence) "2", 0, 1));
        assertThrows(AtomBindException.class, () -> early.bindWriterTo(BigInteger.class));
    }

    @Test
    void anAtomAndItsMethodTablesHoldOnlyFinalFields() {
        for (Class<?> type : List.of(RuntimeAtom.class, AtomMethods.class)) {
            for (Field field : type.getDeclaredFields()) {
                assertTrue(Modifier.isFinal(field.getModifiers()), type.getSimpleName() + "." + field.getName());
            }
        }
    }

    @Test
    void anotherClassesMethodsAreRefusedAndABuilderLearnsItsFamilyFromOneMakeCall() {
        @SuppressWarnings({"unchecked", "rawtypes"})
        AtomMethods<CountAtom> plain = (AtomMethods) PlainAtom.METHODS;
        assertEquals("AtomMethods[" + PlainAtom.class.getName() + "] are not " + CountAtom.class.getName() + "'s",
                assertThrows(IllegalArgumentException.class, () -> new CountAtom(plain)).getMessage());
        assertSame(CountConstructor.class, CountConstructor.builder().family());
        assertSame(CountType2Constructor.class, CountType2Constructor.builder().family());
    }

    @Test
    void aConstructorIsHeldOncePerClassAndPerRecordAndReachedByItsOwnClass() {
        AtomConstructors.Builder builder = AtomLibrary.declaredBy("test").constructors();
        assertEquals("No type constructor of class " + CountConstructor.class.getName() + " is held",
                assertThrows(IllegalArgumentException.class, () -> builder.constructor(CountConstructor.class))
                        .getMessage());
        builder.constructor(CountConstructor.builder());
        assertEquals("A type constructor of class " + CountConstructor.class.getName() + " is held already",
                assertThrows(IllegalArgumentException.class, () -> builder.constructor(CountConstructor.builder()))
                        .getMessage());
        assertSame(builder.constructor(CountConstructor.class), builder.constructor(CountConstructor.class));

        AtomLibrary.Builder twice = AtomLibrary.declaredBy("test");
        twice.constructors().constructor(CountConstructor.builder()).constructor(CountType2Constructor.builder());
        assertEquals("A type constructor of " + CountType.class.getName() + " is held already",
                assertThrows(IllegalArgumentException.class, twice::build).getMessage());
        assertEquals("No type constructor of " + CountType.class.getName() + " is held",
                assertThrows(IllegalArgumentException.class, () -> AtomLibrary.declaredBy("test").build()
                        .constructors().construct(CountType.UNCONSTRAINED)).getMessage());
    }

    /** A second constructor of the same record. */
    public static final class CountType2Constructor extends AtomTypeConstructor<CountType, CountAtom> {

        private CountType2Constructor(AtomMethods<CountAtom> methods) {
            super(CountType.class, methods);
        }

        static Builder<CountType, CountAtom> builder() {
            return builder(CountAtom.METHODS, CountType2Constructor::new);
        }

        @Override
        public CountAtom construct(CountType definition) {
            return new CountAtom(methods());
        }
    }
}
