package io.ltr8.tson.schema.atom.constructor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TextReads;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.RefTypeConstructor.RefAtom;
import io.ltr8.tson.schema.atom.constructor.RefTypeConstructor.TypeRefAtom;
import io.ltr8.tson.schema.atom.constructor.RefTypeConstructor.ValueRefAtom;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.units.Quote;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class RefTypeConstructorTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private static final RefTypeConstructor REFS =
            (RefTypeConstructor) VOCABULARY.constructor(RefBody.class).orElseThrow();

    /** A kind of two members, one of them nested, as the linker indexes one. */
    private static final RefBody KIND = RefBody.of("shape").linked(true, List.of("circle", "geo.square"),
            Map.<String, Top>of("circle", TextType.UNCONSTRAINED, "geo.square", TextType.UNCONSTRAINED),
            List.of("circle", "geo.square"));

    private static final Object ORDERS = new Object();

    /** A reference to values whose closure reaches one value, and refuses every other name as the linker does. */
    private static final RefBody HANDLERS = RefBody.of("handler").linked(false, List.of(), Map.of(), List.of(),
            Optional.of((where, name) -> {
                if (name.name().equals("api.get_orders")) {
                    return ORDERS;
                }
                throw new SchemaValidationException(where + " names '" + name.name() + "', which is no handler");
            }));

    /** A reference to values linked while its schema resolves: nothing to reach. */
    private static final RefBody PENDING = RefBody.of("handler").linked(false, List.of(), Map.of(), List.of());

    private static final List<String> TEXTS = List.of("circle", "geo.square", "square", "geo", "geo.circle",
            "api.get_orders", "api.other", "x", "", ".", "a..b", "a.", "1abc", "caf" + "e\u0301", "a b", "geo .square",
            "\"circle\"", "a-b");

    /** The texts no reference is, each with the refusal every reference atom gives it, judging or not. */
    private static final Map<String, String> NO_REFERENCE = Map.of(
            "", "a reference names something, and this is empty",
            ".", "\".\" has an empty segment -- each segment between the dots is a name",
            "a..b", "\"a..b\" has an empty segment -- each segment between the dots is a name",
            "a.", "\"a.\" has an empty segment -- each segment between the dots is a name",
            "1abc", "\"1abc\" is no name: '1abc': U+0031 at index 0 cannot start an identifier -- an identifier never "
                    + "begins with a digit or a sign",
            "a b", "\"a b\" is no name: 'a b': U+0020 at index 1 cannot appear in an identifier",
            "geo .square", "\"geo \" is no name: 'geo ': U+0020 at index 3 cannot appear in an identifier",
            "\"circle\"", "\"\\u0022circle\\u0022\" is no name: '\"circle\"': U+0022 at index 0 cannot start an "
                    + "identifier");

    /** A caller's own value class, read and written through the atom. */
    record Handle(String name) {
    }

    /** What a read gives, a reference stated as {@code name} and the name it holds. */
    private static String outcome(MethodHandle read, String text) {
        return Outcome.of(() -> {
            Object value = read.invoke((CharSequence) text);
            return switch (value) {
                case TypeRef type -> "name " + type.name();
                case ValueRef<?> named -> "name " + named.name();
                default -> value;
            };
        });
    }

    /**
     * Each of {@link #TEXTS} read by {@code atom}: refused where it is no reference, else the name in NFC where
     * {@code admits} does, else refused as {@code refusal} words it.
     */
    private static void readsAsItsNames(RefAtom<?> atom, Predicate<String> admits,
            Function<String, String> refusal, List<Class<?>> targets) throws AtomBindException {
        MethodHandle natural = TextReads.bind(atom, atom.naturalType());
        for (String text : TEXTS) {
            String name = Normalization.NFC.apply(text);
            String expected = NO_REFERENCE.containsKey(text)
                    ? "AtomParseException: " + Quote.of(text) + " is no reference -- " + NO_REFERENCE.get(text)
                            + " | a reference"
                    : admits.test(name) ? "String name " + name : refusal.apply(name);
            assertEquals(expected, outcome(natural, text), text);
            for (Class<?> target : targets) {
                assertEquals(target == String.class ? expected.replaceFirst("^String name ", "String ") : expected,
                        outcome(TextReads.bind(atom, target), text), target + " " + text);
            }
        }
    }

    private static String notInTheKind(String name, List<String> members) {
        return "AtomValidationException: " + Quote.of(name) + " is not a member of this kind -- expected the name of a "
                + "type whose value IS-A 'shape', one of " + members + " | one of (" + String.join(", ", members) + ")";
    }

    @Test
    void aReferenceThatNamesTypesReadsItsNamesInBothModes() throws Throwable {
        List<String> members = List.of("circle", "geo.square");
        List<Class<?>> targets = List.of(String.class, Object.class);
        readsAsItsNames(REFS.construct(KIND), members::contains, name -> notInTheKind(name, members), targets);
        readsAsItsNames(REFS.construct(RefBody.of("shape")), name -> false, name -> notInTheKind(name, List.of()),
                targets);
        for (RefBody body : List.of(KIND, RefBody.of("shape"))) {
            RefAtom<?> judged = REFS.construct(body);
            RefAtom<?> namesOnly = REFS.namesOnly(body);
            assertInstanceOf(TypeRefAtom.class, judged);
            assertTrue(judged.judges());
            assertFalse(namesOnly.judges());
            readsAsItsNames(namesOnly, name -> true, name -> "", targets);
        }
        TypeRef circle = (TypeRef) REFS.construct(KIND).read("circle");
        assertSame(TextType.UNCONSTRAINED, circle.referent().orElseThrow());
        assertTrue(((TypeRef) REFS.namesOnly(KIND).read("circle")).referent().isEmpty());
        StringBuilder sink = new StringBuilder();
        REFS.construct(KIND).bindWriterTo(TypeRef.class).invokeExact(sink, TypeRef.of("geo.square"));
        sink.append(' ');
        REFS.construct(KIND).bindWriterTo(String.class).invokeExact(sink, "not a member");
        assertEquals("geo.square not a member", sink.toString());
    }

    @Test
    void aReferenceThatNamesValuesReadsItsNamesInBothModes() throws Throwable {
        List<Class<?>> targets = List.of(String.class, ValueRef.class);
        readsAsItsNames(REFS.construct(HANDLERS), "api.get_orders"::equals, name -> "AtomValidationException: this "
                + "reference names '" + name + "', which is no handler | the name of a value of 'handler'", targets);
        for (RefBody body : List.of(HANDLERS, PENDING)) {
            RefAtom<?> namesOnly = REFS.namesOnly(body);
            assertInstanceOf(ValueRefAtom.class, REFS.construct(body));
            assertInstanceOf(ValueRefAtom.class, namesOnly);
            readsAsItsNames(namesOnly, name -> true, name -> "", targets);
        }
        readsAsItsNames(REFS.construct(PENDING), name -> true, name -> "", targets);
        ValueRef<?> delivered = (ValueRef<?>) REFS.construct(HANDLERS).read("api.get_orders");
        assertSame(ORDERS, delivered.get());
        assertFalse(((ValueRef<?>) REFS.namesOnly(HANDLERS).read("api.get_orders")).isResolved());
        assertFalse(((ValueRef<?>) REFS.construct(PENDING).read("api.get_orders")).isResolved());
        StringBuilder sink = new StringBuilder();
        REFS.construct(HANDLERS).bindWriterTo(ValueRef.class).invokeExact(sink, ValueRef.to("api.get_orders"));
        sink.append(' ');
        REFS.construct(HANDLERS).bindWriterTo(String.class).invokeExact(sink, "anything");
        assertEquals("api.get_orders anything", sink.toString());
    }

    @Test
    void theFactsAreTheKernels() {
        TypeRefAtom types = (TypeRefAtom) REFS.construct(KIND);
        assertSame(TypeRef.class, types.naturalType());
        assertEquals(Set.of(TypeRef.class, String.class), types.readTypes());
        assertEquals(Set.of(TypeRef.class, String.class), types.writeTypes());
        ValueRefAtom values = (ValueRefAtom) REFS.construct(HANDLERS);
        assertSame(ValueRef.class, values.naturalType());
        assertEquals(Set.of(ValueRef.class, String.class), values.readTypes());
        for (RefAtom<?> atom : List.of(types, values)) {
            assertEquals(AtomCarriage.STRING, atom.carriage());
        }
        assertTrue(types.contains(TypeRef.of("circle")));
        assertFalse(types.contains(TypeRef.of("square")));
        assertEquals(types.identity(TypeRef.of("circle")), types.identity(types.read("circle")));
        assertTrue(values.contains(ValueRef.to("api.get_orders")));
        assertFalse(values.contains(ValueRef.to("api.other")));
    }

    /**
     * The kernel path: a reference to types judges, one to values is refused as a gap, and a schema document's own
     * value reads either by its names alone.
     */
    @Test
    void theKernelPathJudgesTypeReferencesAndReadsSchemaNamesAlone() {
        assertInstanceOf(TypeRefAtom.class, KernelAtoms.forType(KIND).orElseThrow());
        assertTrue(((RefAtom<?>) KernelAtoms.forType(KIND).orElseThrow()).judges());
        assertEquals("a value a schema writes at a reference-typed position ('meta.ref<" + HANDLERS.of().text()
                + ">') is not yet judged: a reference's value is judged by what its name reaches",
                assertThrows(UnsupportedOperationException.class, () -> KernelAtoms.forType(HANDLERS)).getMessage());
        assertSame(TypeRefAtom.class, KernelAtoms.inSchemaDocument(KIND).orElseThrow().getClass());
        assertSame(ValueRefAtom.class, KernelAtoms.inSchemaDocument(HANDLERS).orElseThrow().getClass());
        for (RefBody body : List.of(KIND, HANDLERS)) {
            assertFalse(((RefAtom<?>) KernelAtoms.inSchemaDocument(body).orElseThrow()).judges());
        }
        assertTrue(KernelAtoms.inSchemaDocument(TextType.UNCONSTRAINED).isEmpty());
        assertInstanceOf(TextTypeConstructor.TextAtom.class, KernelAtoms.forType(TextType.UNCONSTRAINED)
                .orElseThrow());
        assertTrue(KernelAtoms.forType(new io.ltr8.tson.schema.meta.EnumBody(List.of("a"))).isPresent());
    }

    @Test
    void aCallersClassIsBoundOnItsLibraryAndNotTheKernels() throws Throwable {
        TsonLibrary.Builder kernel = TsonKernel.builder();
        kernel.constructor(RefTypeConstructor.class)
                .reads(Handle.class, (atom, text, begin, end) -> new Handle(((ValueRefAtom) atom)
                        .read(text, begin, end).name()))
                .writes(Handle.class, (atom, sink, handle) -> sink.append(handle.name()));
        TsonLibrary handles = kernel.build();

        RuntimeAtom<?, ?> atom = handles.atoms().constructors().construct(HANDLERS);
        assertEquals(new Handle("api.get_orders"),
                (Handle) TextReads.bind(atom, Handle.class).invokeExact((CharSequence) "api.get_orders"));
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(Handle.class).invokeExact(sink, new Handle("api.x"));
        assertEquals("api.x", sink.toString());

        assertThrows(AtomBindException.class, () -> TextReads.bind(REFS.construct(HANDLERS), Handle.class));
    }
}
