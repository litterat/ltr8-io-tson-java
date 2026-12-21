package io.ltr8.tson.compiler;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.RestrictionLevel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A resolution core resolves, links and fetches under its registry's config, and holds none of its own. */
class CoreConfigTest {

    private static final String ID = "https://example.test/compound.tn";

    /** A Latin abbreviation beside a Cyrillic word: refused whole-name by the default level, admitted per segment. */
    private static final String SCHEMA = """
            !!id:"https://example.test/compound.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema { rec => { id_%s: text } }
            """.formatted(new String(Character.toChars(0x043F)));

    private static final SchemaSource SOURCE =
            uri -> uri.equals(ID) ? SCHEMA : TsonBundledSchemas.fetch(uri);

    private static TsonCompiledVocabularyRegistry coreOver(ProcessorConfig config) {
        return new TsonCompiledVocabularyRegistry(new TsonSchemaRegistry(config
                .withDataBindContext(SchemaModelNameBinder.defaultContext())
                .withSchemaAccess(SchemaAccess.of(SOURCE)), StandardLibraries.ALL));
    }

    @Test
    void aCoreLinksUnderItsRegistrysIdentifierPolicy() {
        IdentifierPolicy perSegment = IdentifierPolicy.of(RestrictionLevel.HIGHLY_RESTRICTIVE).perSegment();
        TsonCompiledVocabularyRegistry core = coreOver(ProcessorConfig.defaults().withIdentifierPolicy(perSegment));

        assertNotNull(core.resolveLinked(ID));
        assertSame(perSegment, core.identifierPolicy());
    }

    @Test
    void theSameSchemaIsRefusedUnderARegistryAtTheDefaultPolicy() {
        TsonCompiledVocabularyRegistry core = coreOver(ProcessorConfig.defaults());

        assertTrue(assertThrows(SchemaValidationException.class, () -> core.resolveLinked(ID)).getMessage()
                .contains("mixes the scripts"));
    }

    /** A schema the caller resolved itself is linked under the registry's policy too, the default holding nothing. */
    @Test
    void registeringAResolvedSchemaLinksItUnderItsRegistrysIdentifierPolicy() {
        TsonResolvedSchema compound = new TsonResolvedSchema("https://example.test/resolved.tn", List.of(),
                Map.of("id_" + new String(Character.toChars(0x043F)), TextType.UNCONSTRAINED));
        IdentifierPolicy perSegment = IdentifierPolicy.of(RestrictionLevel.HIGHLY_RESTRICTIVE).perSegment();

        assertNotNull(coreOver(ProcessorConfig.defaults().withIdentifierPolicy(perSegment)).register(compound));
        TsonCompiledVocabularyRegistry atTheDefault = coreOver(ProcessorConfig.defaults());
        assertTrue(assertThrows(SchemaValidationException.class, () -> atTheDefault.register(compound)).getMessage()
                .contains("mixes the scripts"));
    }

    @Test
    void aCoreResolvesUnderItsRegistrysLimits() {
        LimitsPolicy limits = LimitsPolicy.defaults().withMaxDepth(17);
        TsonCompiledVocabularyRegistry core = coreOver(ProcessorConfig.defaults().withLimits(limits));

        assertSame(limits, core.limits());
    }

    @Test
    void theStandardLibraryFactoryBuildsItsRegistryUnderTheConfigItIsGiven() {
        ProcessorConfig config = ProcessorConfig.defaults()
                .withIdentifierPolicy(IdentifierPolicy.of(RestrictionLevel.HIGHLY_RESTRICTIVE).perSegment());

        assertSame(config, TsonCompiledVocabularyRegistry.withStandardLibrary(config).schemaRegistry().config());
    }
}
