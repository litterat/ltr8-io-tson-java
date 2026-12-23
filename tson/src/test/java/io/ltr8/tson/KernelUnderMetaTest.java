package io.ltr8.tson;

import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.http.TsonHttp;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.schema.SchemaPaths;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.uuid.TsonUuid;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.KernelNames;
import io.ltr8.tson.internet.schema.Ipv4Type;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.uuid.schema.UuidType;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import io.ltr8.tson.docs.TsonDocs;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bundled documents' roots hold the vocabulary an author writes and their machinery sits under a map of each
 * document's own name ([TSON-SCHEMA] §9): meta.tn, the kernel, holds its wait cycle's closure and the
 * concepts that go with it under the open {@code meta}; numeric.tn, binary.tn, temporal.tn and net.tn each import the
 * kernel alone and declare their constructors under {@code numeric}, {@code binary}, {@code temporal} and {@code net};
 * docs.tn imports the kernel alone and declares the documentation annotations at its root; core.tn imports the
 * libraries but temporal.tn and declares nothing; and a schema importing a
 * document reserves its map names and its roots' names. The processor is composed with temporal.tn's library, which
 * only one that names it serves.
 */
class KernelUnderMetaTest {

    private static final String DOCS = TsonDocs.LIBRARY.id();

    private static List<Diagnostic> problems(String body) {
        return problems("https://tson.io/2027/41/io/ltr8/test/libraries.tn", body);
    }

    private static List<Diagnostic> problems(String imported, String body) {
        return problems(List.of(imported), body);
    }

    private static List<Diagnostic> problems(List<String> imported, String body) {
        StringBuilder imports = new StringBuilder();
        imported.forEach(id -> imports.append("!!import:\"").append(id).append("\"\n"));
        return BundledTson.of().validateSchema("""
                !!id:"https://example.test/k.tn"
                %s!schema {
                %s
                }
                """.formatted(imports, body));
    }

    private static TsonSchema linked(String id) {
        return BundledTson.of().schemaRegistry().get(id).orElseThrow();
    }

    /**
     * The roots hold the vocabulary an author writes, and the machinery is under nested maps: the kernel's under
     * {@code meta}, {@code atom} and {@code unicode}, the libraries' constructors under {@code numeric}, {@code
     * binary}, {@code temporal}, {@code net} and {@code http}. uuid.tn declares no map, so its constructor is at its
     * root beside its instance.
     */
    @Test
    void theRootsHoldTheCommonVocabulary() {
        assertEquals(Set.of("void", "boolean", "text", "regex", "doc", "enum", "set", "schema"),
                rootNames(TsonBundledSchemas.META_ID));
        assertEquals(Set.of("meta", "atom", "unicode"), mapNames(TsonBundledSchemas.META_ID));
        assertEquals(Set.of("bytes"), rootNames(TsonBinary.ID));
        assertEquals(Set.of("binary"), mapNames(TsonBinary.ID));
        assertEquals(Set.of("number", "rational", "complex", "integer", "int8", "int16", "int32", "int64", "int128",
                "int256",
                "uint8", "uint16", "uint32", "uint64", "uint128", "uint256", "float32", "float64"),
                rootNames(TsonNumeric.ID));
        assertEquals(Set.of("date", "time", "datetime", "duration", "period"), rootNames(TsonTemporal.ID));
        assertEquals(Set.of("email", "ipv4", "ipv6", "cidr4", "cidr6", "mac", "hostname", "host",
                "uri_reference", "uri", "iri_reference", "iri"), rootNames(TsonInternet.ID));
        assertEquals(Set.of("uuid_type", "uuid"), rootNames(TsonUuid.ID));
        assertEquals(Set.of("media_type"), rootNames(TsonHttp.ID));
        assertEquals(Set.of("deprecated", "title", "comment", "examples"), rootNames(DOCS));
        assertEquals(Set.of(), mapNames(DOCS));
        assertEquals(Set.of(), rootNames(TsonBundledSchemas.CORE_ID));
        assertEquals(Set.of(), mapNames(TsonBundledSchemas.CORE_ID));

        TsonSchema core = linked(TsonBundledSchemas.CORE_ID);
        assertEquals(SchemaReference.parse(TsonUuid.ID).identity(), core.originOf("uuid_type"));
        assertEquals(SchemaReference.parse(TsonHttp.ID).identity(), core.originOf("http.media_type_type"));
        assertEquals(SchemaReference.parse(TsonNumeric.ID).identity(), core.originOf("int32"));
        assertFalse(core.entries().containsKey("temporal.date_type") || core.entries().containsKey("date"),
                "core.tn's closure holds no temporal.tn entry");
        assertEquals(SchemaReference.parse(TsonBinary.ID).identity(), core.originOf("binary.bytes_type"));
        assertEquals(SchemaReference.parse(TsonBinary.ID).identity(), core.originOf("bytes"));
        assertFalse(core.isKernel("numeric.decimal_type") || core.isKernel("uuid_type")
                || core.isKernel("binary.bytes_type") || core.isKernel("bytes"));
        TsonSchema kernel = linked(TsonBundledSchemas.META_ID);
        assertTrue(kernel.entries().containsKey("meta.type_ref") && kernel.entries().containsKey("meta.map")
                && kernel.entries().containsKey("atom.ordering"));
    }

    /** A library imports the kernel alone: a schema importing one sees its names and the kernel's, and no other's. */
    @Test
    void aLibraryImportedAloneBringsItsOwnNamesAndTheKernels() {
        assertEquals(List.of(), problems(TsonTemporal.ID, "event => { at: date  label: text }"));
        assertFalse(problems(TsonTemporal.ID, "count => { n: int32 }").isEmpty());
        assertFalse(problems(TsonNumeric.ID, "who => { id: uuid }").isEmpty());
        assertEquals(List.of(), problems(TsonNumeric.ID, "date => { day: uint8  month: uint8 }"),
                "temporal.tn's root names are free to a schema that does not import it");
        assertEquals(List.of(), problems(List.of(TsonNumeric.ID, TsonInternet.ID, TsonUuid.ID),
                "host_load => { at: host  load: float64  id: uuid }"));
    }

    /**
     * {@code uuid} and {@code media_type} are uuid.tn's and http.tn's, not net.tn's: a schema importing net.tn alone
     * names neither and may declare both names and the map {@code http} itself, and one importing either document
     * alone, or the tests' document, which imports both, writes them.
     */
    @Test
    void theUuidAndMediaTypeFamiliesAreTheirOwnDocumentsAndNotNetTns() {
        String net = TsonInternet.ID;
        assertFalse(problems(net, "who => { id: uuid }").isEmpty(), "a net.tn-only schema has no uuid");
        assertFalse(problems(net, "page => { type: media_type }").isEmpty(), "a net.tn-only schema has no media_type");
        assertFalse(problems(net, "json => !http.media_type_type { suffixes: [json] }").isEmpty());
        assertEquals(List.of(), problems(net, """
                uuid       => { hex: text }
                media_type => { type: text  subtype: text }
                http       => { n: meta.count }
                """), "a net.tn-only schema may declare the names itself");
        assertEquals(List.of(), problems(TsonUuid.ID, """
                who => { id: uuid }
                v4  => !uuid ^ { version: 4 }
                """));
        assertEquals(List.of(), problems(TsonHttp.ID, """
                page => { type: media_type }
                json => !http.media_type_type { suffixes: [json] }
                """));
        assertEquals(List.of(), problems(BundledLibraries.TEST_ID, """
                page => { id: uuid  type: media_type }
                json => !http.media_type_type { suffixes: [json] }
                """));
        for (String imported : List.of(TsonHttp.ID, BundledLibraries.TEST_ID)) {
            assertFalse(problems(imported, "http => { n: meta.count }").isEmpty(), imported);
        }
    }

    /**
     * The documentation annotations are docs.tn's: a schema importing it alone writes them, one importing the kernel
     * alone has none of them and may declare the names itself, and one importing the tests' document reaches them
     * through its import of docs.tn.
     */
    @Test
    void theDocumentationAnnotationsAreDocsTns() {
        String annotated = """
                @title:"Order" @comment:"Kept for the 2026 importers."
                order => {
                  @deprecated
                  @examples:["A-100" "B-205"]
                  sku: text
                }
                """;
        assertEquals(List.of(), problems(DOCS, annotated));
        assertEquals(List.of(), problems(BundledLibraries.TEST_ID, annotated));
        String kernel = TsonBundledSchemas.META_ID;
        for (String annotation : List.of("@title:\"Order\"", "@deprecated", "@comment:\"x\"", "@examples:[\"x\"]")) {
            assertFalse(problems(kernel, annotation + " order => { sku: text }").isEmpty(), annotation);
        }
        assertEquals(List.of(), problems(kernel, """
                title      => { text: text }
                deprecated => { since: text }
                """), "a kernel-only schema may declare the names itself");
        assertEquals(SchemaReference.parse(DOCS).identity(), linked(BundledLibraries.TEST_ID).originOf("title"));
    }

    /** No bundled document declares {@code read_only} or {@code write_only}, the tests' document's closure included. */
    @Test
    void noBundledDocumentDeclaresReadOnlyOrWriteOnly() {
        for (String annotation : List.of("@read_only", "@write_only")) {
            assertFalse(problems("order => { " + annotation + " id: text }").isEmpty(), annotation);
            assertFalse(problems(annotation + " order => { id: text }").isEmpty(), annotation);
        }
    }

    /** The maps a document declares at its root. */
    private static Set<String> mapNames(String id) {
        TsonSchema linked = linked(id);
        String own = SchemaReference.parse(id).identity();
        Set<String> names = new java.util.TreeSet<>();
        linked.entries().forEach((name, value) -> {
            if (linked.originOf(name).equals(own) && !SchemaPaths.isPath(name) && SchemaPaths.isNestedMap(value)) {
                names.add(name);
            }
        });
        return names;
    }

    /** The names a document declares at its root, its own maps aside. */
    private static Set<String> rootNames(String id) {
        TsonSchema linked = linked(id);
        String own = SchemaReference.parse(id).identity();
        Set<String> names = new java.util.TreeSet<>();
        linked.entries().forEach((name, value) -> {
            if (linked.originOf(name).equals(own) && !SchemaPaths.isPath(name) && !SchemaPaths.isNestedMap(value)) {
                names.add(name);
            }
        });
        return names;
    }

    /**
     * The kernel's {@code meta} is open: a schema contributing a member sees one map, the union of the kernel's members
     * and its own, each keeping its declaring document.
     */
    @Test
    void metaIsOneOpenNamespaceAcrossItsContributors() {
        TsonSchema linked = BundledTson.of().resolve("""
                !!id:"https://example.test/contributes.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { meta => !schema { code_type => unicode.text_type & { max_length?: = 4 } } }
                """);
        Namespace<?> members = (Namespace<?>) ((ValueEntry) linked.entries().get("meta")).value();
        assertTrue(members.containsKey("record") && members.containsKey("code_type"), members.keySet()::toString);
        assertEquals(SchemaReference.parse(TsonBundledSchemas.META_ID).identity(), linked.originOf("meta.record"));
        assertTrue(linked.isKernel("meta.record"));
        assertFalse(linked.isKernel("meta.code_type"));
    }

    /**
     * numeric.tn and net.tn declare their constructors under maps of their own, {@code numeric} and {@code net}, which
     * the kernel does not declare: an importer sees one map per path, each member keeping its declaring document, and
     * every schema reserves the kernel's map names.
     */
    @Test
    void aLibrarysMapIsItsOwn() {
        TsonSchema core = linked(BundledLibraries.TEST_ID);
        Namespace<?> numeric = (Namespace<?>) ((ValueEntry) core.entries().get("numeric")).value();
        assertTrue(numeric.containsKey("integer_type") && numeric.containsKey("decimal_type"),
                numeric.keySet()::toString);
        assertFalse(core.isKernel("numeric.integer_type") || core.isKernel("integer"));
        assertEquals(SchemaReference.parse(TsonNumeric.ID).identity(), core.originOf("numeric.integer_type"));
        assertFalse(core.isKernel("net.iri_type"));
        assertEquals(SchemaReference.parse(TsonInternet.ID).identity(), core.originOf("net.iri_type"));
        assertEquals(SchemaReference.parse(TsonNumeric.ID).identity(), core.originOf("numeric.decimal_type"));
        assertEquals(SchemaReference.parse(TsonInternet.ID).identity(), core.originOf("net.uri_type"));
        for (String map : List.of("atom", "unicode")) {
            assertFalse(problems(TsonTemporal.ID, map + " => { n: meta.count }").isEmpty(), map);
        }
        for (String map : List.of("numeric", "binary")) {
            assertEquals(List.of(), problems(TsonTemporal.ID, map + " => { n: meta.count }"), map + " is no kernel map");
        }
    }

    /** The machinery's names are free at a schema's root, the bundled ones being paths. */
    @Test
    void aSchemaImportingCoreDeclaresTheMachinerysNames() {
        assertEquals(List.of(), problems("""
                record     => { id: uuid }
                map        => { m: {text => int32} }
                namespace  => [text]
                template   => !enum [a b]
                type_ref  => { k: text }
                bounded    => !integer ^ { min: 0  max: 9 }
                value      => { v: int32 }
                enum_type  => { u: uuid }
                identifier => !text ^ { min_length: 1 }
                core       => { c: text }
                """));
    }

    /** The common vocabulary is at the roots, so a schema importing it may not declare those names. */
    @Test
    void theCommonVocabularyIsReservedAtTheRoot() {
        for (String name : List.of("integer", "boolean", "text", "bytes", "doc", "enum", "set", "iri", "uuid",
                "uuid_type", "media_type", "int32", "title", "meta", "numeric", "binary", "net", "http")) {
            assertFalse(problems(name + " => { x: uuid }").isEmpty(), name);
        }
    }

    /**
     * The kernel declares no {@code net}: the IRI family is net.tn's ([TSON-SCHEMA] §9), so its names and the map's
     * are free to a schema whose closure holds no net.tn, and an IRI is written by importing net.tn or the tests' document.
     */
    @Test
    void theIriFamilyIsNetTnsAndNotTheKernels() {
        String kernel = TsonBundledSchemas.META_ID;
        assertFalse(problems(kernel, "page => { href: iri }").isEmpty(), "a kernel-only schema has no iri");
        assertFalse(problems(kernel, "page => { href: iri_reference }").isEmpty());
        assertFalse(problems(kernel, "web => !net.iri_type { schemes: [https] }").isEmpty());
        assertEquals(List.of(), problems(kernel, "net => { n: meta.count }"), "net is no kernel map");
        assertEquals(List.of(), problems(kernel, "iri => { scheme: text  rest: text }"));
        for (String imported : List.of(TsonInternet.ID, BundledLibraries.TEST_ID)) {
            assertEquals(List.of(), problems(imported, """
                    page => { href: iri  rel?: iri_reference }
                    web  => !iri ^ { schemes: [https] }
                    """), imported);
            assertFalse(problems(imported, "net => { n: meta.count }").isEmpty(), imported);
        }
    }

    /**
     * The kernel declares no number but {@code meta.count}: the integer family is numeric.tn's ([TSON-SCHEMA] §9), so
     * its names and the map {@code numeric} are free to a schema whose closure holds no numeric.tn, and an integer is
     * written by importing numeric.tn or the tests' document.
     */
    @Test
    void theIntegerFamilyIsNumericTnsAndNotTheKernels() {
        String kernel = TsonBundledSchemas.META_ID;
        assertFalse(problems(kernel, "tally => { n: integer }").isEmpty(), "a kernel-only schema has no integer");
        assertFalse(problems(kernel, "tally => { n: int64 }").isEmpty(), "a kernel-only schema has no int64");
        assertFalse(problems(kernel, "pct => !numeric.integer_type { max: 100 }").isEmpty());
        assertEquals(List.of(), problems(kernel, """
                integer => !meta.count ^ { max: 1000 }
                int64   => { high: integer  low: integer }
                numeric => !schema { integer_type => { digits: text } }
                """), "a kernel-only schema may declare the names and the map itself");
        for (String imported : List.of(TsonNumeric.ID, BundledLibraries.TEST_ID)) {
            assertEquals(List.of(), problems(imported, """
                    age  => !integer ^ { min: 0  max: 150 }
                    row  => { id: int64  age: age }
                    pct  => !numeric.integer_type { min: 0  max: 100 }
                    """), imported);
            assertFalse(problems(imported, "integer => { n: meta.count }").isEmpty(), imported);
            assertFalse(problems(imported, "numeric => { n: meta.count }").isEmpty(), imported);
        }
    }

    /**
     * The kernel declares no {@code bytes}: the octet-sequence family is binary.tn's ([TSON-SCHEMA] §9), so its names
     * and the map {@code binary} are free to a schema whose closure holds no binary.tn, and an octet sequence is
     * written by importing binary.tn or the tests' document.
     */
    @Test
    void theBytesFamilyIsBinaryTnsAndNotTheKernels() {
        String kernel = TsonBundledSchemas.META_ID;
        assertFalse(problems(kernel, "blob => { data: bytes }").isEmpty(), "a kernel-only schema has no bytes");
        assertFalse(problems(kernel, "hex => !binary.bytes_type { encoding: HEX }").isEmpty());
        assertEquals(List.of(), problems(kernel, """
                bytes  => !text ^ { max_length: 64 }
                binary => !schema { bytes_type => { octets: [meta.count] } }
                blob   => { data: bytes  raw: binary.bytes_type }
                """), "a kernel-only schema may declare the names and the map itself");
        for (String imported : List.of(TsonBinary.ID, BundledLibraries.TEST_ID)) {
            assertEquals(List.of(), problems(imported, """
                    digest => !bytes ^ { length: 32 }
                    hex    => !binary.bytes_type { encoding: HEX  max_length: 16 }
                    blob   => { data: bytes  sum: digest  tag: hex }
                    """), imported);
            assertFalse(problems(imported, "bytes => { n: meta.count }").isEmpty(), imported);
            assertFalse(problems(imported, "binary => { n: meta.count }").isEmpty(), imported);
        }
    }

    /** binary.tn imports the kernel alone, its length facets the kernel's counts, so it resolves over the kernel. */
    @Test
    void theBinaryLibraryStandsOnTheKernelAlone() {
        assertEquals(List.of(SchemaReference.parse(TsonBundledSchemas.META_ID).identity()),
                io.ltr8.tson.compiler.TsonDocumentPeek.of(TsonBinary.LIBRARY.text()).header()
                        .imports().stream().map(id -> SchemaReference.parse(id).identity()).toList());
        Tson binaryOnly = Tson.builder().library(TsonBinary.LIBRARY).build();
        TsonSchema binary = binaryOnly.schemaRegistry().get(TsonBinary.ID).orElseThrow();
        RecordBody bytesType = (RecordBody) binary.entries().get("binary.bytes_type");
        assertEquals(io.ltr8.tson.schema.meta.TypeRef.of("meta.count"), bytesType.fields().get("length").type());
        assertEquals(List.of(), binaryOnly.validateSchema("""
                !!id:"https://example.test/b.tn"
                !!import:"https://tson.io/2027/41/m/binary.tn"
                !schema { digest => !bytes ^ { length: 32 }  row => { sum: digest  raw: bytes } }
                """));
    }

    /**
     * numeric.tn imports the kernel alone and types its integer facets by its own {@code integer}, so it resolves
     * under a processor holding the kernel and numeric.tn and nothing else.
     */
    @Test
    void theNumericLibraryStandsOnTheKernelAlone() {
        assertEquals(List.of(SchemaReference.parse(TsonBundledSchemas.META_ID).identity()),
                io.ltr8.tson.compiler.TsonDocumentPeek.of(TsonNumeric.LIBRARY.text()).header()
                        .imports().stream().map(id -> SchemaReference.parse(id).identity()).toList());
        Tson numericOnly = Tson.builder().library(TsonNumeric.LIBRARY).build();
        TsonSchema numeric = numericOnly.schemaRegistry().get(TsonNumeric.ID).orElseThrow();
        RecordBody size = (RecordBody) numeric.entries().get("numeric.integer_size");
        assertEquals(io.ltr8.tson.schema.meta.TypeRef.of("integer"), size.fields().get("bits").type());
        assertEquals(List.of("integer"), TypeChain.supertypesOf(numeric.entries().get("int64")));
        assertEquals(List.of(), numericOnly.validateSchema("""
                !!id:"https://example.test/n.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !schema { age => !integer ^ { min: 0 }  row => { id: int64  age: age } }
                """));
    }

    /** core.tn imports no temporal.tn, so its names and its map's name are free to a schema importing core alone. */
    @Test
    void aSchemaImportingCoreAloneMayDeclareTemporalTnsNames() {
        assertEquals(List.of(), problems(TsonBundledSchemas.CORE_ID, "date => { day: uint8  month: uint8  year: int32 }"));
        assertEquals(List.of(), problems(TsonBundledSchemas.CORE_ID, "temporal => { era: text }"));
        assertFalse(problems(List.of(TsonBundledSchemas.CORE_ID, TsonTemporal.ID), "date => { day: uint8 }").isEmpty());
    }

    /** {@code enum} is at the kernel's root, so an enumeration applies it bare, and there is no {@code meta.enum}. */
    @Test
    void anEnumIsAppliedBare() {
        assertEquals(List.of(), problems("role => !enum [admin member guest]"));
        assertFalse(problems("role => !meta.enum [admin member guest]").isEmpty());
    }

    /** A value declaring {@code meta} is no schema map, and collides with the kernel's. */
    @Test
    void aSchemaDeclaringMetaAsAnythingButASchemaMapCollides() {
        assertFalse(problems("meta => { id: uuid }").isEmpty());
    }

    /** A member a schema contributes to {@code meta} collides with a kernel member of the same path. */
    @Test
    void aContributedMemberCollidesWithTheKernelsOfOnePath() {
        assertFalse(problems("meta => !schema { record => { id: uuid } }").isEmpty());
        assertFalse(problems("meta => !schema { map => { id: uuid } }").isEmpty());
    }

    /**
     * A schema may contribute an incomplete entry or a constructor to {@code meta}, and an ordinary declaration names
     * it by its path.
     */
    @Test
    void aSchemaContributesAConstructorToMeta() {
        assertEquals(List.of(), problems("""
                meta  => !schema { short_list => !meta.array ^ { max_items: 16 } }
                names => !meta.short_list { element_type: text }
                """));
        assertEquals(List.of(), problems("""
                meta => !schema { pick_type => meta.atom & atom.specification & { picks?: meta.count } }
                """));
    }

    /** A bare constructor names nothing: there is no lexical scope reaching into a map. */
    @Test
    void aBareKernelConstructorIsUnresolved() {
        assertFalse(problems("pct => !count_type { max: 100 }").isEmpty());
        assertEquals(List.of(), problems("pct => !meta.count_type { max: 100 }"));
        assertFalse(problems("pct => !integer_type { min: 0  max: 100 }").isEmpty());
        assertEquals(List.of(), problems("pct => !numeric.integer_type { min: 0  max: 100 }"));
    }

    /** {@code integer} is numeric.tn's root entry, and a refinement of it names it bare. */
    @Test
    void aRefinementNamesTheKernelsInstanceBare() {
        TsonSchema schema = BundledTson.of().resolve("""
                !!id:"https://example.test/r.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { small => !integer ^ { min: 0 } }
                """);
        assertEquals(List.of("integer"), TypeChain.supertypesOf(schema.entries().get("small")));
    }

    /** The annotation types are at their documents' roots, so an annotation is written bare. */
    @Test
    void anAnnotationIsWrittenBare() {
        assertEquals(List.of(), problems("""
                @doc:"a record" a => { x: text }
                @atom.numeric b => int32
                """));
    }

    /** A schema importing the kernel alone has its common vocabulary, every sugar form and the references. */
    @Test
    void aSchemaImportingTheKernelAloneHasItsVocabularyAndSugar() {
        String kernel = TsonBundledSchemas.META_ID;
        assertEquals(List.of(), problems(kernel, """
                @doc:"a point" point => { x: meta.count  label?: text  shown?: boolean ~ true  tags?: [meta.identifier] }
                """));
        assertEquals(List.of(), problems(kernel, """
                lookup => { m: {text => meta.count}  pair: [text, meta.count]  either: (text | meta.count)
                            k: meta.ref<meta.record> }
                """), "the container sugar's constructors and the references are the kernel's");
    }

    /** A constructor composing the kernel declares; an instance of it is a new form this library does not back. */
    @Test
    void aKernelExtensionDeclaresAndItsInstanceIsAGap() {
        String extension = "uuid2_type => meta.atom & atom.specification & { version?: meta.count }";
        assertEquals(List.of(), problems(extension));
        List<Diagnostic> instance = problems(extension + "\n  id2 => !uuid2_type {}");
        assertEquals(List.of(Diagnostic.Code.NOT_IMPLEMENTED), instance.stream().map(Diagnostic::code).toList(),
                instance::toString);
    }

    /**
     * The schema model binds what the kernel declares, by path into the package of its namespace, and the members of
     * the libraries' {@code numeric}, {@code temporal} and {@code net}, to the classes the libraries bind.
     */
    @Test
    void theSchemaModelBindsTheKernelDocumentsDeclarations() throws Exception {
        assertEquals(RecordBody.class, BundledLibraries.MODEL_BINDER.resolve("meta.record"));
        assertEquals(UuidType.class, BundledLibraries.MODEL_BINDER.resolve("uuid_type"));
        assertEquals(RecordField.class, BundledLibraries.MODEL_BINDER.resolve("meta.record_field"));
        assertEquals(Ipv4Type.class, BundledLibraries.MODEL_BINDER.resolve("net.ipv4_type"));
        assertEquals(io.ltr8.tson.numeric.schema.DecimalType.class,
                BundledLibraries.MODEL_BINDER.resolve("numeric.decimal_type"));
        assertEquals(io.ltr8.tson.temporal.schema.DateType.class,
                SchemaModelNameBinder.of(BundledLibraries.LIBRARIES).resolve("temporal.date_type"));
        assertEquals(io.ltr8.tson.binary.schema.BytesType.class,
                BundledLibraries.MODEL_BINDER.resolve("binary.bytes_type"));
        assertEquals(io.ltr8.tson.temporal.schema.DateTimeType.class,
                SchemaModelNameBinder.of(BundledLibraries.LIBRARIES).resolve("temporal.datetime_type"));
        assertEquals(io.ltr8.tson.numeric.schema.IntegerType.class,
                BundledLibraries.MODEL_BINDER.resolve("numeric.integer_type"));
        assertEquals(io.ltr8.tson.schema.unicode.TextType.class,
                BundledLibraries.MODEL_BINDER.resolve("unicode.text_type"));
        assertThrows(io.ltr8.bind.DataBindException.class, () -> BundledLibraries.MODEL_BINDER.resolve("record"));
        assertThrows(io.ltr8.bind.DataBindException.class,
                () -> BundledLibraries.MODEL_BINDER.resolve("meta.short_text_type"));
    }

    /**
     * A resolved form's root, tagged {@code !schema}, reads as a value of the kernel's {@code meta.schema}: the tag
     * names the kernel root's {@code schema}, an alias of it.
     */
    @Test
    void theRootTagIsTheSpellingOfTheKernelsSchema() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withDataBindContext(BundledLibraries.schemaModelContext()));
        List<Diagnostic> problems = new java.util.ArrayList<>();
        tson.treeReader().withImports(List.of(TsonBundledSchemas.META_ID)).withDiagnostics(problems::add)
                .readAs("!schema { a => !meta.record { fields: {} } }", KernelNames.SCHEMA);
        assertEquals(List.of(), problems);
    }
}
