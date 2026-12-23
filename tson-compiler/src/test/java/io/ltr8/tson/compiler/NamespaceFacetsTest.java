package io.ltr8.tson.compiler;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.suite.SuiteBindings;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A namespace type is an instance of the kernel's {@code namespace}, so it states that constructor's facets and
 * nothing else: a value of it is the map {@code key_type}, {@code value_type} and {@code ordered} describe, and a
 * field beside them is refused by the constructor's own vocabulary.
 */
class NamespaceFacetsTest {

    private static final String META = "https://example.test/meta-facets.tn";

    private static List<Diagnostic> link(String declarations) {
        String text = """
                !!id:"https://example.test/meta-facets.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  method => { request?: meta.ref<meta.record> }
                  %s
                }
                """.formatted(declarations);
        SchemaSource source = uri -> {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(META))) {
                return text;
            }
            throw new IllegalStateException("unexpected fetch: " + uri);
        };
        List<Diagnostic> problems = new ArrayList<>();
        BundledLibraries.registry(SuiteBindings.context(), source)
                .resolveLinked(META, problems::add);
        return problems;
    }

    private static Diagnostic refused(List<Diagnostic> problems, String... expected) {
        assertEquals(1, problems.size(), problems::toString);
        Diagnostic only = problems.getFirst();
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, only.code(), only::toString);
        for (String fragment : expected) {
            assertTrue(only.message().contains(fragment), "expected '" + fragment + "' in: " + only.message());
        }
        return only;
    }

    @Test
    void theFacetsAlonePass() {
        assertEquals(List.of(), link("""
                api     => !meta.namespace { key_type: meta.identifier  value_type: method }
                ordered => !meta.namespace { key_type: meta.identifier  value_type: method  ordered: true }
                """));
    }

    @Test
    void aFieldBesideTheFacetsIsRefused() {
        refused(link("""
                api => !meta.namespace { key_type: meta.identifier  value_type: method  extends: [x] }
                """), "'api'", "unknown field 'extends' on 'meta.namespace'");
    }

    /** {@code key_type} is required: no host supplies a namespace's key family. */
    @Test
    void theKeyFamilyIsRequired() {
        refused(link("""
                hosted => !meta.namespace { value_type: method }
                """), "'hosted'", "key_type");
    }

    /**
     * {@code meta.namespace} composes {@code meta.map}, so a namespace type is refined as a map type is, each facet by
     * its kind ([TSON-SCHEMA] §5.7), and a value of one stays finished to {@code ^}.
     */
    @Test
    void aNamespaceTypeIsRefinedByItsFacetsKinds() {
        String api = "api => !meta.namespace { key_type: meta.identifier  value_type: method  max_items: 4 }\n";
        assertEquals(List.of(), link(api + "small => !api ^ { max_items: 3 }\ntiny => !small ^ { min_items: 1 }"));
        refused(link(api + "wide => !api ^ { max_items: 5 }"), "'wide'", "max_items 5 is above");
        refused(link(api + "keyed => !api ^ { key_type: net.scheme_name }"), "'keyed'", "only restates key_type");
        refused(link("words => !meta.namespace { key_type: meta.identifier  value_type: text }\n"
                + "v => !words { a => \"x\" }\nr => !v ^ { max_items: 1 }"), "'r'",
                "finished and takes no refinement");
    }
}
