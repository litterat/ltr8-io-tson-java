package io.ltr8.tson.json.reader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.Tson;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ValueReaderFactoryRegistryTest {

    /**
     * Every body a bundled schema's entry is compiled through a factory with has one, in every mode, so none of them
     * is a gap: an atom family a library leaves undeclared is named here, not met as an {@code ErrorReader} at read.
     */
    @Test
    void every_bundled_body_dispatched_to_a_factory_has_one() {
        Tson tson = BundledTson.of();
        Map<String, ValueReaderFactoryRegistry> modes = Map.of("tree", ValueReaderFactoryRegistry.tree(),
                "bind", ValueReaderFactoryRegistry.bind(tson.dataBindContext()));
        List<String> gaps = new ArrayList<>();
        for (String id : BundledLibraries.LIBRARIES.stream().map(TsonLibrary::id).toList()) {
            TsonSchema linked = tson.loader().loadVocabulary(id).schema();
            for (Map.Entry<String, Top> entry : linked.asSchemaValue().entrySet()) {
                Top body = entry.getValue();
                if (body instanceof Alias || body instanceof Extern || body instanceof ValueEntry
                        || body instanceof IncompleteEntry) {
                    continue;
                }
                Top read = body instanceof NamespaceBody namespace ? namespace.read() : body;
                modes.forEach((mode, registry) -> {
                    try {
                        registry.resolve(BundledLibraries.VOCABULARY, read);
                    } catch (IllegalStateException gap) {
                        gaps.add(id + " " + entry.getKey() + " (" + mode + "): " + gap.getMessage());
                    }
                });
            }
        }
        assertEquals(List.of(), gaps, "a bundled body no factory backs");
    }
}
