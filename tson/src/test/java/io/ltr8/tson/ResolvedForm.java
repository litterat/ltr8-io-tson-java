package io.ltr8.tson;

import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.tson.schema.SchemaPaths;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.KernelNames;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.compiler.TsonDataParser;
import io.ltr8.tson.compiler.ast.ArrayValue;
import io.ltr8.tson.compiler.ast.CoreValue;
import io.ltr8.tson.compiler.ast.MapValue;
import io.ltr8.tson.compiler.ast.RecordValue;
import io.ltr8.tson.compiler.ast.TokenValue;

import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.Type;
import io.ltr8.tson.schema.meta.TypeChain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Comparing one resolved schema against another: what [TSON-SCHEMA] §8's output form does and does not
 * pin, stated once for everything that compares two of them.
 *
 * <p>Two callers, asking the same question of different sources: {@link ResolvedFixtureTest} compares this
 * resolver against the spec's own published {@code *-resolved.tn}, and the Class 2 conformance
 * runner compares it against a corpus vector's expected side. The normalisations below are the corpus's
 * own rule 6 and the fixtures' own {@code @doc} instruction, which are the same rule; a second copy of it
 * would be a second answer to "what is normative about a resolved schema".
 */
final class ResolvedForm {

    /**
     * A field's source position, which is this model's own ({@code RecordField.position} is {@code @Unbound}):
     * a field read back from a fixture carries none, so it is normalised away rather than compared.
     */
    private static final Pattern SOURCE_POSITION = Pattern.compile("position=Optional\\[Position\\[[^\\]]*\\]\\]");

    private ResolvedForm() {
    }

    /**
     * A bundled schema's resolved form, {@code file} by name: a test resource of its document's module, on this
     * module's test classpath through that module's {@code testResources}.
     */
    static String fixture(String file) throws IOException {
        try (InputStream in = ResolvedForm.class.getResourceAsStream("/" + file)) {
            if (in == null) {
                throw new IOException(file + " is not on the test classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * A chain's {@code supertypes}/{@code subtypes} sorted. Both are sets the representation happens to write as
     * lists, so one side's alphabetical order and another's resolution order say the same thing. Nothing else is
     * normalised; a difference anywhere else is a real one.
     *
     * <p><b>A set-typed field is compared as the ordered list it is written as</b>: [TSON-SCHEMA] §7.5 makes
     * source declaration order canonical in resolved output, for {@code enum.members},
     * {@code integer_type.members}, {@code decimal_type.members} and {@code text_type.members} alike, so two
     * resolved documents are compared as §8 writes them.
     */
    static Top canonical(Top value) {
        return value instanceof Type type
                ? TypeChain.withChain(value, type.chain().withSupertypes(type.supertypes().stream().sorted()
                        .toList()).withSubtypes(type.subtypes().stream().sorted().toList()))
                : value;
    }

    /**
     * A value reduced to what a comparison is about: canonicalised, and with this model's own source positions
     * dropped. Compared as text rather than through {@code equals} because a position appears at any
     * depth of a body -- as the type of a field, inside an argument list -- and normalising it in place would
     * mean rebuilding every body shape here.
     */
    static String rendered(Object value) {
        // A resolved form read as data holds each entry's value, and a value entry's is the value itself.
        if (SchemaPaths.isNestedMap(value)) {
            // A nested map's members are entries under their paths, each compared on its own; the map is its names.
            Object members = value instanceof io.ltr8.tson.schema.meta.ValueEntry held ? held.value() : value;
            return "!meta.schema " + ((io.ltr8.tson.schema.meta.Namespace<?>) members).keySet();
        }
        Object compared = value instanceof io.ltr8.tson.schema.meta.ValueEntry held ? held.value() : value;
        String text = String.valueOf(compared instanceof Top top ? canonical(top) : compared);
        return SOURCE_POSITION.matcher(text).replaceAll("position=Optional.empty");
    }

    /**
     * The entries a registered schema declares <em>itself</em> -- what a resolver
     * produced for that document, before an import merged anything else into its namespace -- as its resolved form
     * holds them: complete entries only, an incomplete entry and an alias of one left out.
     */
    static Map<String, Top> ownEntries(Tson tson, String id) {
        var linked = tson.bindRegistry().core().resolveLinked(id);
        String canonical = SchemaReference.parse(id).identity();
        Map<String, Top> own = new LinkedHashMap<>();
        linked.entries().forEach((name, definition) -> {
            if (linked.originOf(name).equals(canonical) && !incomplete(name, linked)) {
                own.put(name, contribution(name, definition, linked, canonical));
            }
        });
        return own;
    }

    /** Whether the entry {@code path} names is an incomplete entry, or an alias whose chain ends at one. */
    private static boolean incomplete(String path, TsonSchema linked) {
        return io.ltr8.tson.compiler.resolver.AliasChain.terminalDefinition(path, linked.entries()::get)
                .orElse(null) instanceof IncompleteEntry;
    }

    /**
     * A schema map as the document declares it: an open map is the union of what each document of the closure
     * contributes, and a document's resolved output writes its own members alone.
     */
    private static Top contribution(String name, Top definition, TsonSchema linked,
                                    String canonical) {
        if (!(definition instanceof io.ltr8.tson.schema.meta.ValueEntry entry) || !SchemaPaths.isNestedMap(entry)
                || !(entry.value() instanceof io.ltr8.tson.schema.meta.Namespace<?> members)) {
            return definition;
        }
        AnnotatedMap<String, Top> own = new AnnotatedMap<>();
        members.annotatedEntrySet().forEach(member -> {
            String path = name + "." + member.getKey().value();
            if (linked.originOf(path).equals(canonical) && !incomplete(path, linked)) {
                own.put(member.getKey().value(), contribution(path, (Top) member.getValue(), linked, canonical),
                        member.getKey().annotations());
            }
        });
        return new io.ltr8.tson.schema.meta.ValueEntry(entry.type(),
                new io.ltr8.tson.schema.meta.Namespace<>(members.type(), own));
    }


    /**
     * Annotation names a key comparison leaves out: {@code doc}, which the resolver carries from the source and
     * a fixture leaves out of its entries, being compared rather than read, and {@code application} and {@code
     * completion}, which {@link #markedApplications} and {@link #markedCompletions} compare on their own terms.
     */
    private static final Set<String> NOT_COMPARED_AT_KEYS = Set.of("doc", KernelNames.APPLICATION,
            KernelNames.COMPLETION);

    /**
     * Each schema-map key's {@code @meta.application} in a §8 resolved-schema document, as the reference's canonical text,
     * -- the instantiation each entry is (§8.2), read from the text parsed as data, a key
     * annotation being dropped when the document is bound. Compared as its parsed form, so whitespace inside the
     * argument list is free.
     */
    static Map<String, String> markedApplications(String resolvedText) {
        Map<String, String> marked = new TreeMap<>();
        for (Map.Entry<String, MapValue.MapEntry> keyed : entries(resolvedText).entrySet()) {
            String name = keyed.getKey();
            MapValue.MapEntry entry = keyed.getValue();
            entry.key().annotations().stream()
                    .filter(annotation -> annotation.name().equals(KernelNames.APPLICATION))
                    .forEach(annotation -> marked.put(name,
                            writtenApplication(annotation.value().orElseThrow().coreValue())));
        }
        return marked;
    }

    /** The same, from this resolver: the {@code @meta.application} on the keys of the schema's own entries. */
    static Map<String, String> ourApplications(Tson tson, String id) {
        var linked = tson.bindRegistry().core().resolveLinked(id);
        String canonical = SchemaReference.parse(id).identity();
        Map<String, String> marked = new TreeMap<>();
        linked.entries().keySet().forEach(name -> {
            if (linked.originOf(name).equals(canonical)) {
                linked.applicationOf(name).ifPresent(application ->
                        marked.put(name, application(application)));
            }
        });
        return marked;
    }

    /**
     * Each schema-map key's {@code @meta.completion} in a §8 resolved-schema document, as the names it lists in order,
     * read from the text parsed as data, as {@link #markedApplications} reads an application.
     */
    static Map<String, List<String>> markedCompletions(String resolvedText) {
        Map<String, List<String>> marked = new TreeMap<>();
        for (Map.Entry<String, MapValue.MapEntry> keyed : entries(resolvedText).entrySet()) {
            keyed.getValue().key().annotations().stream()
                    .filter(annotation -> annotation.name().equals(KernelNames.COMPLETION))
                    .forEach(annotation -> marked.put(keyed.getKey(),
                            writtenCompletion(annotation.value().orElseThrow().coreValue())));
        }
        return marked;
    }

    /** The same, from this resolver: the {@code @meta.completion} on the keys of the schema's own entries. */
    static Map<String, List<String>> ourCompletions(Tson tson, String id) {
        var linked = tson.bindRegistry().core().resolveLinked(id);
        String canonical = SchemaReference.parse(id).identity();
        Map<String, List<String>> marked = new TreeMap<>();
        linked.entries().keySet().forEach(name -> {
            if (linked.originOf(name).equals(canonical)) {
                linked.completionOf(name).ifPresent(completion -> marked.put(name, completion.of()));
            }
        });
        return marked;
    }

    /** A written completion, {@code { of: [capped bounded] }}, as the names it lists. */
    private static List<String> writtenCompletion(CoreValue value) {
        for (RecordValue.Field field : ((RecordValue) value).fields()) {
            if (field.name().equals("of")) {
                return ((ArrayValue) field.value().coreValue()).elements().stream()
                        .map(element -> ((TokenValue) element.coreValue()).text()).toList();
            }
        }
        throw new IllegalArgumentException("a completion states 'of': " + value);
    }

    /**
     * A written application, {@code { head: pair  arguments: [text integer] }}, as its canonical text, {@code
     * pair<text integer>}.
     */
    private static String writtenApplication(CoreValue value) {
        RecordValue application = (RecordValue) value;
        String head = "";
        List<String> arguments = List.of();
        for (RecordValue.Field field : application.fields()) {
            if (field.name().equals("head")) {
                head = ((TokenValue) field.value().coreValue()).text();
            } else if (field.name().equals("arguments")) {
                arguments = ((ArrayValue) field.value().coreValue()).elements().stream()
                        .map(element -> ((TokenValue) element.coreValue()).text()).toList();
            }
        }
        return head + "<" + String.join(" ", arguments) + ">";
    }

    /** A bound application as its canonical text, on the same terms. */
    private static String application(io.ltr8.tson.schema.meta.ApplyBody application) {
        return application.text();
    }

    /**
     * Each schema-map key's annotations in a §8 resolved-schema document, as {@code @name} or {@code
     * @name:value} -- read from the document's <em>text</em>, parsed as data.
     *
     * <p>Parsed rather than bound: a key-position annotation is dropped
     * when the document is bound, so a comparison through the value model would find none on either side.
     * Parsed rather than scanned, because an annotation value is a token and a regex over the text cannot
     * tell one from the prose inside a {@code @doc}.
     */
    static Map<String, List<String>> fixtureKeyAnnotations(String resolvedText) {
        Map<String, List<String>> keys = new TreeMap<>();
        for (Map.Entry<String, MapValue.MapEntry> keyed : entries(resolvedText).entrySet()) {
            String name = keyed.getKey();
            MapValue.MapEntry entry = keyed.getValue();
            keys.put(name, entry.key().annotations().stream()
                    .filter(annotation -> !NOT_COMPARED_AT_KEYS.contains(annotation.name()))
                    .map(annotation -> "@" + annotation.name() + annotation.value()
                            .map(value -> ":" + ((TokenValue) value.coreValue()).text()).orElse(""))
                    .sorted().toList());
        }
        return keys;
    }

    /** The same, from this resolver: the annotations on the keys of the schema's own entries. */
    static Map<String, List<String>> ourKeyAnnotations(Tson tson, String id) {
        var linked = tson.bindRegistry().core().resolveLinked(id);
        var entries = linked.entries();
        String canonical = SchemaReference.parse(id).identity();
        Map<String, List<String>> keys = new TreeMap<>();
        entries.forEach((name, definition) -> {
            if (linked.originOf(name).equals(canonical) && !incomplete(name, linked)) {
                keys.put(name, entries.getAnnotations(name).values().stream()
                        .filter(annotation -> !NOT_COMPARED_AT_KEYS.contains(annotation.name()))
                        .map(annotation -> "@" + annotation.name()
                                + annotation.value().map(value -> ":" + value).orElse(""))
                        .sorted().toList());
            }
        });
        return keys;
    }

    /**
     * Each entry's <em>value</em> annotations in a §8 resolved-schema document -- those written after {@code =>},
     * {@code doc => @meta.annotation !alias { ... }} -- as {@code @name} or {@code @name:value}, 
     * read from the document's text parsed as data. An entry's value is its body, whose Java shape has no slot for
     * them, so binding the document drops them as it drops a key's; the resolver keeps them among the entry's
     * facts.
     */
    static Map<String, List<String>> fixtureValueAnnotations(String resolvedText) {
        Map<String, List<String>> values = new TreeMap<>();
        for (Map.Entry<String, MapValue.MapEntry> keyed : entries(resolvedText).entrySet()) {
            String name = keyed.getKey();
            MapValue.MapEntry entry = keyed.getValue();
            List<String> written = entry.value().annotations().stream()
                    .filter(annotation -> !NOT_COMPARED_AT_KEYS.contains(annotation.name()))
                    .map(annotation -> "@" + annotation.name() + annotation.value()
                            .map(value -> ":" + ((TokenValue) value.coreValue()).text()).orElse(""))
                    .sorted().toList();
            if (!written.isEmpty()) {
                values.put(name, written);
            }
        }
        return values;
    }

    /** The same, from this resolver: the annotations each of the schema's own entries records on its value. */
    static Map<String, List<String>> ourValueAnnotations(Tson tson, String id) {
        var linked = tson.bindRegistry().core().resolveLinked(id);
        String canonical = SchemaReference.parse(id).identity();
        Map<String, List<String>> values = new TreeMap<>();
        linked.entries().keySet().forEach(name -> {
            if (!linked.originOf(name).equals(canonical)) {
                return;
            }
            List<String> recorded = linked.factsOf(name).annotations().values().stream()
                    .filter(annotation -> !NOT_COMPARED_AT_KEYS.contains(annotation.name()))
                    .map(annotation -> "@" + annotation.name()
                            + annotation.value().map(value -> ":" + value).orElse(""))
                    .sorted().toList();
            if (!recorded.isEmpty()) {
                values.put(name, recorded);
            }
        });
        return values;
    }

    /**
     * Every entry a §8 resolved-schema document's text states, keyed by its path from the root: a schema map nested as
     * an entry, {@code geo => !schema { address => ... }}, contributes itself and each member under its path,
     * {@code geo.address}, as the resolver's own entries are keyed.
     */
    static Map<String, MapValue.MapEntry> entries(String resolvedText) {
        Map<String, MapValue.MapEntry> entries = new LinkedHashMap<>();
        // A schema declaring nothing reads as `{}`, a brace no grammar has yet said is a map, and states no entry.
        if (new TsonDataParser(resolvedText).parseResolvedForm().root().coreValue() instanceof MapValue root) {
            addEntries(entries, "", root);
        }
        return entries;
    }

    private static void addEntries(Map<String, MapValue.MapEntry> entries, String prefix, MapValue map) {
        for (MapValue.MapEntry entry : map.entries()) {
            String path = prefix + ((TokenValue) entry.key().coreValue()).text();
            entries.put(path, entry);
            if (entry.value().typeRef().filter(t -> t.equals("schema") || t.equals(KernelNames.SCHEMA)).isPresent()
                    && entry.value().coreValue() instanceof MapValue nested) {
                addEntries(entries, path + ".", nested);
            }
        }
    }

    /**
     * A §8 resolved-schema document, bound back into the value model, read under its own header's imports -- a
     * resolved form's header is its source's ([TSON-SCHEMA] §8.1) -- and as a resolved form because this caller says
     * so: its root, tagged {@code !schema}, is read as a value of {@code meta.schema}.
     */
    static Map<String, Object> readResolved(Tson tson, String resolvedText) {
        return readResolved(tson, resolvedText, io.ltr8.tson.compiler.TsonDocumentPeek.of(resolvedText).header().imports());
    }

    /**
     * {@link #readResolved(Tson, String)} under {@code imports}, the source's own -- what a sidecar's resolved text,
     * which carries no header of its own, is read under. A source importing nothing is the kernel's, whose resolved
     * form is read under the pre-loaded kernel (§3.4). A nested map's members are keyed under their paths as well, as
     * a schema keys them ({@link SchemaPaths#withPaths}).
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> readResolved(Tson tson, String resolvedText, List<String> imports) {
        List<String> under = imports.isEmpty() ? List.of(TsonBundledSchemas.META_ID) : imports;
        return SchemaPaths.withPaths((Map<String, Object>) tson.objectReader()
                .withImports(under)
                .readAs(resolvedText, KernelNames.SCHEMA, Object.class));
    }

    /**
     * Every problem a resolved form's read reports -- {@link #readResolved(Tson, String)} as a validation, in tree
     * mode: the form validated as the value of {@code meta.schema} it is, under its own header's imports.
     */
    static List<io.ltr8.tson.base.Diagnostic> validateResolved(Tson tson, String resolvedText, String... beside) {
        List<String> imports = new java.util.ArrayList<>(
                io.ltr8.tson.compiler.TsonDocumentPeek.of(resolvedText).header().imports());
        imports.addAll(List.of(beside));
        List<io.ltr8.tson.base.Diagnostic> problems = new java.util.ArrayList<>();
        tson.treeReader().withImports(imports.isEmpty() ? List.of(TsonBundledSchemas.META_ID) : imports)
                .withDiagnostics(problems::add).readAs(resolvedText, KernelNames.SCHEMA);
        return problems;
    }
}
