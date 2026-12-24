package io.ltr8.tson.schema;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.schema.atom.CompiledAtom;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void aDeclarationAskedForTwiceIsOneCompiledAtom() {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        CompiledAtom first = atoms.forRead(CODE, Normalization.NONE).orElseThrow();

        assertSame(first, atoms.forRead(CODE, Normalization.NONE).orElseThrow());
        assertSame(first, atoms.forType(CODE).orElseThrow());
        assertSame(first, atoms.forEntry("code", CODE, Normalization.NFC).orElseThrow());
        assertSame(CODE, first.definition());
    }

    @Test
    void twoDeclarationsAreTwoCompiledAtoms() {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        assertNotSame(atoms.forType(CODE).orElseThrow(), atoms.forType(NOTE).orElseThrow());
    }

    @Test
    void equalBodiesOfTwoDeclarationsAreTwoCompiledAtoms() {
        TextType sameFacets = new TextType(Optional.of(1L), Optional.of(8L), Optional.empty(), Optional.empty());
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        assertNotSame(atoms.forType(CODE).orElseThrow(), atoms.forType(sameFacets).orElseThrow());
    }

    @Test
    void anEnumIsOneCompiledAtomPerFormItMatchesIn() {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        CompiledAtom asWritten = atoms.forRead(BOOLEAN, Normalization.NONE).orElseThrow();

        assertSame(asWritten, atoms.forRead(BOOLEAN, Normalization.NONE).orElseThrow());
        assertNotSame(asWritten, atoms.forRead(BOOLEAN, Normalization.NFKC_CASEFOLD).orElseThrow());
    }

    @Test
    void booleanReadByItsEntryIsAnotherCompiledAtomThanItsBody() {
        CompiledAtoms atoms = schema(registry()).compiledAtoms();

        CompiledAtom entry = atoms.forEntry("boolean", BOOLEAN, Normalization.NONE).orElseThrow();

        assertSame(entry, atoms.forEntry("boolean", BOOLEAN, Normalization.NONE).orElseThrow());
        assertNotSame(entry, atoms.forRead(BOOLEAN, Normalization.NONE).orElseThrow());
        assertTrue(entry.parser().boundTo(Boolean.class).isPresent());
    }

    @Test
    void aForkHoldsItsBasesCompiledAtoms() {
        TsonSchemaRegistry base = registry();
        TsonSchema registered = base.register(schema(base));
        CompiledAtom inBase = registered.compiledAtoms().forType(CODE).orElseThrow();

        TsonSchema copy = base.fork().get(ID).orElseThrow();

        assertNotSame(registered, copy);
        assertSame(inBase, copy.compiledAtoms().forType(CODE).orElseThrow());
    }
}
