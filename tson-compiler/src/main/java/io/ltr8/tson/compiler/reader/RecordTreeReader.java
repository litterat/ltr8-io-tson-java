package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonReadContext.FieldNameRule;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.schema.meta.EntryDisplayName;
import io.ltr8.tson.tree.*;
import io.ltr8.tson.tree.TsonVoid;
import io.ltr8.tson.tree.TsonRecord;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.tree.TsonValue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Tree mode's {@code record} reader -- reads a record-shaped value into a {@link TsonRecord} (name → {@link
 * TsonValue}, in schema-field order), the counterpart to the old DOM reader's plain {@code Map}. Every
 * shared concern (the compiled field list, shape checking, precomputed default/fixed values, single-pass
 * field reading) lives on {@link RecordAbstractReader}; this class only assembles the node. A field a read
 * doesn't produce (a missing required field, whose diagnostic is already reported) is simply omitted -- a
 * subsequent {@code get} of it yields {@link TsonMissing}.
 */
final class RecordTreeReader extends RecordAbstractReader<TsonValue> {

    public RecordTreeReader(String name, String displayName, RecordBody body, TsonTypeReaderResolver resolver,
                            ValueReaderContext context, SchemaLocation schemaLocation, AnnotationTypes annotationTypes,
                            FieldNameRule fieldNames) {
        // By schema type alone: a tree reader has no binding target to consult (see FieldReaders). A field whose
        // type a resolution in progress has not made ready yet decodes a held value as written, which a node wraps.
        super(name, displayName, body, context.atoms(), (field, declared) -> {
            TsonTypeReader<?> reader = FieldReaders.declared(resolver, context, context.atoms(), field, declared);
            return switch (reader) {
                case PendingTypeReader pending -> new AtomTreeReader(pending, pending.entry(), annotationTypes);
                case UnclosedApplicationReader unclosed -> new AtomTreeReader(unclosed, unclosed.application().text(),
                        annotationTypes);
                default -> reader;
            };
        }, schemaLocation, fieldNames);
        this.annotationTypes = annotationTypes;
        this.tag = context.tagOf(name);
        CompiledReaders.afterEveryReader(resolver, this::settleHeldValues);
    }

    /** The governing schema's annotation vocabulary, used to resolve and check this value's own annotations (§6). */
    private final AnnotationTypes annotationTypes;

    /** The tag the value carries: the entry's name, none for a record written in place ({@code tagOf}). */
    private final Optional<String> tag;

    public static final class Factory implements ValueReaderFactory {

        @Override
        public TsonTypeReader<?> create(String name, Top typeDefinition, ValueReaderContext context) {
            TsonTypeReaderResolver resolver = context.readers();
            if (!(typeDefinition instanceof RecordBody body)) {
                throw new IllegalStateException("'" + name + "' is not record-shaped: " + typeDefinition);
            }
            RecordTreeReader ownParser = new RecordTreeReader(name, context.displayName(name, typeDefinition),
                    body, resolver, context, context.locationOf(name),
                    AnnotationTypes.of(context), fieldNameRule(name, body, context));
            if (context.subtypesOf(name, typeDefinition).isEmpty()) {
                return ownParser;
            }
            return Subsumption.dispatching(name, typeDefinition, ownParser, context.namesMeaning(), resolver);
        }
    }

    @Override
    public TsonValue read(TsonReadContext ctx) {
        ctx = ctx.inRecord(schemaLocation);
        List<TsonAnnotation> annotations = AnnotationCapture.annotations(ctx, annotationTypes);
        int mark = ConstructionGuard.mark(ctx);
        ShapeResult shapeResult = expectRecordShape(ctx);
        if (shapeResult.shape() == Shape.MISMATCH) {
            return null;
        }
        Map<String, TsonValue> result = new LinkedHashMap<>();
        FieldSink fieldSink = (schemaIndex, decoded) -> putField(result, schemaIndex, decoded);
        boolean[] seen = switch (shapeResult.shape()) {
            case FIELDS -> readFields(ctx, fieldSink);
            case EMPTY -> new boolean[fields.size()];
            case POSITIONAL -> readPositional(ctx, fieldSink);
            case MISMATCH -> throw new IllegalStateException("unreachable");
        };
        TsonReadContext anchoredCtx = ctx.withPosition(shapeResult.anchor());
        for (int i = 0; i < fields.size(); i++) {
            if (!seen[i]) {
                putField(result, i, valueForMissingField(i, anchoredCtx));
            }
        }
        validateGroups(anchoredCtx, seen);
        if (ConstructionGuard.abandoned(ctx, mark)) {
            return null;   // tree mode is all-or-nothing too: no partial record to mistake for a valid one
        }
        return new TsonRecord(result, tag, annotations);
    }

    /**
     * [TSON-DATA] §2.9's "present with a void value", which a tree can hold and so does: {@code
     * { x: _  y: "h" }} reads with {@code x} present as a {@code TsonVoid}, where {@code { y: "h" }} reads
     * with no {@code x} at all. {@code get("x")} answers the two apart -- {@code isVoid()} against {@code
     * isMissing()} -- and {@code TsonTreeWriter} writes the first back as {@code _}.
     */
    @Override
    Object statedVoidValue() {
        return TsonVoid.instance();
    }

    /** Puts a decoded field value into {@code result} as a node, omitting a {@code null} (a missing field -- already reported). */
    private void putField(Map<String, TsonValue> result, int schemaIndex, Object decoded) {
        if (decoded != null) {
            result.put(fields.get(schemaIndex).name(), (TsonValue) decoded);
        }
    }
}
