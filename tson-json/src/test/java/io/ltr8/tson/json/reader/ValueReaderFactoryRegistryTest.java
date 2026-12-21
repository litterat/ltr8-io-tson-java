package io.ltr8.tson.json.reader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.Tson;
import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ValueEntry;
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
        Tson tson = Tson.standard();
        Map<String, ValueReaderFactoryRegistry> modes = Map.of("tree", ValueReaderFactoryRegistry.tree(),
                "bind", ValueReaderFactoryRegistry.bind(tson.dataBindContext()));
        List<String> gaps = new ArrayList<>();
        for (String id : StandardLibraries.ALL.stream().map(TsonLibrary::id).toList()) {
            TsonSchema linked = tson.loader().loadVocabulary(id).schema();
            for (Map.Entry<String, Top> entry : linked.entries().entrySet()) {
                Top body = entry.getValue();
                if (body instanceof Alias || body instanceof Extern || body instanceof ValueEntry
                        || body instanceof IncompleteEntry) {
                    continue;
                }
                Top read = body instanceof NamespaceBody namespace ? namespace.read() : body;
                modes.forEach((mode, registry) -> {
                    try {
                        registry.resolve(StandardAtoms.VOCABULARY, read);
                    } catch (IllegalStateException gap) {
                        gaps.add(id + " " + entry.getKey() + " (" + mode + "): " + gap.getMessage());
                    }
                });
            }
        }
        assertEquals(List.of(), gaps, "a bundled body no factory backs");
    }
}
