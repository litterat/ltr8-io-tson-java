package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.base.diagnostics.BindingDiagnostics;
import io.ltr8.tson.base.diagnostics.BindingDiagnostics.Handed;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassElement;
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.tson.compiler.stream.*;
import io.ltr8.tson.encoding.atom.AtomReads;
import io.ltr8.tson.encoding.atom.SchemalessAtomReads;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.tree.TsonAnnotation;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassTuple;
import io.ltr8.bind.DataClassUnion;
import io.ltr8.tson.compiler.*;
import io.ltr8.tson.compiler.ast.TokenValue;
import io.ltr8.tson.schema.atom.AtomRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import io.ltr8.tson.compiler.base.AtomBinder;
import io.ltr8.tson.compiler.base.BaseTypeResolver;
import io.ltr8.tson.compiler.base.BaseValue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Binds a TSON document to a Java object -- schemaless (Class 1) binding driven by the target Java
 * class's own {@code ltr8-bind} {@link DataClass} descriptor, which is in effect the schema the data
 * must satisfy. The reflective, class-driven counterpart to the schema-driven {@link TsonTypeReader}
 * (which validates against a resolved TSON schema instead), and the read-side inverse of {@link
 * TsonObjectWriter}. {@code ltr8-bind}, what this is built on, has no dependency on {@code
 * tson-compiler}/{@code tson-schema} at all, so depending on it directly here is clean -- which is
 * also what lets schema resolution (constructor application, atom refinement, §5.5) use this binding
 * layer directly, in the same module, without a cycle.
 *
 * <p><b>Streams its events, like {@link TsonTypeReader}.</b> The value is read one {@link
 * TsonEvent} at a time off a {@link TsonReadContext} (in practice a {@code TsonDataStream}), never by
 * materializing a full {@code DataValue} tree first -- so a large document never has to be buffered
 * before binding can begin, memory held at any point is proportional to nesting depth. Problems are
 * reported through {@code ctx} using the same model the compiled readers use: the context's own {@link
 * DiagnosticsReceiver} decides each problem's fate -- the fail-fast one throws
 * {@link ReadException} at the first, a collecting one accumulates every independent problem and reads
 * on. A {@code ltr8-bind} {@link DataBindException} thrown while narrowing a value or
 * invoking a constructor is caught and re-reported through {@code ctx} too, so a caller sees one
 * uniform error model regardless of which layer noticed the problem.
 *
 * <p><b>A type-ref must link to something</b>, by {@link TypeTagCheck}'s rules, wherever it is written --
 * not just at an atom leaf. A name its {@link AtomVocabulary} resolves (§5) is a built-in atom, so it
 * must sit on a token; any other name is {@code UNKNOWN_TYPE_REF}, a resolver error, exactly as {@code tson
 * validate} reports it: a schemaless document has no source of type names but §5's vocabulary
 * ([TSON-DATA] §3.2), and a verdict that changed with the class a caller binds into would not be one.
 *
 * <p><b>{@link #withHostTypes} makes the target classes a schema for tags</b>: a name that names the class
 * being bound links to it, and a union's member is chosen by the tag naming it. That is what a schemaless
 * bind into a sealed hierarchy needs, and it is the caller's statement that their classes stand in for the
 * schema the document does not bind -- explicit on the reader, because with it on the reader accepts what
 * the vocabulary alone would refuse. {@link #preservingUnknownTypeRefs} is the other control: it keeps a tag
 * nothing resolves rather than reporting it. Built-in names are checked under both.
 *
 * <p>The two positions differ in how a name gets to "names the target". A <b>container</b> accepts the
 * target's {@link Typename} or, failing that, its simple class name case-insensitively --
 * so {@code !point { x: 3  y: 4 }} binds to a Java {@code Point} with nothing annotated, the same match a
 * union's members already get. An <b>atom</b> accepts a declared {@code @Typename} only: its vocabulary is
 * closed, so the loose match would let a UUID-targeted {@code !Uuid} through on the strength of the class
 * being called {@code UUID}, disabling the check §5.1's case-sensitivity exists for. This is why {@code
 * !tags [ "a" ]} bound to a {@code List<String>} is reported even with host types -- neither {@code List} nor
 * {@code ArrayList} answers to {@code tags} -- and {@link #preservingUnknownTypeRefs} is the way to ask for
 * it anyway.
 *
 * <p>With no type-ref, binding falls through to plain untyped resolution: {@link BaseTypeResolver} (which
 * of boolean/number/string) then {@link AtomBinder} (that shape into whatever concrete Java type the
 * target field declares). Both paths share the same final narrowing step ({@code NumberNarrowing}), so a
 * plain {@code 42} and a {@code !uint8 42} bind identically regardless of which path found them.
 *
 * <p><b>No positional form and no schema-composed defaults</b> -- both are schema-layer concepts a
 * schemaless, class-driven bind has no equivalent for; a record must be written braced, and an absent
 * required field is a {@code FIELD_REQUIRED} problem. Duplicate field names resolve last-value-wins
 * (§2.5) by overwriting as they stream, the same as {@link TsonTypeReader}'s own record readers.
 */
public final class DataClassObjectReader {

    private final DataBindContext context;

    /**
     * Whether a type-ref that links to nothing is ignored rather than reported -- see {@link
     * #preservingUnknownTypeRefs}.
     */
    private final boolean preserveUnknownTypeRefs;

    /** Whether a type-ref may name a target class or a union member -- see {@link #withHostTypes}. */
    private final boolean hostTypes;

    /** Whether a field the target class does not declare is discarded rather than reported -- see {@link #ignoringUnknownFields}. */
    private final boolean ignoreUnknownFields;

    private final AtomVocabulary atoms;

    private final SchemalessAtomReads reads;

    /** Reads an annotation's value, there being no governing schema to read it by ({@link AnnotationCapture}). */
    private final SchemalessTreeReader structural;

    public DataClassObjectReader(DataBindContext context, AtomVocabulary atoms) {
        this(context, atoms, new SchemalessAtomReads(atoms), new SchemalessTreeReader(atoms).preserving(), false,
                false, false);
    }

    private DataClassObjectReader(DataBindContext context, AtomVocabulary atoms, SchemalessAtomReads reads,
                                  SchemalessTreeReader structural, boolean preserveUnknownTypeRefs, boolean hostTypes,
                                  boolean ignoreUnknownFields) {
        this.context = context;
        this.atoms = atoms;
        this.reads = reads;
        this.structural = structural;
        this.preserveUnknownTypeRefs = preserveUnknownTypeRefs;
        this.hostTypes = hostTypes;
        this.ignoreUnknownFields = ignoreUnknownFields;
    }

    /**
     * This reader, ignoring a type-ref that links to nothing instead of reporting it -- for a caller reading a
     * document's structure while setting its tags aside. Built-in names are still checked.
     */
    public DataClassObjectReader preservingUnknownTypeRefs() {
        return new DataClassObjectReader(context, atoms, reads, structural, true, hostTypes, ignoreUnknownFields);
    }

    /**
     * This reader, resolving a type-ref against the classes being bound: a tag that names the target class
     * links to it, and a union's member is the one its tag names. See the class Javadoc for why this is the
     * caller's choice and not the default.
     */
    public DataClassObjectReader withHostTypes() {
        return new DataClassObjectReader(context, atoms, reads, structural, preserveUnknownTypeRefs, true,
                ignoreUnknownFields);
    }

    /**
     * This reader, discarding a field the target class does not declare instead of reporting it.
     *
     * <p>The opt-out from the default, which is to refuse. See {@link #bindRecord} for why refusing is the
     * default; this is for a caller who really is reading a document wider than the class they are binding
     * it to, and has decided that the parts they cannot see do not change the parts they can.
     */
    public DataClassObjectReader ignoringUnknownFields() {
        return new DataClassObjectReader(context, atoms, reads, structural, preserveUnknownTypeRefs, hostTypes, true);
    }

    // ── Entry points ─────────────────────────────────────────────────────

    /**
     * Binds one value at {@code ctx}'s current position into {@code targetClass}. The general form, for a
     * caller managing their own {@link TsonReadContext} -- one built with a collecting {@link
     * DiagnosticsReceiver} gathers every problem in one pass rather than throwing
     * on the first. Frame-free: whole-document framing belongs to whoever owns the document --
     * {@link io.ltr8.tson.compiler.TsonObjectReader}, which builds the context.
     *
     * <p><b>A target this context cannot bind still consumes the value.</b> Every other collecting-mode
     * failure here reports and skips, and the caller's framing counts on it: leave the value pending and the
     * document-end pull that follows finds the root value's own first event still there, which is an internal
     * invariant breaking on ordinary caller input rather than the report the caller asked for.
     */
    @SuppressWarnings("unchecked")
    public <T> T read(TsonReadContext ctx, Class<T> targetClass) {
        DataClass dataClass = descriptorFor(ctx, targetClass);
        if (dataClass == null) {
            EventSkip.dataValue(ctx);
            return null;
        }
        return (T) bind(ctx, dataClass);
    }

    /**
     * Resolves {@code targetClass}'s own descriptor; a class {@code ltr8-bind} cannot analyse (two
     * {@code Annotations} components, say) is reported, not passed over silently. Consumes nothing on
     * failure -- each caller knows how much of the value's framing it has already taken, so the skip is
     * theirs to make.
     *
     * <p><b>{@code BIND_MISMATCH}, which is not a verdict.</b> A class this context cannot analyse is a
     * misconfiguration in the reading application and says nothing whatever about the document -- the
     * distinction {@code Code.verdict()} exists to carry, and the same line
     * {@link io.ltr8.tson.base.BindMismatchException} draws at compile time between a schema and a class
     * that disagree. {@code SCHEMA_ERROR} is a verdict, and would tell a caller routing on the answer that
     * the document was wrong when nothing had looked at it.
     */
    private DataClass descriptorFor(TsonReadContext ctx, Class<?> targetClass) {
        try {
            return context.getDescriptor(targetClass);
        } catch (DataBindException e) {
            ctx.report(Diagnostic.Code.BIND_MISMATCH, "cannot bind to " + targetClass + ": " + e.getMessage(),
                    targetClass.getName(), "(unbindable)");
            return null;
        }
    }

    // ── Core dispatch ────────────────────────────────────────────────────

    private Object bind(TsonReadContext ctx, DataClass dataClass) {
        Object result = switch (dataClass) {
            case DataClassAnnotated boxed -> bindAnnotated(ctx, boxed);
            case DataClassAtom atom -> bindAtom(ctx, atom);
            case DataClassRecord record -> bindRecord(ctx, record);
            case DataClassArray array -> bindArray(ctx, array);
            case DataClassMap map -> bindMap(ctx, map);
            case DataClassTuple tuple -> bindTuple(ctx, tuple);
            case DataClassUnion union -> bindUnion(ctx, union);
            // Only DataBindContext builds a descriptor, and it builds none beside the seven above.
            default -> throw new IllegalStateException("no rule for binding a "
                    + dataClass.getClass().getSimpleName() + " descriptor of " + dataClass.typeClass().getName());
        };
        if (result != null && dataClass.bridge().isPresent()) {
            try {
                return dataClass.bridge().get().toObject().invoke(result);
            } catch (Throwable t) {
                // A bridge conversion failure is a data problem (e.g. an unrecognized enum member,
                // which surfaces from Enum.valueOf as IllegalArgumentException) -- reported, not
                // rethrown, the same way the tree-based reader wrapped it as a DataBindException.
                ctx.report(Diagnostic.Code.TYPE_MISMATCH, "cannot bind value into " + dataClass.typeClass()
                        + ": " + t.getMessage(), String.valueOf(dataClass.typeClass()), String.valueOf(result));
                return null;
            }
        }
        return result;
    }

    // ── Type-refs (TypeTagCheck's rules) ─────────────────────────────────

    /**
     * Consumes a container-shaped value's {@code annotation* type-ref?} framing and checks the type-ref
     * against {@code target}: a built-in name belongs on a token, not here, and any other name must name the
     * target. Call it where the framing would otherwise just be skipped -- the cursor is left on the
     * core-value either way, so a reported problem never changes what is read next.
     */
    private void containerFraming(TsonReadContext ctx, DataClass target) {
        Optional<String> typeRef = EventSkip.annotationsAndTypeRef(ctx);
        checkContainerTypeRef(ctx, typeRef, target);
    }

    /** {@link #containerFraming}'s check alone, for a caller that consumed the framing itself (a record with an annotations carrier). */
    private void checkContainerTypeRef(TsonReadContext ctx, Optional<String> typeRef, DataClass target) {
        if (typeRef.isEmpty()) {
            return;
        }
        String name = typeRef.get();
        if (atoms.instance(name).isPresent()) {
            TypeTagCheck.notScalar(ctx, name, ctx.peek());
        } else if (!(hostTypes && TypeTagCheck.names(target, name)) && !preserveUnknownTypeRefs) {
            TypeTagCheck.unknown(ctx, name, target, hostTypes, TypeTagCheck.names(target, name));
        }
    }

    // ── Atoms: built-in vocabulary (§5) or identification (BaseTypeResolver) + binding (AtomBinder) ──

    private Object bindAtom(TsonReadContext ctx, DataClassAtom dataClass) {
        Optional<String> typeRef = EventSkip.annotationsAndTypeRef(ctx);
        TsonEvent e = ctx.peek();
        if (e instanceof VoidEvent) {
            ctx.next();
            return bindBaseValue(ctx, new BaseValue.VoidValue(), dataClass.dataClass());
        }
        if (!(e instanceof TokenEvent token)) {
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "expected a token for " + dataClass.typeClass()
                    + ", found " + TypeTagCheck.describe(e),
                    "a token", TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        ctx.next();
        try {
            return bindToken(ctx, dataClass, typeRef, token);
        } catch (LimitExceededException limit) {
            // A library refused the text for its length, which only the token places.
            throw limit.at(token.position());
        }
    }

    private Object bindToken(TsonReadContext ctx, DataClassAtom dataClass, Optional<String> typeRef,
            TokenEvent token) {
        Class<?> target = dataClass.dataClass();
        if (typeRef.isPresent()) {
            Optional<RuntimeAtom<?, ?>> tagged = atoms.instance(typeRef.get());
            if (tagged.isPresent()) {
                SchemalessAtomReads.TaggedRead read = reads.tagged(typeRef.get(), tagged.get(), target);
                if (read.read() == null) {
                    ctx.report(Diagnostic.Code.BIND_MISMATCH, "!" + typeRef.get() + " " + read.refusal(),
                            target.getName(), "!" + typeRef.get());
                    return null;
                }
                return bindBuiltin(ctx, read.read(), token.text(), target);
            }
            // Not a built-in: only a name the target class declares outright gets through -- see the class
            // Javadoc on why an atom position takes `declares` rather than `names`.
            boolean declared = TypeTagCheck.declares(dataClass, typeRef.get());
            if (!(hostTypes && declared) && !preserveUnknownTypeRefs) {
                TypeTagCheck.unknown(ctx, typeRef.get(), dataClass, hostTypes, declared);
                return null;
            }
        }

        // No type-ref, so the target class is what types this position, and the atom that reads it reads the
        // token -- the same answer a schema declaring that type would give, form included (`12` and `"12"`
        // are one int32). See AtomVocabulary.atomReading, and [TSON-DATA] §4.1 for why a class-typed
        // position is not [TSON-DATA] §4.1's schemaless one.
        SchemalessAtomReads.HostRead host = reads.untagged(target);
        if (host.refusal() != null) {
            ctx.report(Diagnostic.Code.BIND_MISMATCH, "cannot bind to " + target + ": " + host.refusal(),
                    target.getName(), "(unbindable)");
            return null;
        }
        if (host.read() != null) {
            return bindBuiltin(ctx, host.read(), token.text(), target);
        }
        // Nothing types this position after all: no atom reads the target class, so §4's resolution is
        // what the token gets -- `char`, `Object`, and any host type the vocabulary does not name.
        return bindBaseValue(ctx, BaseTypeResolver.resolve(new TokenValue(token.text(), token.form())), target);
    }

    /** §2.5's repeat, reported wherever the field was noticed to be one. */
    private static void reportRepeat(TsonReadContext ctx, String name, DataClass dataClass) {
        ctx.field(name).report(Diagnostic.Code.DUPLICATE_FIELD,
                "duplicate field '" + name + "' for " + dataClass.typeClass()
                        + " -- a record states each field at most once (§2.5), and the repeat "
                        + "states a value for nothing",
                "each field stated once", "'" + name + "' stated again");
    }

    private Object bindBaseValue(TsonReadContext ctx, BaseValue value, Class<?> target) {
        try {
            return AtomBinder.bind(value, target);
        } catch (DataBindException e) {
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, e.getMessage(), "a value bindable to " + target, String.valueOf(value));
            return null;
        }
    }

    /**
     * A rejection reports the atom's own {@code expected} -- the constraint that failed, not the type-ref the
     * author wrote, which the diagnostic's {@code path} and the document itself already say.
     *
     * <p>Which code it carries is {@link AtomRefusal}'s: §8.1 files a contract rejection as a resolver error
     * and a range violation as a validation one, and that mapping is stated once for both encodings rather
     * than copied into each reader that catches an {@code AtomTypeException}.
     */
    private Object bindBuiltin(TsonReadContext ctx, MethodHandle read, String text, Class<?> target) {
        try {
            return AtomReads.read(read, text);
        } catch (RuntimeException e) {
            return refused(ctx, e, text, target);
        }
    }

    private static Object refused(TsonReadContext ctx, RuntimeException e, String text, Class<?> target) {
        AtomRefusal refusal = AtomRefusal.of(e, text, target);
        ctx.report(refusal.code(), refusal.message(), refusal.expected(), refusal.actual());
        return null;
    }

    // ── Records ──────────────────────────────────────────────────────────

    /**
     * A component whose declared type is {@code io.ltr8.bind.annotation.Annotations} is populated not from a same-named
     * authored field but directly from the record value's *own* wire annotations (§3.1). The record names
     * its own carrier ({@link DataClassRecord#annotationsCarrier()}), settled during analysis, so there is
     * nothing to detect or validate here. Field values' own annotations are never captured -- only the
     * record value's, matching the tree-based reader's own deliberate scope limit.
     *
     * <p><b>A field the class does not declare is reported</b> ({@code UNRECOGNIZED_FIELD}) and then
     * discarded unread, which is the same treatment {@code RecordAbstractReader} gives one under a schema.
     * Discarding it silently is the tempting default and is wrong for a reason that has nothing to do with
     * tidiness: <b>a field added in a later version can change what the fields this class does read
     * mean</b> -- a {@code currency} beside an {@code amount}, a {@code unit} beside a {@code quantity}, an
     * {@code encoding} beside a {@code payload}. A reader that drops it has not read a subset of the
     * document; it has read a different document and cannot tell. The class is the schema on this path, and
     * a closed reading is what makes that claim mean anything. {@link #ignoringUnknownFields} is the opt-out
     * for a caller who has decided otherwise, and it is deliberately the derived reader rather than the
     * default -- the safe reading should be the one nobody has to know to ask for.
     */
    private Object bindRecord(TsonReadContext ctx, DataClassRecord dataClass) {
        DataClassField[] fields = dataClass.fields();
        DataClassField carrier = dataClass.annotationsCarrier().orElse(null);
        Annotations captured = Annotations.empty();

        if (carrier != null) {
            // UNVALIDATED: no governing schema on this path, so an annotation's value is read structurally
            // and nothing is checked against a declared type -- the same treatment the schemaless tree
            // reader gives it.
            captured = toAnnotations(AnnotationCapture.annotations(ctx, AnnotationTypes.UNVALIDATED, structural));
            checkContainerTypeRef(ctx, EventSkip.typeRef(ctx), dataClass);
        } else {
            containerFraming(ctx, dataClass);
        }

        boolean empty;
        TsonEvent e = ctx.peek();
        if (e instanceof RecordStart) {
            ctx.next();
            empty = false;
        } else if (e instanceof EmptyBraceEvent) {
            ctx.next();
            empty = true;
        } else {
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "expected a record for " + dataClass.typeClass()
                    + ", found " + TypeTagCheck.describe(e),
                    "a record", TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        // Marked here, not on entry: the framing above is the enclosing read's concern, not this record's --
        // see ConstructionGuard, and RecordBindReader, which marks at the same point.
        int mark = ConstructionGuard.mark(ctx);

        Map<String, Integer> indexByName = dataClass.fieldIndex();

        Object[] construct = new Object[fields.length];
        boolean[] seen = new boolean[fields.length];

        // The carrier takes no part in field matching: it is filled from what was captured above and marked
        // seen, so the "required field never appeared" pass below skips it.
        for (int i = 0; i < fields.length; i++) {
            if (fields[i] == carrier) {
                construct[carrier.index()] = captured;
                seen[i] = true;
            }
        }

        // §2.5's "each field at most once" is about the *document*, so it holds for a field the class does
        // not declare as much as for one it does -- but only the latter needs remembering: `seen` already
        // records every declared field that has arrived. So the set below exists for the undeclared ones
        // alone and is built only if one turns up, which for a document matching its class is never.
        Set<String> statedUnknown = null;

        if (!empty) {
            while (!(ctx.peek() instanceof RecordEnd)) {
                // See RecordAbstractReader.readFields: a name §8.2 refused was never read, so it draws no
                // verdict here either. The delta across this one pull is exactly "this name was refused".
                int reportedBeforeName = ctx.reported();
                FieldName fieldName = (FieldName) ctx.next();
                boolean nameRefused = ctx.reported() > reportedBeforeName;

                Integer idx = indexByName.get(fieldName.name());
                if (idx == null) {
                    if (statedUnknown == null) {
                        statedUnknown = new HashSet<>();
                    }
                    if (!statedUnknown.add(fieldName.name())) {
                        reportRepeat(ctx, fieldName.name(), dataClass);
                    }
                    if (!ignoreUnknownFields && !nameRefused) {
                        ctx.field(fieldName.name()).report(Diagnostic.Code.UNRECOGNIZED_FIELD,
                                "unknown field '" + fieldName.name() + "' for " + dataClass.typeClass()
                                        + " -- the class declares (" + declaredNames(fields, carrier) + ")",
                                declaredNames(fields, carrier), fieldName.name());
                    }
                    EventSkip.dataValue(ctx); // reported or not, the value is discarded unread
                    continue;
                }
                if (seen[idx]) {
                    reportRepeat(ctx, fieldName.name(), dataClass);
                }
                construct[fields[idx].index()] = bindField(ctx, fields[idx]);
                seen[idx] = true; // last occurrence wins (§2.5), reached by overwrite
            }
            ctx.next(); // RecordEnd
        }

        for (int i = 0; i < fields.length; i++) {
            if (seen[i]) {
                continue;
            }
            DataClassField field = fields[i];
            if (field.isRequired()) {
                ctx.field(field.name()).report(Diagnostic.Code.FIELD_REQUIRED,
                        "missing required field '" + field.name() + "' for " + dataClass.typeClass(),
                        "a value for '" + field.name() + "'", "(missing)");
            }
            construct[field.index()] = null;
        }

        return construct(ctx, dataClass.constructor(), construct, mark, dataClass.typeClass(), Handed.VALUE);
    }

    /** The names this class declares, for a message that has to say what was expected. */
    private static String declaredNames(DataClassField[] fields, DataClassField carrier) {
        StringBuilder names = new StringBuilder();
        for (DataClassField field : fields) {
            if (field == carrier) {
                continue;
            }
            if (!names.isEmpty()) {
                names.append(", ");
            }
            names.append(field.name());
        }
        return names.toString();
    }

    /**
     * One record field's value: the void sentinel {@code _} binds to {@code null} (a required field left {@code _}
     * is a {@code FIELD_REQUIRED} problem), anything else binds recursively.
     */
    private Object bindField(TsonReadContext ctx, DataClassField field) {
        if (ctx.peek() instanceof VoidEvent) {
            ctx.next();
            if (field.isRequired()) {
                ctx.field(field.name()).report(Diagnostic.Code.FIELD_REQUIRED,
                        "required field '" + field.name() + "' is present but absent ('_')",
                        "a value for '" + field.name() + "'", "_");
            }
            return null;
        }
        return bind(ctx.field(field.name()), field.dataClass());
    }

    // ── Arrays ───────────────────────────────────────────────────────────

    private Object bindArray(TsonReadContext ctx, DataClassArray dataClass) {
        containerFraming(ctx, dataClass);
        if (!(ctx.peek() instanceof ArrayStart)) {
            TsonEvent e = ctx.peek();
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "expected an array for " + dataClass.typeClass()
                    + ", found " + TypeTagCheck.describe(e),
                    "an array", TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        ctx.next();
        int mark = ConstructionGuard.mark(ctx);
        DataClass elementClass = dataClass.arrayDataClass();
        List<Object> buffered = new ArrayList<>();
        int index = 0;
        while (!(ctx.peek() instanceof ArrayEnd)) {
            buffered.add(bind(ctx.index(index), elementClass));
            index++;
        }
        ctx.next(); // ArrayEnd
        if (ConstructionGuard.abandoned(ctx, mark)) {
            // Before allocating, not just before returning -- a failed element is buffered as null, and
            // storing one into a primitive-component array throws NPE out of `put`'s own MethodHandle.
            return null;
        }

        try {
            Object arrayData = dataClass.constructor().invoke(buffered.size());
            Object iterator = dataClass.iterator().invoke(arrayData);
            for (Object element : buffered) {
                dataClass.put().invoke(arrayData, iterator, element);
            }
            return arrayData;
        } catch (Throwable t) {
            ctx.report(BindingDiagnostics.rejectedByClass(dataClass.typeClass(), Handed.ELEMENTS, t));
            return null;
        }
    }

    // ── Maps ─────────────────────────────────────────────────────────────

    /**
     * A map key is a full {@code data-value} (§2.6), bound recursively exactly like a value is.
     * {@code {}} binds to an empty map (§2.8's deferred choice, resolved to a map here since the
     * target says map), and the void sentinel {@code _} in key position is rejected (§2.9).
     */
    private Object bindMap(TsonReadContext ctx, DataClassMap dataClass) {
        containerFraming(ctx, dataClass);
        boolean empty;
        TsonEvent e = ctx.peek();
        if (e instanceof MapStart) {
            ctx.next();
            empty = false;
        } else if (e instanceof EmptyBraceEvent) {
            ctx.next();
            empty = true;
        } else {
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "expected a map for " + dataClass.typeClass()
                    + ", found " + TypeTagCheck.describe(e),
                    "a map", TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        int mark = ConstructionGuard.mark(ctx);
        Object mapData;
        try {
            mapData = dataClass.constructor().invoke(0);
        } catch (Throwable t) {
            ctx.report(BindingDiagnostics.rejectedByClass(dataClass.typeClass(), Handed.ENTRIES, t));
            mapData = null;
        }
        if (empty) {
            return mapData; // EmptyBraceEvent already consumed; no MapEnd for {}
        }
        DataClass keyClass = dataClass.keyDataClass();
        DataClass valueClass = dataClass.valueDataClass();
        Set<Object> statedKeys = new HashSet<>();
        while (!(ctx.peek() instanceof MapEnd)) {
            if (ctx.peek() instanceof VoidEvent) {
                ctx.next(); // the void key itself
                ctx.report(Diagnostic.Code.TYPE_MISMATCH, "the void sentinel '_' must not appear as a map key "
                        + "(§2.9) for " + dataClass.typeClass(), "a real map key", "_");
                ctx.next(); // MapArrow
                EventSkip.dataValue(ctx);
                continue;
            }
            int beforeKey = ctx.reported();
            Object key = bind(ctx, keyClass);
            if (ctx.reported() == beforeKey && !statedKeys.add(ValueIdentity.of(atoms, key))) {
                // §2.6, by bound key value -- a key that failed to bind is left out, since it is not a
                // key the document stated and a second failure would otherwise read as a repeat of it.
                ctx.report(Diagnostic.Code.DUPLICATE_MAP_KEY,
                        "duplicate key '" + key + "' for " + dataClass.typeClass() + " -- a map states each "
                                + "key at most once (§2.6), and the repeat states an entry for nothing",
                        "each key stated once", "'" + key + "' stated again");
            }
            ctx.next(); // MapArrow
            Object value = bind(ctx, valueClass);
            // Not once the value is lost: a refused key or value travels as null (ConstructionGuard).
            if (!ConstructionGuard.abandoned(ctx, mark)) {
                try {
                    dataClass.put().invoke(mapData, key, value);
                } catch (Throwable t) {
                    ctx.report(BindingDiagnostics.rejectedByClass(dataClass.typeClass(), Handed.ENTRIES, t));
                }
            }
        }
        ctx.next(); // MapEnd
        return ConstructionGuard.abandoned(ctx, mark) ? null : mapData;
    }

    // ── Tuples ───────────────────────────────────────────────────────────

    /** A tuple is array-shaped on the wire (§5.3), not record-shaped -- so {@code {}} is never a reading, only {@code []}. Arity is fixed and exact. */
    private Object bindTuple(TsonReadContext ctx, DataClassTuple dataClass) {
        containerFraming(ctx, dataClass);
        if (!(ctx.peek() instanceof ArrayStart)) {
            TsonEvent e = ctx.peek();
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "expected an array for tuple " + dataClass.typeClass()
                    + ", found " + TypeTagCheck.describe(e),
                    "an array", TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        ctx.next();
        // Marked past the framing, matching bindRecord and TupleBindReader -- see ConstructionGuard.
        int mark = ConstructionGuard.mark(ctx);

        DataClassElement[] slots = dataClass.elements();
        Object[] construct = new Object[slots.length];
        int index = 0;
        boolean reportedExtra = false;
        while (!(ctx.peek() instanceof ArrayEnd)) {
            if (index >= slots.length) {
                if (!reportedExtra) {
                    ctx.report(Diagnostic.Code.WRONG_ARITY, "tuple " + dataClass.typeClass() + " has " + slots.length
                            + " elements, found more", slots.length + " elements", "more than " + slots.length);
                    reportedExtra = true;
                }
                EventSkip.dataValue(ctx);
                index++;
                continue;
            }
            construct[index] = bind(ctx.index(index), slots[index].dataClass());
            index++;
        }
        ctx.next(); // ArrayEnd
        if (index < slots.length) {
            ctx.report(Diagnostic.Code.WRONG_ARITY, "tuple " + dataClass.typeClass() + " has " + slots.length
                    + " elements, found " + index, slots.length + " elements", String.valueOf(index));
        }

        return construct(ctx, dataClass.constructor(), construct, mark, dataClass.typeClass(), Handed.POSITIONS);
    }

    // ── Unions ───────────────────────────────────────────────────────────

    /**
     * Disambiguated by the value's own type annotation (§3.2's {@code !typeName}), resolved most-explicit
     * first: a member's {@link Typename}, then the built-in vocabulary, then a member's simple class name
     * matched case-insensitively (so {@code !circle} matches a Java class {@code Circle} without every
     * fixture being annotated). The type-ref is consumed here; the value's remaining core-value is then
     * bound as the resolved member.
     *
     * <p><b>The vocabulary comes before any Java name</b>, which is the order {@link #bindAtom} already
     * takes: a type-ref is a TSON type name, so a union whose members are built-in host types --
     * {@code java.net.InetAddress}, {@code io.ltr8.internet.CidrNetwork} -- is selected by {@code !ipv4} and
     * {@code !cidr4}, the names every reader of the document knows. The simple-name pass still answers
     * {@code !inet4address} behind it, and is not narrowed to exclude a member the vocabulary names:
     * {@code !circle} for a {@code Circle} is the same rule, so restricting it would be one rule for a
     * consumer's own types and another for the JDK's.
     */
    private Object bindUnion(TsonReadContext ctx, DataClassUnion dataClass) {
        Optional<String> typeRef = EventSkip.annotationsAndTypeRef(ctx);
        if (typeRef.isEmpty()) {
            TsonEvent e = ctx.peek();
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "union type " + dataClass.typeClass()
                    + " requires a type annotation (!typeName) to disambiguate members", "a !typeName",
                    TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        if (!hostTypes && atoms.instance(typeRef.get()).isEmpty()) {
            TypeTagCheck.unknownUnionMember(ctx, typeRef.get(), dataClass.typeClass());
            EventSkip.coreValue(ctx);
            return null;
        }
        Class<?> member = resolveUnionMember(dataClass, typeRef.get());
        if (member == null) {
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "no member of union " + dataClass.typeClass()
                    + " matches type name '" + typeRef.get() + "'",
                    "one of " + describeMembers(dataClass), typeRef.get());
            EventSkip.coreValue(ctx);
            return null;
        }
        DataClass memberDataClass = descriptorFor(ctx, member);
        if (memberDataClass == null) {
            EventSkip.coreValue(ctx);
            return null;
        }
        return bind(ctx, memberDataClass);
    }

    /**
     * <b>Resolve the name to a class, then ask whether the union admits it.</b> That is the shape, and it
     * matters because a non-sealed union's listed members are not the whole of its membership:
     * {@link DataClassUnion#isMemberType} admits and registers an implementation of an open member, but it
     * takes a {@code Class} where a read holds a name. A scan of the listed members can only ever find what
     * is already listed.
     *
     * <ol>
     * <li><b>The built-in vocabulary</b>, which is closed and the format's own, so it answers before any
     *     binder a deployment configures -- the order {@link #bindAtom} takes. Its answer is which listed
     *     member the family reads, and that is complete rather than a shortcut: every built-in host type is
     *     a final class ({@code UUID}, {@code Inet4Address}, {@code CidrInet4Network}), so it can never be
     *     an unlisted implementation of an open member.
     * <li><b>The context's own {@link io.ltr8.bind.DataNameBinder}</b> -- the one pass that resolves a name
     *     to a class outright, and so the only one that reaches a member nothing has registered yet. Where
     *     it is configured it is the authority on what a name means, the standing
     *     {@code VariantBindReader.isMember} already gives it: a name that is not the class's own is
     *     recorded nowhere else. A miss falls through rather than failing.
     * </ol>
     *
     * <p><b>The scans behind those cover the opposite gap, not a smaller one.</b> Discovery reaches a member
     * that is not listed; a scan reaches a listed member whose name no binder resolves -- and that is every
     * member in an unconfigured context, since {@code DefaultDataNameBinder} searches configured packages
     * and {@code DataBindContext.Builder} defaults that set to empty. So {@code !circle} finding a
     * {@code Circle} is the scan's doing and not the binder's. It is also every {@code @Typename}, which the
     * binder mangles to a class name that does not exist ({@code sq} to {@code Sq}), and every casing the
     * mangle does not produce, the scan being case-insensitive where {@code Class.forName} is not.
     *
     * <p><b>Only one union shape has unlisted members at all</b> ({@code UnionBinder}): a sealed type
     * lists its permitted subclasses and {@code @Union({...})} lists its argument, both complete at
     * analysis. It is {@code @Union} with no value on a non-sealed type that starts empty and grows, so
     * discovery is narrow -- and it is also the only shape that had the ordering bug it fixes.
     *
     * <p><b>What neither route reaches</b> is a member that is unlisted <em>and</em> named something no
     * binder resolves -- a {@code @Typename} on an implementation of an open member that nothing has
     * registered. There is no reverse index from an annotation's value to the class carrying it, so such a
     * name is findable only by asking a class that nothing has yet named. Closing it would take a classpath
     * scan; a deployment that wants those reachable configures the binder, which is what makes them
     * discoverable in the first place.
     *
     * <p><b>Two scans rather than one</b>, so that a member's declared {@code @Typename} beats another
     * member's incidental class name where both claim the wire name -- an explicit declaration is the one
     * the author meant. Collapsing them does not merely reorder that case: {@code TypeTagCheck#names} is
     * case-insensitive and matches an un-annotated {@code Foo} against {@code !foo}, so one loop would
     * answer {@code Foo} for both spellings and leave a {@code @Typename("foo")} sibling unaddressable.
     */
    private Class<?> resolveUnionMember(DataClassUnion dataClass, String typeName) {
        Optional<RuntimeAtom<?, ?>> named = atoms.instance(typeName);
        if (named.isPresent()) {
            return memberReadBy(dataClass, named.get());
        }
        Class<?> discovered = discoveredMember(dataClass, typeName);
        if (discovered != null) {
            return discovered;
        }
        for (Class<?> member : dataClass.memberTypes()) {
            if (TypeTagCheck.declares(member, typeName)) {
                return member;
            }
        }
        for (Class<?> member : dataClass.memberTypes()) {
            if (TypeTagCheck.names(member, typeName)) {
                return member;
            }
        }
        return null;
    }

    /**
     * The class {@code typeName} denotes under this context's own name binder, if the union admits it.
     *
     * <p><b>What a non-sealed union's member list does not contain.</b> A union built over an open
     * permitted type cannot know its implementations at analysis time, so members are registered as they
     * are met -- and every route that registers one is holding an instance or a class already: the object
     * writer, {@code ltr8-bind}'s mappers, and the analysis of the member itself. A read holds a name, so
     * before this the list only ever grew as a side effect of something else in the process, and the same
     * document bound or failed depending on whether anything had written that member first.
     *
     * <p>Resolving the descriptor is what registers it -- a class joins its open unions once its descriptor
     * is cached -- so {@link DataClassUnion#isMemberType} is asked afterwards and
     * answers about a list that now holds the candidate. It still answers {@code false} for a class the
     * union does not admit, which is the case this must not turn into a bind.
     *
     * <p>A name no binder resolves is not an error here: it is one of the ordinary ways a type-ref fails to
     * name a member, and the caller reports it as that.
     */
    private Class<?> discoveredMember(DataClassUnion dataClass, String typeName) {
        try {
            Class<?> candidate = context.getDescriptor(typeName).typeClass();
            return dataClass.isMemberType(candidate) ? candidate : null;
        } catch (DataBindException | RuntimeException e) {
            return null;
        }
    }

    /**
     * The one member read untagged by an atom of {@code atom}'s constructor, or {@code null} where none is or several
     * are -- two members of one constructor is a union nothing could disambiguate, and saying so beats picking the
     * first.
     */
    private Class<?> memberReadBy(DataClassUnion dataClass, RuntimeAtom<?, ?> atom) {
        Class<?> found = null;
        for (Class<?> member : dataClass.memberTypes()) {
            RuntimeAtom<?, ?> memberAtom = reads.untagged(member).atom();
            if (memberAtom != null && memberAtom.definition().getClass() == atom.definition().getClass()) {
                if (found != null) {
                    return null;
                }
                found = member;
            }
        }
        return found;
    }


    private static String describeMembers(DataClassUnion dataClass) {
        StringBuilder sb = new StringBuilder("[");
        Class<?>[] members = dataClass.memberTypes();
        for (int i = 0; i < members.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(members[i].getSimpleName());
        }
        return sb.append(']').toString();
    }

    // ── Shared helpers ───────────────────────────────────────────────────

    /**
     * Invokes {@code constructor} with the assembled arguments, unless anything was reported since {@code
     * mark} -- {@link ConstructionGuard}'s all-or-nothing rule, shared verbatim with the schema-driven
     * {@code RecordBindReader}/{@code TupleBindReader} so both bind paths abandon a value for the same
     * reasons. A caller in collecting mode has the diagnostics saying why. What the constructor throws -- its
     * own check, or an unboxing {@code NullPointerException} at a primitive -- is the class refusing the values,
     * reported as a {@code TYPE_MISMATCH}: with no schema the class is the contract ({@link BindingDiagnostics}).
     */
    private Object construct(TsonReadContext ctx, java.lang.invoke.MethodHandle constructor, Object[] arguments,
                             int mark, Class<?> typeClass, Handed handed) {
        if (ConstructionGuard.abandoned(ctx, mark)) {
            return null;
        }
        try {
            return constructor.invoke(arguments);
        } catch (Throwable t) {
            ctx.report(BindingDiagnostics.rejectedByClass(typeClass, handed, t));
            return null;
        }
    }


    /**
     * A boxed position ({@code Annotated<T>}): capture what was written at it, then read {@code T}.
     *
     * <p>The order is the whole mechanism and cannot be expressed as an argument list -- the capture must run
     * before the value's own read, so that the delegate's framing consumption finds nothing left. Reading
     * first would consume the annotations as part of the value's framing and discard them.
     */
    private Object bindAnnotated(TsonReadContext ctx, DataClassAnnotated boxed) {
        Annotations annotations = toAnnotations(AnnotationCapture.annotations(ctx, AnnotationTypes.UNVALIDATED,
                structural));
        Object value = bind(ctx, boxed.valueClass());
        try {
            return boxed.constructor().invoke(value, annotations);
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("failed to box an annotated value of " + boxed.typeClass(), t);
        }
    }


    /**
     * The tree reader's capture, as the binding-layer carrier. Both model the same §3.1 attachment; they
     * differ only in the value's Java form, which {@link Annotations} deliberately leaves as {@code Object}
     * because it depends on how the document was read -- here a {@code TsonValue}, since nothing on this path
     * declares what an annotation's value should bind to.
     */
    private static Annotations toAnnotations(List<TsonAnnotation> captured) {
        if (captured.isEmpty()) {
            return Annotations.empty();
        }
        List<Annotation> values = new ArrayList<>(captured.size());
        for (TsonAnnotation annotation : captured) {
            values.add(new Annotation(annotation.name(), annotation.value().map(node -> (Object) node)));
        }
        return Annotations.of(values);
    }
}
