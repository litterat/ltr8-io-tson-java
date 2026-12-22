package io.ltr8.tson.json;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.encoding.plan.UnboundValues;
import io.ltr8.tson.json.reader.ExternReader;
import io.ltr8.tson.json.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.json.reader.ValueReaderFactoryResolver;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Compiled JSON readers, cached per schema identity -- what a schema-aware read goes through, and the peer
 * of {@code tson-compiler}'s {@code TsonCompiledSchemaRegistry}.
 *
 * <p><b>Over one schema registry, and under its config.</b> A schema document is TSON text, so resolving one is the
 * TSON engine's job; what crosses into this module is a {@link TsonSchemaRegistry} of schemas already linked, which is
 * a value model in {@code tson-schema}. That is why naming a schema here costs no dependency on {@code
 * tson-compiler}. A bind registry binds under the registry's own bind context, the one its schemas were linked
 * under, and takes no other: a second one would describe a class twice and bind data to classes other than the ones
 * the same types' value entries were bound to. Nothing is loaded here: a schema the registry does not hold is not
 * found, whatever a TSON read of it would fetch.
 *
 * <p><b>The read mode is which factory set this holds</b>, exactly as it is on the TSON side: {@link Mode#TREE}
 * validates and hands back the JSON, {@link Mode#BIND} builds the classes the registry's bind context binds. A
 * schema compiled for one mode is cached apart from the other's, the readers differing all the way down.
 *
 * <p>Safe for concurrent reads. Two threads racing to compile one identity may both compile it; the map
 * keeps one and the loser's copy is discarded, which is cheaper than holding a lock across a compile. A
 * cache hit -- every read, in an application that named its schemas at startup -- takes no lock at all.
 */
public final class JsonCompiledSchemaRegistry {

    /** Which read mode a registry's readers are compiled for. */
    public enum Mode {
        /** Readers that validate and hand back the document as a {@code JsonValue}. */
        TREE,
        /** Readers that build the classes a {@code DataBindContext} binds. */
        BIND
    }

    private final TsonSchemaRegistry schemas;
    private final ValueReaderFactoryResolver factories;
    private final Mode mode;
    private final Map<String, JsonCompiledSchema> compiled = new ConcurrentHashMap<>();

    /** The schemas a value through an extern is read in, compiled and shared through this registry's cache. */
    private final ExternReader.ForeignSchemas foreign = this::compiled;

    private JsonCompiledSchemaRegistry(TsonSchemaRegistry schemas, ValueReaderFactoryResolver factories, Mode mode) {
        this.schemas = schemas;
        this.factories = factories;
        this.mode = mode;
    }

    /** Tree mode over {@code schemas}: a read validates and hands back the document. */
    public static JsonCompiledSchemaRegistry tree(TsonSchemaRegistry schemas) {
        return new JsonCompiledSchemaRegistry(Objects.requireNonNull(schemas, "schemas"),
                ValueReaderFactoryRegistry.tree(), Mode.TREE);
    }

    /**
     * Bind mode over {@code schemas}, building the classes the bind context of {@code schemas.config()} resolves for
     * each schema type. A schema whose types the bound classes do not match fails its compile with {@code
     * BindMismatchException}, from {@link #get}, the first time it is asked for.
     */
    public static JsonCompiledSchemaRegistry bind(TsonSchemaRegistry schemas) {
        Objects.requireNonNull(schemas, "schemas");
        return new JsonCompiledSchemaRegistry(schemas,
                ValueReaderFactoryRegistry.bind(schemas.config().dataBindContext()), Mode.BIND);
    }

    /** The read mode this registry's readers are compiled for. */
    public Mode mode() {
        return mode;
    }

    /** The schemas this registry compiles, and whose config it reads under. */
    TsonSchemaRegistry schemaRegistry() {
        return schemas;
    }

    /**
     * The compiled schema for {@code uri}, compiling it on first use, or empty when the schema registry holds none.
     *
     * <p>The identity is canonicalised first ([TSON-DATA] §2.2.1: scheme stripped, query stripped), so the
     * cache and the registry agree about what one schema is however a caller spelled it. The {@code ?sha256=} pin
     * the query held is verified against the schema it names on every call, cached or not ({@link
     * TsonSchema#verifyPin}, [TSON-SCHEMA] §10.2), and before a miss compiles anything; a bind registry refuses a
     * schema holding a value no class binds on every call too, a schema compiled as another's extern target included.
     *
     * @throws io.ltr8.tson.base.ContentHashMismatchException if {@code uri} pins a hash the schema does not have
     * @throws io.ltr8.tson.base.MissingBindingException in bind mode, where the schema's closure holds a value entry no
     *     class binds ({@code UnboundValues})
     */
    public Optional<JsonCompiledSchema> get(String uri) {
        return linked(uri).map(linked -> {
            refusesUnbound(linked, null);
            return compiled(linked);
        });
    }

    /**
     * The schema {@code uri} names, its pin verified, or empty where the schema registry holds none.
     *
     * @throws io.ltr8.tson.base.ContentHashMismatchException if {@code uri} pins a hash the schema does not have
     */
    Optional<TsonSchema> linked(String uri) {
        SchemaReference reference = SchemaReference.parse(uri);
        Optional<TsonSchema> linked = schemas.load(reference.identity());
        linked.ifPresent(schema -> schema.verifyPin(reference));
        return linked;
    }

    /** {@code UnboundValues.refuse}, in a bind registry; a tree registry refuses nothing. */
    boolean refusesUnbound(TsonSchema linked, DiagnosticsReceiver receiver) {
        return mode == Mode.BIND && UnboundValues.refuse(linked, receiver);
    }

    /**
     * {@code linked} compiled in this registry's mode, from the cache where it is there. A miss compiles outside any
     * lock and keeps whichever copy lands first: a compile reaches this again for each schema an extern names
     * ([TSON-SCHEMA] §7.9), which {@code computeIfAbsent} cannot.
     */
    JsonCompiledSchema compiled(TsonSchema linked) {
        String identity = linked.identity();
        JsonCompiledSchema hit = compiled.get(identity);
        if (hit != null) {
            return hit;
        }
        JsonCompiledSchema built = JsonSchemaCompiler.compile(linked, factories, foreign);
        JsonCompiledSchema raced = compiled.putIfAbsent(identity, built);
        return raced != null ? raced : built;
    }
}
