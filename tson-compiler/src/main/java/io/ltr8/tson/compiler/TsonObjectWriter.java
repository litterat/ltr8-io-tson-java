package io.ltr8.tson.compiler;

import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.base.io.ByteSink;
import io.ltr8.tson.compiler.config.ResolverBindContext;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClass;
import io.ltr8.tson.compiler.writer.DataClassObjectWriter;
import io.ltr8.tson.compiler.writer.ExternTags;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.atom.AtomVocabulary;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.Optional;

/**
 * The write-side counterpart to {@link TsonObjectReader} -- given a Java object and its {@link
 * DataClass} descriptor from {@code ltr8-bind}, writes it as TSON text. See {@link
 * TsonObjectReader}'s own Javadoc for the read/write split and why this pair lives in {@code
 * tson-compiler}.
 *
 * <p><b>Two kinds, fixed at construction</b>, as the reader has. A writer over a bind registry (the {@code
 * (TsonCompiledSchemaRegistry)} constructor, {@code Tson#objectWriter()}) binds under the context that registry's
 * schemas are linked under and can describe a schema it holds ({@link #describing(TsonSchema, String)}). A writer
 * over a bind context alone is schemaless: the classes are the whole contract, and it names a schema only as text
 * ({@link #describing(String, String)}).
 */
public final class TsonObjectWriter {

    private final DataBindContext context;

    /**
     * The bind-mode registry whose compiled schemas a described schema's tags are read from, or {@code null} for a
     * schemaless writer.
     */
    private final TsonCompiledSchemaRegistry bind;

    /** The engine this facade puts a document around -- see {@link DataClassObjectWriter}. */
    private final DataClassObjectWriter engine;

    /** The document header this writer emits, if any -- see {@link #describing}. */
    private final TsonDocumentHeader header;

    /**
     * The root value's own type-ref, when {@link #describing} supplied one. Not part of {@link
     * TsonDocumentHeader}: §2.2 is explicit that header directives are properties of the <em>document</em>
     * and the root value's type annotation is not one of them, however adjacent the two look on the wire.
     */
    private final Optional<String> rootTypeName;

    /**
     * A writer over {@code bind}, binding under the context of the config its schemas are linked under and taking
     * no other, so a value is written as the classes a read under {@code bind} binds. Used by {@code
     * Tson#objectWriter()}.
     *
     * @throws IllegalArgumentException if {@code bind} is a tree-mode registry, which binds no class
     */
    public TsonObjectWriter(TsonCompiledSchemaRegistry bind) {
        this(TsonCompiledSchemaRegistry.requireBindMode(bind, "TsonObjectWriter").core().schemaRegistry(), bind);
    }

    private TsonObjectWriter(TsonSchemaRegistry registry, TsonCompiledSchemaRegistry bind) {
        this(registry.config().dataBindContext(), bind, registry.atoms());
    }

    /**
     * Schemaless, over {@code context} with each scalar of {@link StandardLibraries#ALL} registered that it registers
     * no atom for, writing the atoms {@link StandardAtoms#VOCABULARY} declares: {@link #describing(TsonSchema,
     * String)} is refused.
     */
    public TsonObjectWriter(DataBindContext context) {
        this(TsonLibrary.withScalars(context, StandardLibraries.ALL), null, StandardAtoms.VOCABULARY);
    }

    /** Schemaless, over {@link ResolverBindContext#defaultContext()}. */
    public TsonObjectWriter() {
        this(ResolverBindContext.defaultContext());
    }

    private TsonObjectWriter(DataBindContext context, TsonCompiledSchemaRegistry bind, AtomVocabulary atoms) {
        this(context, bind, new DataClassObjectWriter(context, atoms), TsonDocumentHeader.NONE, Optional.empty());
    }

    private TsonObjectWriter(DataBindContext context, TsonCompiledSchemaRegistry bind, DataClassObjectWriter engine,
                             TsonDocumentHeader header, Optional<String> rootTypeName) {
        this.context = context;
        this.bind = bind;
        this.engine = engine;
        this.header = header;
        this.rootTypeName = rootTypeName;
    }

    /**
     * A writer whose documents are <b>self-describing</b>: {@code !!import:"<schemaUri>"} in the header and
     * {@code !rootTypeName} on the root value, which together are everything a reader needs to resolve the
     * schema, pick the type and validate -- nothing out of band. The mirror of {@link
     * TsonObjectReader#withSchema}/{@code readAs}, which is what reads such a document back.
     *
     * <p><b>Both, not just the directive.</b> A bound object carries neither fact: the schemaless writer
     * emits a type-ref only where the value would not read back without one (see {@link #toTson}), so a
     * record writes bare. An {@code !!import} on its own therefore produces a document whose reader answers
     * that the data imports a schema and names no root type -- half self-describing is not
     * self-describing, so this method takes both and there is no one-argument form to get it half right.
     *
     * <p><b>Derivation, not a setter, and off by default.</b> Emitting a directive by default would change
     * every document this library has ever produced ({@code tson validate --output tson} included), so the
     * plain writer keeps writing a bare value and a caller opts in per writer, exactly as the readers derive.
     *
     * <p>Both strings are the caller's to supply, and nothing is checked against the schema, so any writer may
     * derive this. A writer over a bind registry describes a schema the registry holds with {@link
     * #describing(TsonSchema, String)}, which a schema typing a position by an extern needs.
     *
     * @param schemaUri    the governing schema's identity, written as the {@code !!import} argument
     * @param rootTypeName the schema's own name for the root value's type, written as its type-ref. A value
     *                     that writes a type-ref of its own -- a vocabulary host type, a union member -- is
     *                     refused rather than written twice; see {@link TsonDataEmitter#typeRef}
     */
    public TsonObjectWriter describing(String schemaUri, String rootTypeName) {
        return new TsonObjectWriter(context, bind, engine, header.describing(schemaUri), Optional.of(rootTypeName));
    }

    /**
     * {@link #describing(String, String)} for a schema this writer's bind registry holds -- {@code !!import} naming
     * its identity -- and writing a value at a position the schema types by an extern ([TSON-SCHEMA] §7.9) as that
     * position reads it: the names inside are the foreign schema's, and a tag at the boundary, which is read in the
     * enclosing scope, is that scope's name for the entry the value's class is bound to (the extern for its target,
     * an admitted name for a subtype or a variant). A value whose class is bound to an entry the enclosing scope has
     * no name for is refused with a {@link WriteException}.
     *
     * <p>Which entry a class is bound to is what the registry's compiled schemas bind, of {@code schema} and of each
     * schema its externs reach, so a write inverts what a read under the registry binds. A schema the registry has
     * not compiled yet is compiled here, once, and shared with every reader and writer over the registry; deriving
     * again describes no class.
     *
     * @param schema       the governing schema, as the registry holds it: from {@code Tson.resolve}, {@code
     *                     Tson.loader().resolveLinked} or {@code Tson.schemaRegistry().get} of the {@code Tson} this
     *                     writer came from
     * @param rootTypeName the schema's own name for the root value's type, as for {@link #describing(String, String)}
     * @throws IllegalStateException    if this writer is schemaless, with no bind registry to read the bindings from
     * @throws IllegalArgumentException if {@code schema} is not the schema the bind registry holds under its
     *                                  identity: one linked in another registry, or one it does not hold
     * @throws io.ltr8.tson.base.BindMismatchException  where a class the context binds to an entry of {@code schema}
     *                                                  or of a schema its externs reach cannot be described, as a bind
     *                                                  read of {@code schema} refuses it
     * @throws io.ltr8.tson.base.MissingBindingException where that closure holds a value entry no class binds, as a
     *                                                  bind read of {@code schema} refuses it
     */
    public TsonObjectWriter describing(TsonSchema schema, String rootTypeName) {
        if (bind == null) {
            throw new IllegalStateException("a schemaless TsonObjectWriter has no bind registry to read the bindings "
                    + "of '" + schema.id() + "' from -- obtain one from Tson.objectWriter()");
        }
        TsonSchemaRegistry registry = bind.core().schemaRegistry();
        if (registry.getByCanonicalIdentity(schema.identity()).orElse(null) != schema) {
            throw new IllegalArgumentException("'" + schema.id() + "' is not the schema this writer's registry holds "
                    + "under that identity, so this writer has no binding of it to write by: describe the schema "
                    + "held by the registry this writer came from");
        }
        ExternTags tags = ExternTags.of(schema, scope -> bind.compiled(scope).bindingTable());
        return new TsonObjectWriter(context, bind, new DataClassObjectWriter(context, tags, registry.atoms()),
                header.describing(schema.id()), Optional.of(rootTypeName));
    }

    /**
     * A writer that names {@code documentId} in an {@code !!id} directive -- the document's own identity,
     * emitted first when {@link #describing} is also in force (§2.2 fixes the order).
     */
    public TsonObjectWriter identifiedBy(String documentId) {
        return new TsonObjectWriter(context, bind, engine, header.identifiedBy(documentId), rootTypeName);
    }

    // ── Entry point ──────────────────────────────────────────────────────

    /**
     * Writes {@code document} back as TSON, header and root type-ref included -- the round trip
     * {@link TsonObjectReader#readDocument} exists for, in one call.
     *
     * <p><b>This is the call site {@link #describing} is awkward at.</b> Naming a schema here needs the root
     * type as well, because a bound object carries neither and the binder cannot invert a class to a name --
     * so writing a document back by hand means restating what the read had just worked out. A document
     * carries both, and supplies them.
     *
     * <p><b>The document's own facts win over this writer's</b>, component by component and only where it
     * has them, so reproducing a document reproduces it while a writer configured for something the document
     * does not state still contributes it.
     *
     * @throws WriteException if {@code document} names a schema but no root type -- the pair is what
     *                            makes a document self-describing, and a reader given only the directive
     *                            has a schema and no way to pick a type from it
     */
    public String toTson(TsonObjectDocument<?> document) {
        return forDocument(document).toTson(document.value());
    }

    /** {@link #toTson(TsonObjectDocument)} into a stream -- UTF-8, flushed and not closed. */
    public void write(TsonObjectDocument<?> document, OutputStream out) {
        forDocument(document).write(document.value(), out);
    }

    /** {@link #toTson(TsonObjectDocument)} into any {@link Appendable}. */
    public void write(TsonObjectDocument<?> document, Appendable out) {
        forDocument(document).write(document.value(), out);
    }

    /** This writer with {@code document}'s own directives and root type applied over its own. */
    private TsonObjectWriter forDocument(TsonObjectDocument<?> document) {
        TsonObjectWriter writer = this;
        if (!document.imports().isEmpty()) {
            String type = document.rootType().orElseThrow(() -> new WriteException(
                    "this document imports " + document.imports() + " and names no root type, so there is "
                    + "nothing to write as the root's type-ref and a reader would have no way to pick a type from "
                    + "those schemas -- a document read against a schema carries both, so this one was assembled "
                    + "by hand; supply the type, or drop the imports and write a bare value", null));
            writer = new TsonObjectWriter(context, bind, engine, writer.header.importing(document.imports()),
                    Optional.of(type));
        }
        if (document.id().isPresent()) {
            writer = writer.identifiedBy(document.id().get());
        }
        return writer;
    }

    /**
     * Writes {@code value} as TSON text -- mainly useful as a debugging tool (inspect what a bound
     * object actually contains) rather than a guaranteed-lossless serializer. Emits a {@code
     * !typeName} type-ref only where one is actually needed for the value to read back correctly:
     * exactly the built-in vocabulary's JDK-backed host types (uuid/uri/ipv4/ipv6/date/time/
     * datetime/binary/rational/complex/duration), none of which round-trip through default value
     * resolution (§4) on their own. Everything default resolution *does* already recover -- plain
     * numbers, booleans, strings, {@code null} -- is written bare, which means the integer family's
     * exact width is **not** preserved: a field bound from {@code !uint8 42} writes back as plain
     * {@code 42}, indistinguishable from a field that was never {@code !uint8}-typed at all. That's
     * not a bug to fix -- a schemaless writer has no way to know the width was ever there in the
     * first place, the same reason a schemaless reader has no way to reject an out-of-range value
     * without the annotation.
     *
     * <p>A union member is the other type-ref this writes ({@code !circle} for a sealed {@code Shape}'s
     * {@code Circle}): a name the classes define rather than the vocabulary, so the text reads back
     * schemalessly through a {@code TsonObjectReader} given {@code withHostTypes()}, and is otherwise the
     * {@code UNKNOWN_TYPE_REF} any schemaless processor reports for it.
     *
     * <p>A record whose bound class declares an {@code Annotations} component gets its wire annotations
     * (§3.1) written back ahead of the value. An annotation's own value round-trips in whatever form the
     * read produced -- a bound object writes like any other value, and one kept structurally (its name
     * resolved to no declared type) writes through the tree writer.
     */
    public String toTson(Object value) {
        StringBuilder text = new StringBuilder();
        write(value, text);
        return text.toString();
    }

    /**
     * Writes {@code value} as TSON <b>into {@code out} as it goes</b>, so a large or open-ended document
     * never exists as a {@code String} -- the write-side counterpart to {@link TsonObjectReader} taking an {@code
     * InputStream}. The bytes are UTF-8 ([TSON-DATA] §9.1), the stream is <b>flushed and not closed</b>
     * (the caller owns it -- an HTTP response body is the case this exists for), and buffering is the
     * encoder's own.
     *
     * <p>{@link #toTson} is this method over a {@link StringBuilder}, kept for the callers that do want the
     * whole document in hand.
     */
    public void write(Object value, OutputStream out) {
        try (ByteSink sink = ByteSink.of(out)) {
            write(value, sink);
        }
    }

    /**
     * Writes {@code value} into {@code sink} -- the general byte target, which {@link #write(Object,
     * OutputStream)} adapts to. {@code ByteSink.of} also covers a {@code ByteBuffer} and a channel.
     *
     * <p>UTF-8 is encoded by this library ({@code Utf8Sink}), not by an {@code OutputStreamWriter}: the
     * block is the sink's to size, and an unpaired surrogate is refused rather than written as {@code ?}.
     * The sink is flushed and not closed.
     */
    public void write(Object value, ByteSink sink) {
        TsonDataEmitter emitter = new TsonDataEmitter(sink);
        header.emit(emitter);
        rootTypeName.ifPresent(emitter::typeRef);
        engine.write(value, emitter);
        emitter.flush();
    }

    /**
     * As {@link #write(Object, OutputStream)}, into any {@link Appendable} -- a caller who already holds a
     * {@code Writer}, or is assembling a larger text around this document. An {@link IOException} from
     * {@code out} surfaces as an {@link UncheckedIOException}; see {@link TsonDataEmitter}.
     */
    public void write(Object value, Appendable out) {
        TsonDataEmitter writer = new TsonDataEmitter(out);
        header.emit(writer);
        rootTypeName.ifPresent(writer::typeRef);
        engine.write(value, writer);
    }
}

