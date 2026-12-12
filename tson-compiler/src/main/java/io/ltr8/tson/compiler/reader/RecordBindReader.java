package io.ltr8.tson.compiler.reader;


import io.ltr8.tson.base.diagnostics.BindingDiagnostics;
import io.ltr8.tson.base.diagnostics.BindingDiagnostics.Handed;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.*;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.compiler.atom.RawTokenParser;
import io.ltr8.tson.encoding.plan.Agreements;
import io.ltr8.tson.schema.meta.*;

import java.util.*;

/**
 * Object-binding mode's own {@code record} reader -- reads a record-shaped value into a real, bound
 * Java object via {@code descriptor}, a {@code ltr8-bind} {@link DataClassRecord} already resolved
 * for this record's own schema type name (resolving one is this class's caller's job, not this
 * class's).
 *
 * <p><b>{@code targetField}</b> (schema position -> bound {@code DataClassField}, or {@code null} if
 * the target class doesn't declare this schema field) is built once, right after {@link
 * RecordAbstractReader}'s own constructor returns, which is also where each field is rebound to what its
 * component holds -- so every inherited {@link #precomputedValue} entry, decoded once every reader exists, is
 * decoded through the field's bound parser. {@link RecordTreeReader} keeps the natural value, a plain {@code
 * Map} having no target to decode toward.
 *
 * <p><b>No separate "already filled" tracker is needed at all.</b>
 * {@link RecordAbstractReader#readFields}'s forward, single-pass, overwrite-on-duplicate design (see its own
 * Javadoc) gets §2.5's "last value wins" for free, so this class's {@link FieldSink} assigns into
 * {@code arguments[target.index()]} unconditionally every time {@code sink} runs, and the {@code boolean[]}
 * {@link RecordAbstractReader#readFields} returns is reused directly as the "does this field still need its
 * own required-or-default handling" signal for the second pass -- covering an unbound field (no
 * {@code arguments} slot to write into at all) the same way it covers a bound one, with no separate array
 * for that case.
 *
 * <p>Where the schema and the class disagree -- a field with no component, a component no field fills, a field's type
 * its component cannot carry -- is {@link Agreements}' verdict, refused here ({@code BindMismatchException}).
 *
 * <p>Everything shared with {@link RecordTreeReader} -- the compiled field list, the name lookup,
 * confirming a record-shaped value, precomputing default/fixed values -- lives on {@link
 * RecordAbstractReader}; this class holds only what's genuinely different about producing a real
 * bound object instead of a plain {@code Map}: the target-field lookup, binding each field's atom to what
 * its component holds, and constructor invocation.
 */
final class RecordBindReader extends RecordAbstractReader<Object> {

    private final DataClassRecord descriptor;
    private final DataClassField[] targetField;

    /**
     * The component receiving this value's own wire annotations (§3.1), if the bound class declares one.
     * Held apart from {@link #targetField}, which is keyed by <em>schema</em> field index and so has no slot
     * for a component the schema never mentions -- the carrier is filled from the framing, not from a field.
     */
    private final DataClassField annotationsCarrier;

    /**
     * What this record captures for <em>itself</em> -- discarding unless it declares a carrier, which drops
     * what it reads but still checks it (see {@link AnnotationTypes#discarding()}).
     * Distinct from {@link #annotationTypes}, which is the vocabulary in scope and is handed to nested
     * positions regardless: a record with no carrier of its own may still hold a field, or a map key, that
     * is boxed and does want them.
     */
    private final AnnotationTypes ownAnnotationTypes;
    private final AnnotationTypes annotationTypes;

    public RecordBindReader(String name, String displayName, RecordBody body, DataClassRecord descriptor,
                             TsonTypeReaderResolver resolver, ValueReaderContext context,
                             SchemaLocation schemaLocation,
                             AnnotationTypes annotationTypes) {
        super(name, displayName, body, tokenAware(name, descriptor.fields(),
                descriptor.annotationsCarrier().orElse(null), resolver, context, schemaLocation), schemaLocation,
                fieldNameRule(name, body, context));
        this.descriptor = descriptor;
        this.annotationsCarrier = descriptor.annotationsCarrier().orElse(null);
        this.annotationTypes = annotationTypes;
        this.ownAnnotationTypes = annotationsCarrier == null ? annotationTypes.discarding() : annotationTypes;
        this.targetField = new DataClassField[fields.size()];
        List<String> mismatches = new ArrayList<>();
        List<DataClassField> filled = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            CompiledField field = fields.get(i);
            DataClassField target = Agreements.component(descriptor, field.name());
            targetField[i] = target;
            String unheld = Agreements.unheld(field.name(), field.schema(), omitted(i), target);
            if (unheld != null) {
                mismatches.add(unheld);
            }
            if (target == null) {
                continue;
            }
            filled.add(target);
            // The component is the target at every depth below the field too (BindTargets), and the bridge and box
            // are applied here because this reader builds its constructor arguments itself -- ltr8-bind's binder,
            // which collects a record's arguments through their bridges, is the step a schema-driven read replaces.
            TsonTypeReader<?> rebound = BindTargets.to(field.parser(), field.schema().type(), target.dataClass(),
                    "field '" + field.name() + "'", "component '" + target.name() + "'",
                    new BindTargets.Site(field.name(), resolver, this.annotationTypes, context.agreements(),
                            mismatches, context.linked()::terminal), true);
            if (rebound != field.parser()) {
                fields.set(i, new CompiledField(field.name(), field.schema(), rebound));
            }
        }
        mismatches.addAll(Agreements.unfilled(descriptor, filled));
        if (!mismatches.isEmpty()) {
            throw new BindMismatchException(Agreements.recordRefusal(displayName, descriptor.typeClass(),
                    mismatches));
        }
        // After the rebinding above, so each default and pin is decoded through the reader its field binds with.
        CompiledReaders.afterEveryReader(resolver, this::settleHeldValues);
    }

    /** The component a schema field binds to, the carrier excluded, before an instance exists ({@link #tokenAware}). */
    private static DataClassField findTargetField(DataClassField[] classFields, DataClassField carrier,
                                                   String fieldName) {
        for (DataClassField classField : classFields) {
            if (classField != carrier && classField.name().equals(fieldName)) {
                return classField;
            }
        }
        return null;
    }

    /**
     * Field readers that give a slot whose bound component is a {@link io.ltr8.tson.schema.meta.Token} the
     * token itself rather than the value it denotes.
     *
     * <p><b>Why a slot can want the raw token.</b> A component declared {@code Token} wants what was written: {@code
     * meta.record_field}'s own fixed and default values are read later by the field's declared type and compared
     * against what a document writes. A decoded host object cannot fill one, and §8.2 wants the spelling kept.
     *
     * <p>The choice has to be made before the read, and it is made per field, so two slots of one schema
     * type that bind different components each get what they want.
     */
    private static FieldReaders tokenAware(String name, DataClassField[] classFields, DataClassField carrier,
                                            TsonTypeReaderResolver resolver, ValueReaderContext context,
                                            SchemaLocation location) {
        return (fieldName, field) -> {
            DataClassField target = findTargetField(classFields, carrier, fieldName);
            if (target != null && target.type() == io.ltr8.tson.schema.meta.Token.class) {
                return AtomTypeReader.of(name, RawTokenParser.INSTANCE, location);
            }
            // Otherwise by the field's declared type, as tree mode does -- see FieldReaders.byType.
            return FieldReaders.declared(resolver, context, fieldName, field);
        };
    }

    /**
     * {@code null}, which is all a bound object has: a Java component holds no third state between "set to
     * nothing" and "never set", so a field written {@code _} and one never written arrive alike. Tree mode
     * keeps [TSON-DATA] §2.9's distinction ({@code RecordTreeReader}); here it has nowhere to live, and
     * inventing somewhere would be a change to what a consumer's own class means.
     */
    @Override
    Object statedVoidValue() {
        return null;
    }

    /** The class this record builds, which a field holding it must be able to hold ({@link BindTargets}). */
    Class<?> boundClass() {
        return descriptor.typeClass();
    }

    @Override
    public Object read(TsonReadContext ctx) {
        ctx = ctx.inRecord(schemaLocation);
        // Hoisted ahead of the shape check, like the tree readers: the base consumes the framing and
        // discards it, so capturing first leaves that call a no-op. Nothing to *keep* when the bound class
        // declares no carrier -- ownAnnotationTypes is then discarding, which still checks what it drops.
        Annotations annotations = AnnotationCapture.bound(ctx, ownAnnotationTypes);
        ShapeResult shapeResult = expectRecordShape(ctx);
        if (shapeResult.shape() == Shape.MISMATCH) {
            return null;
        }
        int mark = ConstructionGuard.mark(ctx);
        Object[] arguments = new Object[descriptor.fields().length];
        if (annotationsCarrier != null) {
            // Always written, even when nothing was annotated: `arguments` is sized by the Java class and
            // filled only through matched schema fields, so a component the schema never mentions would
            // otherwise reach the constructor as null.
            arguments[annotationsCarrier.index()] = annotations;
        }

        TsonReadContext fieldCtx = ctx;
        FieldSink sink = (schemaIndex, decoded) -> {
            DataClassField target = targetField[schemaIndex];
            if (target != null) {
                arguments[target.index()] = decoded;
                return;
            }
            // Only a FIXED field gets here: any other field with no component fails when the reader is built.
            // A stated FIXED value has already been checked against the schema's own, which settles it, so
            // there is nothing to keep.
        };
        boolean[] seen = switch (shapeResult.shape()) {
            case FIELDS -> readFields(ctx, sink);
            case EMPTY -> new boolean[fields.size()];
            case POSITIONAL -> readPositional(ctx, sink);
            case MISMATCH -> throw new IllegalStateException("unreachable");
        };

        TsonReadContext anchoredCtx = ctx.withPosition(shapeResult.anchor());
        for (int i = 0; i < fields.size(); i++) {
            if (seen[i]) {
                continue;
            }
            DataClassField target = targetField[i];
            Object defaulted = valueForMissingField(i, anchoredCtx);
            if (target != null) {
                arguments[target.index()] = defaulted;
            }
        }
        validateGroups(anchoredCtx, seen);

        if (ConstructionGuard.abandoned(ctx, mark)) {
            return null; // see ConstructionGuard: bind mode never builds out of a document already reported
        }
        try {
            return descriptor.constructor().invoke(arguments);
        } catch (Throwable t) {
            // The constructor is the class's own code: what it throws is its refusal (BindingDiagnostics).
            ctx.report(BindingDiagnostics.rejectedUnderSchema(descriptor.typeClass(), Handed.VALUE, t));
            return null;
        }
    }


    /**
     * Validates what {@link #RecordBindReader} needs before ever constructing one, and owns the decision about whether
     * a record-shaped declaration also needs subtype dispatch. Which class an entry binds to is the compile's binding's
     * answer ({@link ValueReaderContext#bound}); {@code context}, fixed at this factory's construction, describes only
     * what no entry names -- a labelled choice's members.
     *
     * <p><b>Three real shapes, not two.</b> When {@code context.subtypesOf(name, typeDefinition)} is empty, {@code
     * name} must resolve to a {@link DataClassRecord} -- the ordinary case, no dispatch wrapper at
     * all. When it's non-empty, two further shapes exist, told apart by what {@code name} itself
     * resolves to: a {@link DataClassUnion} is the real fixture's own shape for a pure marker root
     * ({@code top}/{@code atom}/{@code product}/{@code sum}: an empty record body with a huge subtype
     * list, bound to a Java sealed interface with nothing instantiable of its own) -- {@code
     * ownParser} there is a stand-in that unconditionally throws if ever reached, since there's no
     * real Java object "just {@code top}" could construct, so every genuine value at such a position
     * must carry an explicit subtype type-ref. A {@link DataClassRecord} instead -- {@code text_type}
     * is the one real fixture case, directly instantiable as a plain {@link
     * io.ltr8.tson.schema.unicode.TextType} *and* composed on top of by {@code uri_type}/{@code
     * regex_type}/{@code email_type} -- means {@code ownParser} is a real, reachable {@link
     * RecordBindReader} for the declaration's own body; dispatch to a named subtype is bounded by the
     * schema's own {@code subtypes()} list, not by any Java type, via {@link VariantSchemaReader} (see
     * that class's own Javadoc for why the same dispatcher DOM mode always uses fits this case too).
     */
    public static final class Factory implements ValueReaderFactory {

        private final DataBindContext context;

        public Factory(DataBindContext context) {
            this.context = context;
        }

        @Override
        public TsonTypeReader<?> create(String name, Top typeDefinition, ValueReaderContext context) {
            TsonTypeReaderResolver resolver = context.readers();
            if (!(typeDefinition instanceof RecordBody body)) {
                throw new IllegalStateException(
                        "'" + name + "' is not record-shaped: " + typeDefinition);
            }
            if (context.tagOf(name).isEmpty()) {
                // A record in place has no name a binding map holds: the component holding it says its class.
                return new RecordInPlaceBindReader(name, body, context);
            }
            DataClass dataClass = descriptorFor(name, context);

            if (context.subtypesOf(name, typeDefinition).isEmpty()) {
                if (dataClass instanceof DataClassUnion union) {
                    String displayName = context.displayName(name, typeDefinition);
                    return new GroupUnionBindReader(name, displayName, body,
                            labelledChoice(displayName, body, union), resolver, context.locationOf(name),
                            fieldNameRule(name, body, context));
                }
                return new RecordBindReader(name, context.displayName(name, typeDefinition), body,
                        requireRecord(name, dataClass), resolver, context,
                        context.locationOf(name), AnnotationTypes.of(context));
            }

            if (dataClass instanceof DataClassUnion union) {
                TsonTypeReader<?> noOwnData = ctx -> {
                    ctx.report(Diagnostic.Code.TYPE_MISMATCH,
                            "'" + name + "' has no data of its own to bind -- provide an explicit type annotation "
                                    + "(!typeName) naming one of its subtypes " + context.subtypesOf(name, typeDefinition),
                            "an explicit type annotation naming one of " + context.subtypesOf(name, typeDefinition),
                                    "(none)");
                    return null;
                };
                // Membership is decided through this context's own binder, which is the only thing that
                // knows a schema name is not always its class's own (set -> ArrayBody, and the rest of §5's
                // array family with it). Unresolvable is not an error here -- it just is not a member.
                return new VariantBindReader(name, noOwnData, union, resolver,
                        member -> context.boundClass(member).orElse(null));
            }

            if (dataClass instanceof DataClassRecord record) {
                RecordBindReader ownParser = new RecordBindReader(name, context.displayName(name, typeDefinition),
                        body, record, resolver, context,
                        context.locationOf(name), AnnotationTypes.of(context));
                return Subsumption.dispatching(name, typeDefinition, ownParser, context.namesMeaning(), resolver);
            }

            throw notRecordShaped(name, dataClass);
        }

        /**
         * The union members of an <b>untagged labelled choice</b>, keyed by the schema field each one
         * carries -- see {@link GroupUnionBindReader}.
         *
         * <p>Everything that must line up is checked rather than assumed: the schema body is one non-optional
         * group of one-field options covering every field it declares -- exclusive alternatives, so neither the
         * {@code +} group nor an option of several fields -- and each member carries exactly one component whose
         * wire name is one of those fields. A near-miss is a {@link BindMismatchException} naming what did not line
         * up: guessing at a partial match would bind a member to a field it does not carry.
         */
        private Map<String, DataClassRecord> labelledChoice(String displayName, RecordBody body,
                                                            DataClassUnion union) {
            List<String> mismatches = new ArrayList<>();
            Map<String, DataClassRecord> byField = new LinkedHashMap<>();
            String shape = labelledShapeMismatch(body, union);
            if (shape != null) {
                mismatches.add(shape);
            } else {
                FieldGroup group = body.groups().getFirst();
                for (Class<?> memberType : union.memberTypes()) {
                    DataClass member;
                    try {
                        member = context.getDescriptor(memberType);
                    } catch (DataBindException e) {
                        mismatches.add("member " + memberType.getName() + " does not bind: " + e.getMessage());
                        continue;
                    }
                    String label = member instanceof DataClassRecord record ? GroupUnionBindReader.labelOf(record)
                            : null;
                    if (label == null) {
                        mismatches.add("member " + memberType.getName() + " is not a record of one component, "
                                + "the field it is the label for");
                    } else if (!group.hasMember(label) || byField.containsKey(label)) {
                        mismatches.add("member " + memberType.getName() + "'s component '" + label + "' labels "
                                + (group.hasMember(label) ? "a field another member labels"
                                        : "no field of the record"));
                    } else {
                        byField.put(label, (DataClassRecord) member);
                    }
                }
            }
            if (!mismatches.isEmpty()) {
                throw new BindMismatchException("'" + displayName + "' is a record, and "
                        + union.typeClass().getName() + ", which is bound to it, is a union: a record with no "
                        + "subtypes binds to one only as a labelled choice -- one REQUIRED group of one-field "
                        + "options over every field, each member a record carrying one of them -- and "
                        + String.join("; ", mismatches));
            }
            return byField;
        }

        /** What stops {@code body}'s own shape being a labelled choice for {@code union}, or null where nothing does. */
        private static String labelledShapeMismatch(RecordBody body, DataClassUnion union) {
            List<FieldGroup> groups = body.groups();
            if (groups.size() != 1) {
                return "the record has " + groups.size() + " groups";
            }
            FieldGroup group = groups.getFirst();
            if (group.optional()) {
                return "its group is optional, so a record with no field present has no member to be";
            }
            if (group.members().stream().anyMatch(option -> option.size() != 1)) {
                return "an option of its group holds several fields, so a member would need several components";
            }
            if (group.memberNames().size() != body.fields().size()) {
                return "its group covers " + group.memberNames().size() + " of its " + body.fields().size()
                        + " fields";
            }
            if (union.memberTypes().length != body.fields().size()) {
                return "the union has " + union.memberTypes().length + " members for " + body.fields().size()
                        + " fields";
            }
            return null;
        }

        /**
         * The class entry {@code name} binds to, as the compile's binding answers it.
         *
         * <p><b>A missing one is a misconfiguration, not a gap.</b> It is raised as {@link MissingBindingException},
         * naming the type nothing resolves, and deferred to the first read of the type: a schema declares types a
         * given consumer never binds. Surfacing it as a library gap instead would tell a caller who simply never
         * mapped the type that this library cannot do the job, and that reading travels: a downstream service turns
         * it into a 501.
         */
        static DataClass descriptorFor(String name, ValueReaderContext context) {
            return context.bound(name).dataClass();
        }

        private static DataClassRecord requireRecord(String name, DataClass dataClass) {
            if (!(dataClass instanceof DataClassRecord descriptor)) {
                throw notRecordShaped(name, dataClass);
            }
            return descriptor;
        }

        private static BindMismatchException notRecordShaped(String name, DataClass dataClass) {
            return new BindMismatchException("'" + name + "' is a record, and " + dataClass.typeClass().getName()
                    + ", which is bound to it, is not record-shaped");
        }
    }
}
