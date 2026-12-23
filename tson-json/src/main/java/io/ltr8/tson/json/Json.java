package io.ltr8.tson.json;

import java.util.List;
import java.util.ArrayList;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.json.stream.JsonEventSource;
import io.ltr8.tson.json.tree.JsonValue;

import java.io.InputStream;
import java.util.Objects;

/**
 * The front door of the JSON stack: the configuration a read is judged under, and the two readers that
 * apply it.
 *
 * <p>The shape {@code Tson} takes over {@code TsonTreeReader}/{@code TsonObjectReader} -- one place a
 * deployment states its {@link ProcessorPolicy}, its binding and where problems go, and two readers that
 * carry it. {@link #treeReader()} produces a {@link JsonValue}; {@link #objectReader()} produces a bound
 * Java object. Built over a schema registry ({@link #of(TsonSchemaRegistry)}) it also holds the compiled readers
 * for [TSON-JSON] §5-§8's schema-directed decode; it resolves no schema itself, a schema document being TSON text
 * whichever encoding the data arrives in.
 *
 * <p><b>JEP 540's own entry points are the statics below</b>, over a default configuration. They are the
 * zero-ceremony path this API is named for -- {@code Json.parse(text)} and nothing else to know -- and they
 * stay static because that is what a consumer moving from {@code jdk.incubator.json} will type. A caller
 * who needs a policy, a receiver or a binding builds an instance instead.
 *
 * <p><b>What is borrowed there is the spelling, not the contract.</b> {@code parse} fails the way every
 * read in this library fails -- {@link ReadException} carrying a {@link Diagnostic}, thrown by the default
 * receiver -- rather than the way {@code jdk.incubator.json} fails. The JEP 540 alignment is the {@code
 * tree} package's value model; reading, writing and exceptions follow the TSON side of this library, so a
 * consumer reading both encodings routes on one rule.
 *
 * <p><b>It is a front door, not an engine.</b> Reducing events into a tree is {@code SchemalessTreeReader}'s,
 * under {@link JsonTreeReader}, so a tree read takes a receiver, a policy and a path exactly as a bound read
 * does, and the two readers are peers.
 */
public final class Json {

    private final ProcessorConfig config;

    /** Where a named schema comes from, or null for an instance that can name none. */
    private final JsonCompiledSchemaRegistry schemas;

    /** The same schemas compiled in bind mode; null where {@link #schemas} is. */
    private final JsonCompiledSchemaRegistry objects;

    /** The atoms a class-directed read and write off this instance read and write. */
    private final AtomVocabulary atoms;

    private Json(ProcessorConfig config, JsonCompiledSchemaRegistry schemas, JsonCompiledSchemaRegistry objects,
            AtomVocabulary atoms) {
        this.config = config;
        this.schemas = schemas;
        this.objects = objects;
        this.atoms = atoms;
    }

    // ── The front door ───────────────────────────────────────────────────

    /**
     * The unconfigured environment: the default bind vocabulary and the default policy.
     * {@code Tson.standard()} is the TSON text front door's counterpart, and the two answer alike.
     *
     * <p>The bind context registers the scalars of {@link StandardLibraries#ALL} -- the same ones the other front
     * door registers, so a class binds the same under both encodings. [TSON-JSON] §5.1 is why that is
     * right rather than merely convenient: a string's content is handed to the atom's own parser exactly as
     * a TSON quoted token's text would be, which makes the vocabulary the type system's rather than either
     * encoding's.
     */
    public static Json standard() {
        return of(ProcessorConfig.defaults());
    }

    /**
     * This encoding under {@code config} -- <b>the same configuration value the TSON text front door takes</b>.
     *
     * <p>That is the point of it living in {@code tson-base}: what a deployment states about reading TSON --
     * what it will admit and spend, where it may obtain a schema, which Java classes its types bind to -- is
     * one statement, and stating it twice is two places for it to differ. A deployment reading both
     * encodings builds one {@code ProcessorConfig} and hands it to both.
     *
     * <p>It binds through {@code config}'s bind context with each scalar of {@link StandardLibraries#ALL} registered
     * that the context registers no atom for, as {@code Tson} does.
     *
     * <p>An instance from here names no schema: a schema-directed read is one over a schema registry ({@link
     * #of(TsonSchemaRegistry)}), whose config it reads under.
     */
    public static Json of(ProcessorConfig config) {
        Objects.requireNonNull(config, "config");
        return new Json(config.withDataBindContext(TsonLibrary.withScalars(config.dataBindContext(),
                StandardLibraries.ALL)), null, null, StandardAtoms.VOCABULARY);
    }

    /**
     * {@link #of(ProcessorConfig)} over {@code libraries} rather than the standard libraries: it binds through {@code
     * config}'s bind context with each of their scalars registered that the context registers no atom for, and reads
     * and writes the atoms they declare.
     */
    public static Json of(ProcessorConfig config, List<TsonLibrary> libraries) {
        Objects.requireNonNull(config, "config");
        return new Json(config.withDataBindContext(TsonLibrary.withScalars(config.dataBindContext(), libraries)), null,
                null, AtomVocabulary.of(libraries.stream().map(TsonLibrary::atoms).toList()));
    }

    /**
     * This encoding over the schemas {@code schemas} holds, under the config they were linked under ({@link
     * TsonSchemaRegistry#config()}): its policy, and its bind context, which is the one {@code Tson} built the
     * registry with -- the consumer's, with the schema model's names composed over it. So a document is read under
     * the policy its schemas were linked under, a kernel name binds to the schema model as it does in TSON, and a
     * pinned reference is verified against the schema the registry holds. An application reading both encodings
     * hands this {@code tson.schemaRegistry()}.
     *
     * <p><b>Naming a schema, never authoring one</b>, which is the split this encoding has by specification:
     * [TSON-JSON] §3.4 binds a document out of band, and a schema document is TSON text whichever encoding the data
     * arrives in, so resolving one is {@code Tson}'s and nothing here loads one. A read naming a schema {@code
     * schemas} does not hold is {@code SCHEMA_NOT_PERMITTED}: load it through {@code Tson} first.
     *
     * <p>The compiled readers are cached per identity on the returned instance, so an application that names
     * its schemas at startup pays the compile once and every read after is a lookup.
     */
    public static Json of(TsonSchemaRegistry schemas) {
        Objects.requireNonNull(schemas, "schemas");
        return new Json(schemas.config(), JsonCompiledSchemaRegistry.tree(schemas),
                JsonCompiledSchemaRegistry.bind(schemas), schemas.atoms());
    }

    /**
     * The bind context every {@link #objectReader()} from this instance binds through.
     * {@code Tson.dataBindContext()} is the TSON front door's counterpart, and the two answer with the same
     * kind of value on purpose.
     */
    public DataBindContext dataBindContext() {
        return config.dataBindContext();
    }

    /**
     * The bind-mode compiled schemas every {@link #objectReader()} from this instance reads through, under its bind
     * context: {@code bindRegistry().get(uri)} is the schema a bound read of {@code uri} uses, and its {@code
     * binding(name)} the class that read binds each type to. {@code Tson.bindRegistry()} is the TSON front door's
     * counterpart.
     *
     * @throws IllegalStateException where this instance is over no schema registry ({@link #of(TsonSchemaRegistry)})
     */
    public JsonCompiledSchemaRegistry bindRegistry() {
        if (objects == null) {
            throw new IllegalStateException("this Json names no schema, so it compiles none: build it over a schema "
                    + "registry (Json.of(tson.schemaRegistry()))");
        }
        return objects;
    }

    /** Everything a read off this instance will admit and spend. */
    public ProcessorPolicy processorPolicy() {
        return config.processorPolicy();
    }

    /**
     * What a read off this instance will spend -- [TSON-JSON] §10.1's bounds, which are §9.1's "in JSON
     * clothing, and the same policy applies with the same defaults", so this is one component of the policy
     * above rather than a second statement. {@code Tson.limitsPolicy()} is the text front door's, and the
     * two answer with the same record from the same configuration.
     */
    public LimitsPolicy limitsPolicy() {
        return config.processorPolicy().limits();
    }

    /**
     * A reader producing a {@link JsonValue} tree, carrying this instance's policy.
     *
     * <p>Schema-aware when this instance is over a schema registry ({@link #of(TsonSchemaRegistry)}): {@code
     * treeReader().withSchema(uri).readAs(source, rootType)} is §3.4's out-of-band binding. Schemaless
     * otherwise, and {@code read(...)} is the same either way.
     */
    public JsonTreeReader treeReader() {
        return schemas == null ? JsonTreeReader.standard(config.processorPolicy()) : JsonTreeReader.over(schemas);
    }

    /**
     * Validates {@code source} against {@code schemaUri}'s {@code rootType}, collecting every problem rather
     * than ending at the first -- the peer of {@code Tson.validate}, and what {@code tson validate} runs a
     * {@code .json} input through.
     *
     * <p>An empty list is a conforming document. Nothing is thrown for a document that does not conform, or
     * for one that will not even parse: a collecting read returns nothing and the diagnostics say why.
     *
     * <p>The two arguments are the binding, §3.4's out-of-band route. Which is the whole difference from {@code
     * Tson.validate}, whose documents name their own: the in-band route, a root {@code $import} and {@code $type},
     * is not read yet, and a document carrying one is declined at its {@code $import} as {@code NOT_IMPLEMENTED}.
     */
    public List<Diagnostic> validate(InputStream source, String schemaUri, String rootType) {
        List<Diagnostic> problems = new ArrayList<>();
        treeReader().withDiagnostics(problems::add).withSchema(schemaUri).readAs(source, rootType);
        return List.copyOf(problems);
    }

    /** {@link #validate(InputStream, String, String)} over a string. */
    public List<Diagnostic> validate(String source, String schemaUri, String rootType) {
        List<Diagnostic> problems = new ArrayList<>();
        treeReader().withDiagnostics(problems::add).withSchema(schemaUri).readAs(source, rootType);
        return List.copyOf(problems);
    }

    /**
     * A reader producing a bound Java object, carrying this instance's binding and policy. Over a schema registry
     * ({@link #of(TsonSchemaRegistry)}) it can also read against one of its schemas: {@code
     * objectReader().withSchema(uri).readAs(source, type, Target.class)} validates the document in full and builds the
     * classes the binding resolves.
     */
    public JsonObjectReader objectReader() {
        return objects == null
                ? JsonObjectReader.through(config.dataBindContext(), config.processorPolicy(), atoms)
                : JsonObjectReader.over(objects);
    }

    /** A {@link JsonTreeWriter} -- the inverse of {@link #treeReader()}, and total over a tree this reads. */
    public JsonTreeWriter treeWriter() {
        return new JsonTreeWriter();
    }

    /** A {@link JsonObjectWriter} over this instance's bindings -- the inverse of {@link #objectReader()}. */
    public JsonObjectWriter objectWriter() {
        return JsonObjectWriter.using(config.dataBindContext(), atoms);
    }

    // ── JEP 540's entry points ───────────────────────────────────────────

    /**
     * @throws ReadException if the document is not JSON within [TSON-JSON] §3.1's profile -- the reader's
     *         default receiver is the throwing one, and a syntax failure reaches it like every other
     *         problem, so the fail-fast answer is one type across both encodings and the position and
     *         {@link Diagnostic.Code} travel on {@link ReadException#diagnostic()}. A caller wanting every
     *         problem in one pass takes {@link #treeReader()} with a collecting receiver instead.
     */
    public static JsonValue parse(String source) {
        return JsonTreeReader.standard().read(source);
    }

    /** {@link #parse(String)} under {@code policy} rather than the processor's defaults. */
    public static JsonValue parse(String source, ProcessorPolicy policy) {
        return JsonTreeReader.standard(policy).read(source);
    }

    /**
     * Off UTF-8 bytes, which is where §3.1's rules actually bite: invalid sequences are refused rather
     * than replaced, and every position carries a real byte offset. {@code source} is not closed here.
     */
    public static JsonValue parse(InputStream source) {
        return JsonTreeReader.standard().read(source);
    }

    /** {@link #parse(InputStream)} under {@code policy} rather than the processor's defaults. */
    public static JsonValue parse(InputStream source, ProcessorPolicy policy) {
        return JsonTreeReader.standard(policy).read(source);
    }

    /** Off an event source, for a caller with events already in hand. */
    public static JsonValue parse(JsonEventSource events) {
        return JsonTreeReader.standard().read(events);
    }

    // ── Rendering ────────────────────────────────────────────────────────

    /**
     * A pretty-printed rendering, one member or element per line, indented by {@code indent} per level
     * -- JEP 540's spelling of {@link JsonValue#toDisplayString(String)}, which is where the work lives
     * because that is where the string quoting does.
     */
    public static String toDisplayString(JsonValue value, String indent) {
        return value.toDisplayString(indent);
    }

    /** {@link #toDisplayString(JsonValue, String)} at two spaces, the shape most JSON is read in. */
    public static String toDisplayString(JsonValue value) {
        return value.toDisplayString();
    }
}
