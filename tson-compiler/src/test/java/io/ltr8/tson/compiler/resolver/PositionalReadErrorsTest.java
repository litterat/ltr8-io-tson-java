package io.ltr8.tson.compiler.resolver;

import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.compiler.TestDocuments;
import io.ltr8.tson.compiler.Position;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.compiler.TsonCompiledSchemaRegistry;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.ast.schema.SchemaMap;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.compiler.AsLinked;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The end-to-end stripe: a missing-required-field {@link ReadException} carries enough for a
 * caller to report both where the offending record sits in the <em>data</em> source and where the
 * field was <em>declared</em> in the <em>schema</em> source -- proving {@link
 * TsonSchemaParser#declarationPositions()}, {@link Top#position()}, and every real
 * {@code TsonEvent}'s own {@code position()} (the data side -- there's no separate position
 * side-table on this path anymore, {@link TsonReadContext#position()} reflects whichever event the
 * stream most recently produced) genuinely connect end to end, not just that each piece compiles in
 * isolation.
 *
 * <p>Deliberately narrow, matching this stripe's own scope: only the fresh-record-construction
 * resolution path is exercised (a schema with no supertypes/refinement/instances at all), and only
 * the missing-required-field failure mode.
 */
class PositionalReadErrorsTest {

    private static int lineOf(String source, String needle) {
        int index = source.indexOf(needle);
        assertTrue(index >= 0, "expected to find '" + needle + "' in the source text");
        return (int) source.substring(0, index).chars().filter(c -> c == '\n').count() + 1;
    }

    private static TsonCompiledSchema compile(TsonSchema linkedSchema) {
        TsonCompiledVocabularyRegistry core = new TsonCompiledVocabularyRegistry(SchemaModelNameBinder.defaultContext());
        return TsonCompiledSchemaRegistry.tree(core).compile(linkedSchema);
    }

    @Test
    void missingRequiredFieldErrorCarriesBothDataAndSchemaLocations() {
        String schemaSource = """
                !!id:"https://tson.io/test-suite/scratch/position-demo.tn"
                !!import:"https://tson.io/test-suite/scratch/fake-meta.tn"
                !schema {
                  placeholder => {}

                  my_record => {
                    value: placeholder
                  }
                }
                """;
        TsonSchemaParser schemaParser = new TsonSchemaParser(schemaSource);
        SchemaDocument schemaDocument = schemaParser.parseSchemaDocument();
        Map<SchemaMap.Declaration, Position> declarationPositions = schemaParser.declarationPositions();

        Map<String, Top> entries = new LinkedHashMap<>();
        DefinitionResolver resolver = new DefinitionResolver(StandardAtoms.VOCABULARY,
                (type, value) -> { throw new UnsupportedOperationException("not exercised by this test"); },
                name -> null, entries::get);

        SchemaMap.Declaration placeholderDeclaration = schemaDocument.body().declarations().get("placeholder");
        entries.put("placeholder", resolver.resolve(placeholderDeclaration));

        SchemaMap.Declaration myRecordDeclaration = schemaDocument.body().declarations().get("my_record");
        Position myRecordPosition = declarationPositions.get(myRecordDeclaration);
        entries.put("my_record", resolver.resolve(myRecordDeclaration, Optional.of(myRecordPosition)));

        TsonResolvedSchema schema = new TsonResolvedSchema("test-schema", List.of(),
                AnnotatedMap.of(entries), false, Map.of(),
                Map.of("my_record", resolver.factsOf("my_record")));
        TsonCompiledSchema compiled = compile(AsLinked.of(schema));

        String dataSource = "{}";
        TsonReadContext ctx = TestDocuments.document(dataSource);
        ReadException thrown = assertThrows(ReadException.class,
                () -> compiled.get("my_record").read(ctx));

        assertTrue(thrown.getMessage().contains("value"), thrown.getMessage());

        SourcePosition dataPosition = thrown.diagnostic().dataPosition().orElseThrow();
        assertEquals(new Position(lineOf(dataSource, "{"), 1, 0), dataPosition);

        assertEquals(Optional.of("/my_record/value"), thrown.diagnostic().schemaPointer(),
                "the missing field itself, reached from the record that declares it");
        assertTrue(thrown.diagnostic().schemaPosition().isPresent());
        SourcePosition schemaPosition = thrown.diagnostic().schemaPosition().get();
        assertEquals(lineOf(schemaSource, "my_record"), schemaPosition.line());

        String enriched = thrown.getMessage() + " (data at line " + dataPosition.line()
                + ", schema declared at line " + schemaPosition.line() + ")";
        assertEquals("missing required field 'value' for 'my_record' (data at line 1, schema declared at line 6)",
                enriched);
    }
}
