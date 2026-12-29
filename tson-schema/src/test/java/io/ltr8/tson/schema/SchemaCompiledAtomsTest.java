package io.ltr8.tson.schema;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class SchemaCompiledAtomsTest {

    private static final String ID = "https://example.test/compiled-atoms.tn";

    private static final TextType CODE = new TextType(Optional.of(1L), Optional.of(8L), Optional.empty(),
            Optional.empty());
    private static final TextType NOTE = new TextType(Optional.empty(), Optional.of(200L), Optional.empty(),
            Optional.empty());
    private static final EnumBody BOOLEAN = new EnumBody(List.of("true", "false"));

    private static TsonSchema schema(TsonSchemaRegistry registry) {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("code", CODE);
        entries.put("note", NOTE);
        entries.put("boolean", BOOLEAN);
        return new TsonSchema(ID, List.of(), entries, registry);
    }

    private static TsonSchemaRegistry registry() {
        return new TsonSchemaRegistry(ProcessorConfig.defaults(), List.of(TsonKernel.LIBRARY));
    }

    @Test
    void aDeclarationAskedForTwiceIsOneAtom() {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        RuntimeAtom<?, ?> first = atoms.atom(CODE, Normalization.NONE).orElseThrow();

        assertSame(first, atoms.atom(CODE, Normalization.NONE).orElseThrow());
        assertSame(first, atoms.atom(CODE, Normalization.NFC).orElseThrow());
    }

    @Test
    void twoDeclarationsAreTwoAtoms() {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        assertNotSame(atoms.atom(CODE, Normalization.NONE).orElseThrow(),
                atoms.atom(NOTE, Normalization.NONE).orElseThrow());
    }

    @Test
    void equalBodiesOfTwoDeclarationsAreTwoAtoms() {
        TextType sameFacets = new TextType(Optional.of(1L), Optional.of(8L), Optional.empty(), Optional.empty());
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        assertNotSame(atoms.atom(CODE, Normalization.NONE).orElseThrow(),
                atoms.atom(sameFacets, Normalization.NONE).orElseThrow());
    }

    @Test
    void anEnumIsOneAtomPerFormItMatchesIn() {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        RuntimeAtom<?, ?> asWritten = atoms.atom(BOOLEAN, Normalization.NONE).orElseThrow();

        assertSame(asWritten, atoms.atom(BOOLEAN, Normalization.NONE).orElseThrow());
        assertNotSame(asWritten, atoms.atom(BOOLEAN, Normalization.NFKC_CASEFOLD).orElseThrow());
    }

    @Test
    void booleanIsOneAtomReadingABoolean() throws Throwable {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        RuntimeAtom<?, ?> flag = atoms.atom(BOOLEAN, Normalization.NONE).orElseThrow();

        assertSame(flag, atoms.atom(BOOLEAN, Normalization.NONE).orElseThrow());
        assertEquals(Boolean.TRUE, (Boolean) TextReads.bind(flag, Boolean.class).invokeExact((CharSequence) "true"));
    }

    @Test
    void aForkHoldsItsBasesAtoms() {
        TsonSchemaRegistry base = registry();
        TsonSchema registered = base.register(schema(base));
        RuntimeAtom<?, ?> inBase = registered.compiledAtoms().atom(CODE, Normalization.NONE).orElseThrow();

        TsonSchema copy = base.fork().get(ID).orElseThrow();

        assertNotSame(registered, copy);
        assertSame(inBase, copy.compiledAtoms().atom(CODE, Normalization.NONE).orElseThrow());
    }
}
