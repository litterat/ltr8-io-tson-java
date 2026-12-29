package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.base.diagnostics.RecordDiagnostics;
import io.ltr8.tson.compiler.Position;
import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.compiler.ast.TokenForm;
import io.ltr8.tson.compiler.stream.*;
import io.ltr8.tson.schema.meta.FieldGroup;
import io.ltr8.tson.schema.meta.FieldRole;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.unicode.identifier.Normalization;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Everything {@link RecordTreeReader} and {@link RecordBindReader} share verbatim: the compiled
 * per-field list, the name -> position lookup, confirming a record-shaped value's own event
 * sequence, decoding every field's own literal schema value once at load rather than per read,
 * and what each field yields when the document never writes it. Each
 * subclass's own {@code read()} still differs in shape (a {@code Map} vs. a real bound object's own
 * constructor arguments) and stays there, along with anything specific to only one of them (object
 * mode's own target-type narrowing, for instance).
 *
 * <p><b>A default or pin is held as written while the reader is built</b> ([TSON-SCHEMA] §5.2; a held value
 * orders nothing). The constructor reads through no field's reader: a field's type may be an entry still being
 * built (a {@link DeferredTypeReader}), so decoding there would make this reader wait on that one. {@link
 * #settleHeldValues} decodes them once every reader of the compilation exists ({@link
 * CompiledReaders#afterEveryReader}), still at load, and each subclass hands it over as its constructor's last
 * step. Whether the value is one of the field's type is judged when the schema links ({@code TsonSchemaLinker}),
 * the one place a pin is judged; decoding it here is what the reader injects and compares.
 *
 * <p>{@link #precomputedValue} is the value through each field's reader as the subclass leaves it: the
 * natural host value in {@link RecordTreeReader}, and through the field's bound parser in {@link
 * RecordBindReader}, so a FIXED value arrives the way a written one would. A field's {@code FixedCheck} keeps
 * the parser the field was built with and the value it decodes for exactly that reason: the written token and
 * the schema's own have to be decoded the same way, or comparing them would compare across the rebinding.
 *
 * <p><b>Forward, single-pass, and a repeated field name is a validation error</b> ({@code
 * DUPLICATE_FIELD}): {@link #readFields} consumes {@code FieldName} events strictly in stream order,
 * decoding (and thus validating) every occurrence of a recognized field name, reporting the second and
 * later ones at their own positions. [TSON-DATA] §2.5 makes a duplicate field name MUST NOT, with the
 * diagnostic at the repeated occurrence, which leaves no shadowed-occurrence question -- the repeat
 * <em>is</em> the error, so whether its value was going to be used decides nothing. Last-value-wins
 * survives here only as the recovery underneath: a later occurrence's decoded
 * value replaces an earlier one's in whatever {@link FieldSink} the caller supplies, which is what lets a
 * record be read in one forward pass over the stream at all (there is no way to know in advance whether a
 * name will recur without buffering the whole record first).
 *
 * <p><b>Records are closed under their type</b> ([TSON-SCHEMA] §7.2): a field name with no match in the
 * compiled field list is an {@code UNRECOGNIZED_FIELD} violation, reported and then discarded unread via
 * {@link EventSkip}, which keeps the stream correctly positioned. Closure is a MUST wherever a schema is in
 * scope and is not configurable; §7.2 exempts only schemaless records, and those are read by
 * {@code DataClassObjectReader}/{@code SchemalessTreeReader}, which never reach this class. The rule
 * reaches the <em>schema</em> path too, through the same code: a constructor body ({@code !integer ^ { min:
 * 1 }}) is bound by replaying it through the governing meta's own compiled reader, so a hallucinated facet
 * (§5.5's vocabulary does not include JSON Schema's {@code minimum}) is caught here rather than silently
 * constraining nothing. A FIXED field the document <em>does</em> state is a different
 * case: its value still comes from {@link #precomputedValue} and never from the data, but the stated token
 * is decoded and checked against the fixed one, because §5.2 makes a contradicting value a validation
 * error. Skipping it unread would let a document say one thing and decode to another in silence.
 *
 * <p><b>Positional form (§5.6):</b> a record whose fields include exactly one that is not optional (never a
 * defaulted, fixed or optional one, even if it's the only field present) can be filled by a bare, non-braced
 * value standing in for that one field -- {@code !enum [true false]}'s own {@code [true false]}
 * filling {@code enum}'s sole required field, {@code members}, without ever writing {@code {
 * members: [true false] } }. {@link #positionalFieldIndex} (that field's own schema position, or
 * {@code -1} if the record doesn't qualify) is computed once, in the constructor, by counting required
 * fields in the same pass that already visits every field for {@link
 * #omitted} -- no separate pass, and nothing paid per read: {@link #expectRecordShape} only
 * consults it on the one path that isn't already record-shaped, and {@link #readPositional} then
 * reads whatever's already sitting at the cursor directly as that single field's own value, with no
 * synthetic wrapping needed at all.
 *
 * <p><b>A dependent field is read against the type its sibling's value names</b> ([TSON-SCHEMA] §5.2, {@link
 * DependentFieldReader}), and that type is known when the reader reaches the field in one of three ways. A pinned
 * sibling's is the pin, whatever the document's order. A discriminator sibling's is a member's pin, member dispatch
 * having selected the member before any field is read. A free sibling's is the value this instance wrote, which is
 * therefore written first, or its default where it is not written: a dependent field written before a free sibling is
 * refused naming both, the one exception to [TSON-DATA] §2.5's insignificant field order, so a reader never holds a
 * value it cannot yet type. A sibling the document writes after the dependent field is the same refusal, found when
 * the sibling arrives: a value a default could type is read against it, and one with no type yet is skipped unjudged.
 * A sibling that never arrives is its own refusal: a required one is the missing-field error, and a field group's
 * member, absent where another option is chosen, is reported at the dependent field once the record closes. Only a
 * record with a dependent field keeps any per-read state for it.
 *
 * <p><b>In a schema document, a bare token is a positional fill only where the positional field is atom-typed</b>
 * ([TSON-SCHEMA] §5.6). When the read is of a value inside a schema document ({@link
 * TsonReadContext#readsSchemaDocument()}), a token at a record position ({@link
 * ValueRefSlotReader#nameIn}) is a name, so the positional form keeps a bare token only where the record's one
 * positional field is <b>atom</b>-typed -- {@code meta.record_field}'s {@code type}, a {@code meta.type_ref}, so {@code
 * !meta.record { fields: { p => text } }} fills {@code type} -- and loses it where that field is a product or a sum,
 * where the explicit record is the only spelling. The record reader refuses a name it does not take as no record,
 * since a component that holds the name is read by {@link ValueRefSlotReader} instead and never reaches this
 * class. A data document has no namespace to resolve a name in,
 * so its reads are untouched: there a bare token fills the positional field whatever its type. Whether the positional
 * field is atom-typed is read off its own compiled reader ({@link #bareTokenFillsPositionally}), the one this class
 * was built with.
 */
abstract class RecordAbstractReader<T> implements TsonTypeReader<T> {

    /** One declared field: its name, its facts, and the reader its values go through. */
    record CompiledField(String name, RecordField schema, TsonTypeReader<?> parser) {
    }

    /**
     * What a written value at a FIXED field is checked against (§5.2: "A contradicting value is a validation
     * error"). Holds the field's <em>schema-level</em> parser, the one this class was built with, so
     * the token in the document is decoded the same way {@code value} was and the two are
     * comparable in either read mode. {@code value} is the <em>raw</em> parsed value, not the
     * {@link #precomputedValue} entry that {@link RecordBindReader} narrows in place -- comparing a
     * raw-parsed token against a narrowed one would report a contradiction between two spellings of the same
     * number.
     */
    private record FixedCheck(Object value, TsonTypeReader<?> parser, RuntimeAtom<?, ?> atom) {
    }

    /** Called once per recognized, non-fixed field {@link #readFields}/{@link #readPositional} decode -- may be called more than once for the same {@code schemaIndex} on a duplicate field name; the last call wins. */
    interface FieldSink {
        void accept(int schemaIndex, Object decodedValue);
    }

    enum Shape { FIELDS, EMPTY, POSITIONAL, MISMATCH }

    /**
     * {@code anchor} is this record's own opening position -- the first event belonging to its own
     * value, captured before any field is processed -- so a caller's own second "fill in missing/
     * default" pass can report a never-mentioned field's own {@code FIELD_REQUIRED} against *this*
     * record's own position (via {@link TsonReadContext#withPosition}), not wherever the shared
     * cursor has drifted to by the time that pass runs (past {@code RecordEnd}, for {@link
     * Shape#FIELDS}/{@link Shape#EMPTY}).
     */
    record ShapeResult(Shape shape, Optional<SourcePosition> anchor) {
    }

    final String name;

    /** What to call this entry in a message -- see {@link ArrayAbstractReader#displayName}. */
    final String displayName;

    final List<CompiledField> fields;
    final Map<String, Integer> fieldIndex;

    /**
     * The slot a document's field name fills, keyed in the name type's form (§5.5): {@link #fieldIndex} itself
     * where that form is NFC, the form every name already arrives in, and otherwise each declared name put into
     * it, so a name the type holds equal to a declared one is that field.
     */
    private final Map<String, Integer> matchIndex;
    private final Normalization nameForm;
    final List<FieldGroup> groups;

    /** Each field group as field indexes, compiled once ({@link GroupPlan}). */
    private final GroupPlan[] groupPlans;
    /** Each field's default or pin through its reader, filled by {@link #settleHeldValues}. */
    final Object[] precomputedValue;
    /** What each field yields when the document never writes it ({@link RecordField#omitted}). */
    private final RecordField.Omitted[] omitted;

    /**
     * The reader each field carrying a default or pin was built with, before a subclass rebinds it -- what
     * {@link #settleHeldValues} decodes the value through for its {@code FixedCheck}; {@code null} at a field
     * with no value.
     */
    private final TsonTypeReader<?>[] heldParser;

    /** Each FIXED field's check, filled by {@link #settleHeldValues}. */
    private final FixedCheck[] fixedCheck;
    private final AtomVocabulary atoms;
    final int positionalFieldIndex;

    /**
     * The positional field's reader as this class was built with it, before a subclass rebinds the field to a
     * Java target -- what {@link #bareTokenFillsPositionally} asks whether the field is atom-typed; {@code null}
     * where the record has no positional field.
     */
    private final TsonTypeReader<?> positionalReader;
    final SchemaLocation schemaLocation;

    /**
     * What this record's field names are judged by as they are read ({@link TsonReadContext#nextFieldName}):
     * its name type, the kernel's {@code meta.identifier} where it states none.
     */
    private final TsonReadContext.FieldNameRule fieldNames;
    /**
     * This type's declared field names in <em>schema</em> order, rendered once for the closure diagnostic
     * ({@link #readFields}) -- both its message and its machine-readable {@code expected}. Schema order, not
     * {@link #fieldIndex}'s hash order, so the same schema always produces the same diagnostic; built here
     * rather than per report because a document full of stray names would otherwise rebuild it per name.
     */
    private final String declaredFields;

    /** What this record's rules say when a document breaks one -- shared with the JSON reader ([TSON-JSON] §9.4). */
    private final RecordDiagnostics rules;

    /**
     * Each field's sibling index where the field is a dependent one read through a {@link DependentFieldReader}, and
     * -1 elsewhere -- a dependent field a bound {@code Token} component holds as written being read like any other.
     */
    private final int[] siblingOf;

    /** Whether each field is the sibling of some dependent field ({@link #siblingOf}). */
    private final boolean[] typesADependent;

    /** Whether any field is a dependent one, so a read keeps the state {@link #readFields} needs for it. */
    private final boolean hasDependents;

    /**
     * Each field's sibling index where the field is a dependent one, whatever reads it -- a {@link
     * DependentFieldReader} or a bound {@code Token} component's reader -- and -1 elsewhere: a schema document holds
     * every such value as written and hands it to the read's sink ({@link Held}).
     */
    private final int[] heldSiblingOf;

    /** Whether each field is the sibling of some field {@link #heldSiblingOf} names. */
    private final boolean[] typesAHeld;

    /** Whether any field is a dependent one ({@link #heldSiblingOf}). */
    private final boolean holdsAsWritten;

    /**
     * Whether any field {@link #heldSiblingOf} names a sibling a document may leave absent with nothing to stand for it,
     * a field group's member, so a read keeps where each field was written ({@link #refuseAbsentSiblings}).
     */
    private final boolean siblingMayBeAbsent;

    RecordAbstractReader(String name, String displayName, RecordBody body, AtomVocabulary atoms, FieldReaders readers,
                         SchemaLocation schemaLocation, TsonReadContext.FieldNameRule fieldNames) {
        this.name = name;
        this.atoms = atoms;
        this.fieldNames = fieldNames;
        this.displayName = displayName;
        this.schemaLocation = schemaLocation;
        this.fields = buildFields(body, readers);
        this.groups = body.groups();
        this.siblingOf = new int[fields.size()];
        this.typesADependent = new boolean[fields.size()];
        List<String> order = new ArrayList<>(body.fields().keySet());
        boolean dependents = false;
        for (int i = 0; i < fields.size(); i++) {
            siblingOf[i] = -1;
            if (fields.get(i).parser() instanceof DependentFieldReader dependent) {
                int at = order.indexOf(dependent.sibling());
                if (at < 0) {
                    throw new IllegalStateException("'" + displayName + "': dependent field '" + fields.get(i).name()
                            + "' names no field '" + dependent.sibling() + "'; the linker refuses one");
                }
                siblingOf[i] = at;
                typesADependent[at] = true;
                dependents = true;
            }
        }
        this.hasDependents = dependents;
        this.heldSiblingOf = new int[fields.size()];
        this.typesAHeld = new boolean[fields.size()];
        boolean held = false;
        for (int i = 0; i < fields.size(); i++) {
            heldSiblingOf[i] = fields.get(i).schema().sibling().map(order::indexOf).orElse(-1);
            if (heldSiblingOf[i] >= 0) {
                typesAHeld[heldSiblingOf[i]] = true;
                held = true;
            }
        }
        this.holdsAsWritten = held;
        this.fieldIndex = new HashMap<>();
        this.precomputedValue = new Object[fields.size()];
        this.omitted = new RecordField.Omitted[fields.size()];
        this.heldParser = new TsonTypeReader<?>[fields.size()];
        this.fixedCheck = new FixedCheck[fields.size()];
        int solePositionalField = -1;
        int requiredCount = 0;
        for (int i = 0; i < fields.size(); i++) {
            CompiledField field = fields.get(i);
            RecordField schema = field.schema();
            fieldIndex.put(field.name(), i);
            if (schema.value().isPresent()) {
                heldParser[i] = field.parser();
            }
            omitted[i] = schema.omitted(groups.stream().anyMatch(group -> group.hasMember(field.name())));
            if (!schema.optional()) {
                requiredCount++;
                solePositionalField = i;
            }
        }
        boolean absentSibling = false;
        for (int sibling : heldSiblingOf) {
            absentSibling |= sibling >= 0 && omitted[sibling] == RecordField.Omitted.NOTHING;
        }
        this.siblingMayBeAbsent = absentSibling;
        this.nameForm = fieldNames.form();
        if (nameForm == Normalization.NFC) {
            this.matchIndex = fieldIndex;
        } else {
            this.matchIndex = new HashMap<>();
            fieldIndex.forEach((declared, at) -> matchIndex.put(nameForm.apply(declared), at));
        }
        this.groupPlans = groups.stream().map(group -> GroupPlan.of(group, fieldIndex)).toArray(GroupPlan[]::new);
        this.positionalFieldIndex = requiredCount == 1 ? solePositionalField : -1;
        this.positionalReader = positionalFieldIndex >= 0 ? fields.get(positionalFieldIndex).parser() : null;
        this.declaredFields = fields.stream().map(field -> field.name()).collect(Collectors.joining(" | "));
        this.rules = new RecordDiagnostics(displayName, declaredFields);
    }

    /**
     * How one record's field readers are chosen.
     *
     * <p><b>Per field, not per schema type name.</b> {@link #byType} is what a reader with no binding target
     * in view can do, and is what tree mode uses: the field's declared type names its reader and nothing
     * else is known. Object-binding mode knows more -- which Java component the field will fill -- and two
     * fields of the same schema type can want different readers because their components differ. Handing
     * the choice the {@link RecordField} rather than its type name is what lets that be said; a resolver
     * keyed by type name cannot express it, and a reader built from one has to give up where two slots of a
     * type disagree.
     */
    @FunctionalInterface
    interface FieldReaders {

        TsonTypeReader<?> forField(String name, RecordField field);

        /**
         * By the field's declared schema type, named as the author wrote it here ({@link UseSite}), and a dependent
         * field by its sibling ({@link #declared}).
         *
         * <p><b>Every field of a given type shares one compiled reader</b>, which is what makes compilation
         * cheap, and nothing about a field's own declaration can change which reader it wants: a value's
         * spelling is settled by its type. The alphabet a {@code bytes} value is written in is the clearest
         * case, and it is a facet of {@code bytes_type} rather than anything per-position ([TSON-SCHEMA]
         * §5.5) -- so two fields typed {@code hexdigest} and {@code sha256} name two entries and resolve to
         * two readers by this rule alone.
         */
        static FieldReaders byType(TsonTypeReaderResolver resolver, ValueReaderContext context) {
            return (name, field) -> declared(resolver, context, context.atoms(), name, field);
        }

        /**
         * The reader of {@code field}'s declared type, the one choice every {@link FieldReaders} falls back to. A
         * dependent field's type is chosen per instance by its sibling's value, so its reader is a {@link
         * DependentFieldReader}, which the record hands that value. A type still written as an application is one a
         * resolution in progress has not closed yet, whose head is no type: an {@link UnclosedApplicationReader}.
         */
        static TsonTypeReader<?> declared(TsonTypeReaderResolver resolver, ValueReaderContext context,
                                          AtomVocabulary atoms, String name, RecordField field) {
            return switch (field.type()) {
                case TypeRef type -> resolver.resolve(type.name());
                case io.ltr8.tson.schema.meta.TypeInline inline
                        when inline.of() instanceof io.ltr8.tson.schema.meta.ApplyBody apply ->
                        new UnclosedApplicationReader(name, apply);
                case io.ltr8.tson.schema.meta.TypeInline inline when inline.dependentOn().isPresent() ->
                        new DependentFieldReader(name, inline.dependentOn().get(), resolver, context, atoms);
                case io.ltr8.tson.schema.meta.TypeInline inline -> resolver.resolve(inline);
            };
        }
    }

    private static List<CompiledField> buildFields(RecordBody body, FieldReaders readers) {
        List<CompiledField> fields = new ArrayList<>(body.fields().size());
        body.fields().forEach((name, field) -> fields.add(new CompiledField(name, field, readers.forField(name, field))));
        return fields;
    }

    /**
     * Consumes leading annotations/type-ref, then decides the record's own shape: {@code
     * RecordStart} ({@link Shape#FIELDS}, consumed -- {@link #readFields} follows), {@code
     * EmptyBraceEvent} ({@link Shape#EMPTY}, consumed -- every non-fixed field falls straight to
     * its own default/required handling), a value eligible for {@link #positionalFieldIndex}
     * ({@link Shape#POSITIONAL}, nothing consumed -- {@link #readPositional} reads the value
     * directly; a value by name is not eligible where the positional field is product- or sum-typed),
     * or neither ({@link Shape#MISMATCH}: {@code TYPE_MISMATCH} reported, whatever was actually there
     * discarded). A caller seeing {@link Shape#MISMATCH} must stop processing this record entirely
     * rather than also reporting every one of its own fields as separately missing.
     */
    final ShapeResult expectRecordShape(TsonReadContext ctx) {
        EventSkip.annotationsAndTypeRef(ctx);
        TsonEvent e = ctx.peek();
        Optional<SourcePosition> anchor = Optional.of(e.position());
        if (e instanceof RecordStart) {
            ctx.next();
            return new ShapeResult(Shape.FIELDS, anchor);
        }
        if (e instanceof EmptyBraceEvent) {
            ctx.next();
            return new ShapeResult(Shape.EMPTY, anchor);
        }
        Optional<String> byName = ctx.readsSchemaDocument() ? ValueRefSlotReader.nameIn(e) : Optional.empty();
        if (positionalFieldIndex >= 0 && (byName.isEmpty() || bareTokenFillsPositionally())) {
            return new ShapeResult(Shape.POSITIONAL, anchor);
        }
        ctx.report(rules.notARecord(byName.map(written -> "the name '" + written + "'")
                .orElseGet(() -> TypeTagCheck.describe(e))));
        EventSkip.coreValue(ctx);
        return new ShapeResult(Shape.MISMATCH, anchor);
    }

    /**
     * Whether a bare token at this record's position fills its one positional field (§5.6) in a schema document --
     * false where the record has none, and where that field is product- or sum-typed, so a token well-formed as a
     * qualified name there is a value by name ([TSON-SCHEMA] §5.6). {@link BindTargets} asks it before giving a
     * {@code TypeRef} component at a slot of this type a {@link ValueRefSlotReader}: a type whose bare token is
     * positional binds the reference through its own reader.
     *
     * <p>Asked of the field's own reader rather than of its declaration, at the read rather than at construction:
     * a recursive schema hands this class a {@link DeferredTypeReader} for a field still being built, which can
     * say what it stands for only once compilation has finished.
     */
    final boolean bareTokenFillsPositionally() {
        return positionalReader != null && readsAnAtom(positionalReader);
    }

    /**
     * Whether {@code reader} reads an atom, looking through a §7.2 subsumption guard and a deferred reader. A reader
     * this cannot see through -- a gap -- answers true, which keeps the positional form as it was.
     */
    static boolean readsAnAtom(TsonTypeReader<?> reader) {
        TsonTypeReader<?> inner = unwrapped(reader);
        return switch (inner) {
            case null -> true;
            case AtomTypeReader<?> ignored -> true;
            case AtomTreeReader ignored -> true;
            case VoidReader ignored -> true;
            case VoidTreeReader ignored -> true;
            case ErrorReader ignored -> true;
            // A choice that recovers an untagged token reads it at its atom variant -- the kernel's
            // `meta.type_expr`, where a name is the reference variant's -- so the token is that atom's value.
            case NamedDispatchReader choice -> choice.recovers(DiscriminationClass.STRING);
            case NamedDispatchReader.Recovering choice -> choice.dispatch().recovers(DiscriminationClass.STRING);
            default -> false;
        };
    }

    /** {@code reader} with any subsumption guard and finished deferral removed; {@code null} for an unfinished one. */
    static TsonTypeReader<?> unwrapped(TsonTypeReader<?> reader) {
        TsonTypeReader<?> current = reader;
        while (true) {
            if (current instanceof VariantSchemaReader guard) {
                current = guard.wrapped();
            } else if (current instanceof DeferredTypeReader<?> deferred) {
                current = deferred.resolved();
                if (current == null) {
                    return null;
                }
            } else {
                return current;
            }
        }
    }

    /**
     * The rule entry {@code name}'s field names are judged by, from what linking recorded of its name type, or
     * {@link TsonReadContext.FieldNameRule#DEFAULT_NAME_TYPE} where it has the kernel's default.
     */
    static TsonReadContext.FieldNameRule fieldNameRule(String name, RecordBody body, ValueReaderContext context) {
        return context.linked().nameType(name, body).map(type -> {
            if (!(type instanceof IdentifierType identifiers)) {
                throw new IllegalStateException("'" + name + "': name_type '" + body.nameTypeName() + "' reached a "
                        + "reader as no identifier family; the linker admits only one");
            }
            return new TsonReadContext.FieldNameRule(body.nameTypeName(), context.linked().compiledAtoms()
                    .atom(identifiers, Normalization.NONE).orElseThrow(() -> new IllegalStateException("'" + name
                            + "': name_type '" + body.nameTypeName() + "' has no atom of its own")),
                    identifiers.profile(), context.linked().nameForm(name, body));
        }).orElse(TsonReadContext.FieldNameRule.DEFAULT_NAME_TYPE);
    }

    /**
     * Loops {@code FieldName} events forward until {@code RecordEnd} (the cursor assumed already
     * positioned right after {@code RecordStart} -- see {@link #expectRecordShape}), decoding each
     * recognized, non-fixed field's own value and handing it to {@code sink} -- see this class's own
     * Javadoc for the forward-overwrite behavior this implements. Returns which schema fields
     * {@code sink} was invoked for at least once, so a caller's own second "fill in missing/default"
     * pass (over every {@code false} entry) knows exactly which fields still need it.
     *
     * <p>A name this type does not declare is reported ({@code UNRECOGNIZED_FIELD}) and then discarded
     * unread, per the continuation policy -- so one collecting pass finds every stray name in a record
     * rather than only the first, and the record still yields whatever its declared fields hold.
     */
    final boolean[] readFields(TsonReadContext ctx, FieldSink sink) {
        boolean[] seen = new boolean[fields.size()];
        // Under a folding name type a repeat may be another spelling, so its report names the first statement and
        // where it stands; under NFC the spellings are one and nothing is kept, so an ordinary read allocates none.
        FieldName[] firstGiven = matchIndex == fieldIndex ? null : new FieldName[fields.size()];
        FieldName[] written = siblingMayBeAbsent ? new FieldName[fields.size()] : null;
        Dependents dependents = hasDependents ? new Dependents(fields.size()) : null;
        Held held = holdsAsWritten && ctx.readsSchemaDocument() ? new Held(fields.size()) : null;
        while (!(ctx.peek() instanceof RecordEnd)) {
            // A name [TSON-DATA] §8.2 refused was never read, so nothing here can hold a verdict about it:
            // reporting it unrecognised would be claiming to have looked it up, which this processor
            // declined to do. Without this a homoglyph draws both the refusal and "unknown field 'x' -- the
            // type declares (x)", which tells a sender to add a field that is already there when the fix is
            // one character. The refusal is reported by `ctx.nextFieldName` itself (name hygiene runs as the event
            // is pulled), so the delta across that one pull is exactly "this name was refused" -- nothing
            // else reports during it.
            int reportedBeforeName = ctx.reported();
            FieldName fieldName = ctx.nextFieldName(fieldNames);
            boolean nameRefused = ctx.reported() > reportedBeforeName;

            Integer schemaIndex = matchIndex.get(matchIndex == fieldIndex ? fieldName.name()
                    : nameForm.apply(fieldName.name()));
            if (schemaIndex == null) {
                if (!nameRefused) {
                    // Under the default the message is the plain one, as for any undeclared identifier; only an
                    // author's own name type is named, with its reason, since its rules are the ones to look up.
                    String stated = fieldName.name();
                    Optional<String> notAName = fieldNames == TsonReadContext.FieldNameRule.DEFAULT_NAME_TYPE
                            ? Optional.empty() : fieldNames.refusal(stated);
                    ctx.field(stated).report(notAName.isEmpty() ? rules.unrecognizedField(stated)
                            : rules.unrecognizedField(stated, fieldNames.typeName(), notAName.get()));
                }
                TsonReadContext.skipUnjudged(ctx);
                continue;
            }
            // The data path spells the name as written, the schema pointer as declared: under a folding name type
            // the two differ, and only the written one is a pointer into the document (schemaField).
            RecordField declared = fields.get(schemaIndex).schema();
            String declaredName = fields.get(schemaIndex).name();
            if (seen[schemaIndex]) {
                FieldName first = firstGiven == null ? null : firstGiven[schemaIndex];
                ctx.schemaField(fieldName.name(), declaredName, declared.position()).report(first == null
                        ? rules.duplicateField(fieldName.name())
                        : rules.duplicateField(fieldName.name(), declaredName, first.name(), first.position()));
            } else if (firstGiven != null) {
                firstGiven[schemaIndex] = fieldName;
            }
            if (written != null) {
                written[schemaIndex] = fieldName;
            }
            if (dependents != null && typesADependent[schemaIndex]) {
                dependents.siblingArrives(this, schemaIndex);
            }
            if (fixedCheck[schemaIndex] != null) {
                // A FIXED field's value comes from the schema, never the data -- but the data may still
                // *state* it, and §5.2 makes a contradicting statement a validation error. Skipping it
                // unread (what this did before) meant a document could say one thing and decode to another
                // with no diagnostic at all. `seen` is set either way: the field appeared, which is what
                // §5.11's group count is counting.
                verifyFixed(ctx, schemaIndex, sink, fieldName.name());
                seen[schemaIndex] = true;
                continue;
            }
            Object decoded;
            if (ctx.peek() instanceof VoidEvent) {
                ctx.next();
                decoded = valueForVoidField(schemaIndex, ctx);
            } else if (siblingOf[schemaIndex] >= 0) {
                if (held != null) {
                    held.capture(schemaIndex, ctx.schemaField(fieldName.name(), declaredName, declared.position()));
                }
                decoded = readDependent(ctx, schemaIndex, fieldName.name(), seen, dependents);
            } else {
                TsonReadContext fieldCtx = ctx.schemaField(fieldName.name(), declaredName, declared.position());
                if (held != null && heldSiblingOf[schemaIndex] >= 0) {
                    held.capture(schemaIndex, fieldCtx);
                }
                int before = ctx.reported();
                decoded = fields.get(schemaIndex).parser().read(fieldCtx);
                io.ltr8.tson.schema.meta.TypeExpr named = null;
                if (dependents != null && typesADependent[schemaIndex] || held != null && typesAHeld[schemaIndex]) {
                    named = ctx.reported() > before ? null : DependentFieldReader.typeIn(decoded);
                }
                if (dependents != null && typesADependent[schemaIndex]) {
                    dependents.named[schemaIndex] = named;
                    // A tree holds a type written in place as the record it is written as, no type to read against.
                    dependents.heldInPlace[schemaIndex] = named == null
                            && decoded instanceof io.ltr8.tson.tree.TsonValue tree && tree.isRecord();
                }
                if (held != null && typesAHeld[schemaIndex]) {
                    held.named[schemaIndex] = named;
                }
            }
            sink.accept(schemaIndex, decoded);
            seen[schemaIndex] = true;
        }
        if (written != null) {
            refuseAbsentSiblings(ctx, seen, written);
        }
        ctx.next(); // RecordEnd
        if (held != null) {
            held.hand(this, seen);
        }
        return seen;
    }

    /**
     * Each dependent field that {@code seen} holds and whose sibling, a field group's member, it does
     * not: nothing typed the value, so it is refused where it was {@code written}. A sibling with nothing to stand for
     * it is known to be absent only here, at the record's close, a dependent field written first being a sibling that
     * may yet arrive; a required one is the missing-field error instead. Whatever reads the field, a bound {@code
     * Token}'s reader or a schema document's holding it as written among them, so a read that types nothing refuses
     * this all the same.
     */
    private void refuseAbsentSiblings(TsonReadContext ctx, boolean[] seen, FieldName[] written) {
        for (int i = 0; i < seen.length; i++) {
            int sibling = heldSiblingOf[i];
            if (seen[i] && sibling >= 0 && !seen[sibling] && omitted[sibling] == RecordField.Omitted.NOTHING) {
                CompiledField field = fields.get(i);
                ctx.schemaField(written[i].name(), field.name(), field.schema().position())
                        .withPosition(Optional.<SourcePosition>of(written[i].position()))
                        .report(rules.writtenWithoutItsSibling(written[i].name(), fields.get(sibling).name()));
            }
        }
    }

    /** {@link Shape#POSITIONAL} counterpart to {@link #readFields} -- reads whatever's at the cursor directly as {@link #positionalFieldIndex}'s own value, with no other field ever seen. */
    final boolean[] readPositional(TsonReadContext ctx, FieldSink sink) {
        boolean[] seen = new boolean[fields.size()];
        int index = positionalFieldIndex;
        Held held = heldSiblingOf[index] >= 0 && ctx.readsSchemaDocument() ? new Held(fields.size()) : null;
        if (held != null) {
            held.capture(index, ctx.schemaField(fields.get(index).name(), fields.get(index).name(),
                    fields.get(index).schema().position()));
        }
        Object decoded = siblingOf[index] >= 0 ? readDependent(ctx, index, fields.get(index).name(), seen, null)
                : fields.get(index).parser().read(ctx.schemaField(fields.get(index).name(), fields.get(index).name(),
                        fields.get(index).schema().position()));
        sink.accept(index, decoded);
        seen[index] = true;
        if (held != null) {
            held.hand(this, seen);
        }
        return seen;
    }

    /**
     * Dependent field {@code index}, written as {@code written}, read against the type its sibling names in this
     * instance -- see this class's Javadoc for the three ways that type is known, and the order rule.
     */
    private Object readDependent(TsonReadContext ctx, int index, String written, boolean[] seen,
                                 Dependents dependents) {
        CompiledField field = fields.get(index);
        DependentFieldReader reader = (DependentFieldReader) field.parser();
        int at = siblingOf[index];
        CompiledField sibling = fields.get(at);
        TsonReadContext fieldCtx = ctx.schemaField(written, field.name(), field.schema().position());
        TsonReadContext siblingCtx = ctx.schemaField(sibling.name(), sibling.name(), sibling.schema().position());
        io.ltr8.tson.schema.meta.TypeExpr named;
        if (fixedCheck[at] != null) {
            named = DependentFieldReader.typeIn(precomputedValue[at]);
        } else if (seen[at]) {
            named = dependents == null ? null : dependents.named[at];
            if (named == null && dependents != null && dependents.heldInPlace[at]) {
                fieldCtx.report(Diagnostic.Code.NOT_IMPLEMENTED, "'" + written + "' is typed by its sibling '"
                        + sibling.name() + "', which holds a type written in place, and a tree read does not yet "
                        + "read a value against one ([TSON-SCHEMA] §5.2); a bind read does",
                        "a value read against the type its sibling holds", "a type written in place");
                TsonReadContext.skipUnjudged(ctx);
                return null;
            }
        } else if (omitted[at] == RecordField.Omitted.VALUE && !ctx.readsSchemaNames()) {
            named = DependentFieldReader.typeIn(precomputedValue[at]);
            if (dependents != null) {
                dependents.readBefore(index, written, fieldCtx);
            }
        } else if (ctx.readsSchemaNames()) {
            named = null; // a schema document holds the value as written, whatever the order
        } else if (dependents == null) {
            throw new IllegalStateException("'" + displayName + "': positional field '" + field.name() + "' has a "
                    + "sibling '" + sibling.name() + "' that is neither pinned nor defaulted; the linker refuses one");
        } else {
            // The sibling is yet to come, the order rule broken, or is absent: only what follows says which.
            dependents.readBefore(index, written, fieldCtx);
            TsonReadContext.skipUnjudged(ctx);
            return null;
        }
        return reader.readAgainst(fieldCtx, named, siblingCtx, rules);
    }

    /**
     * What one read of a record with a dependent field keeps: each sibling's value as this instance wrote it, and
     * each dependent field reached before its sibling was written, by the name written and where it stands.
     */
    private static final class Dependents {

        final io.ltr8.tson.schema.meta.TypeExpr[] named;
        final boolean[] heldInPlace;
        final String[] readBefore;
        final TsonReadContext[] readBeforeAt;

        Dependents(int size) {
            named = new io.ltr8.tson.schema.meta.TypeExpr[size];
            heldInPlace = new boolean[size];
            readBefore = new String[size];
            readBeforeAt = new TsonReadContext[size];
        }

        /** Dependent field {@code index} is reached, at {@code fieldCtx}, before its sibling was written. */
        void readBefore(int index, String written, TsonReadContext fieldCtx) {
            readBefore[index] = written;
            readBeforeAt[index] = fieldCtx.withPosition(fieldCtx.position());
        }

        /**
         * Sibling {@code at} is written: a free one written after a dependent field reached before it is the order
         * rule broken, reported at that field. A pinned sibling orders nothing, its pin typing the field.
         */
        void siblingArrives(RecordAbstractReader<?> record, int at) {
            if (record.fixedCheck[at] != null) {
                return;
            }
            for (int d = 0; d < readBefore.length; d++) {
                if (readBefore[d] != null && record.siblingOf[d] == at) {
                    readBeforeAt[d].report(record.rules.writtenBeforeItsSibling(readBefore[d],
                            record.fields.get(at).name()));
                    readBefore[d] = null;
                }
            }
        }
    }

    /**
     * What one read of a record in a schema document keeps of its dependent fields: each such
     * value's events, captured before it is read and held, where it stands, and each sibling's value as this instance
     * wrote it. Handed to the read's sink once the record is read ({@link TsonReadContext#heldAsWritten}), since a
     * schema document holds the value whatever the order its fields are written in, so the sibling may come after.
     */
    private static final class Held {

        final List<List<TsonEvent>> written;
        final TsonReadContext[] at;
        final io.ltr8.tson.schema.meta.TypeExpr[] named;

        Held(int size) {
            written = new ArrayList<>(java.util.Collections.nCopies(size, null));
            at = new TsonReadContext[size];
            named = new io.ltr8.tson.schema.meta.TypeExpr[size];
        }

        /** Field {@code index}'s value, at {@code fieldCtx}'s cursor, before it is read. */
        void capture(int index, TsonReadContext fieldCtx) {
            written.set(index, TsonReadContext.asWritten(fieldCtx));
            at[index] = fieldCtx;
        }

        /**
         * Each captured value, with what its sibling holds in this instance: its pin wherever it is written, the value
         * written, or its default; nothing where the sibling holds none, its own read or its absence reported.
         */
        void hand(RecordAbstractReader<?> record, boolean[] seen) {
            for (int i = 0; i < written.size(); i++) {
                if (written.get(i) == null) {
                    continue;
                }
                int sibling = record.heldSiblingOf[i];
                io.ltr8.tson.schema.meta.TypeExpr holds;
                if (record.fixedCheck[sibling] != null) {
                    holds = DependentFieldReader.typeIn(record.precomputedValue[sibling]);
                } else if (seen[sibling]) {
                    holds = named[sibling];
                } else if (record.omitted[sibling] == RecordField.Omitted.VALUE) {
                    holds = DependentFieldReader.typeIn(record.precomputedValue[sibling]);
                } else {
                    holds = null;
                }
                at[i].heldAsWritten(record.fields.get(i).name(), record.fields.get(sibling).name(), holds,
                        written.get(i));
            }
        }
    }

    /** How a TSON text document spells absence ([TSON-DATA] §2.9), for the `actual` of a field-state rule. */
    private static final String VOID = "_";

    /**
     * Field-group presence check (§5.11). The group's members flatten into ordinary
     * optional fields, so this is the only place a group is enforced at read time. "Present" means the member's
     * field name appeared in the data ({@code seen}); a voidable member written as the void sentinel {@code _}
     * counts as appearing, which is what chooses its option. Per group: an option is chosen when any member
     * appeared, each chosen option reports every member it needs and lacks, in option order, and then the count
     * of chosen options is judged -- exactly one for a group, at most one for an optional group, at least one
     * for the {@code +} group. Reported through {@code ctx} like any other problem, so both readers
     * gain it by calling this once after their own field pass, and collecting mode surfaces a group violation
     * alongside sibling ones.
     */
    final void validateGroups(TsonReadContext ctx, boolean[] seen) {
        for (GroupPlan plan : groupPlans) {
            int chosen = 0;
            for (int o = 0; o < plan.options.length; o++) {
                int by = firstSeen(plan.options[o], seen);
                if (by < 0) {
                    continue;
                }
                chosen++;
                for (int at : plan.required[o]) {
                    if (at >= 0 && !seen[at]) {
                        ctx.report(rules.optionNeeds(fields.get(by).name(), plan.optionText[o],
                                fields.get(at).name()));
                    }
                }
            }
            if (plan.group.atLeastOne()) {
                if (chosen == 0) {
                    ctx.report(rules.groupRequiresAtLeastOne(plan.text));
                }
            } else if (plan.group.optional() ? chosen > 1 : chosen != 1) {
                ctx.report(plan.group.optional()
                        ? rules.groupChoosesAtMostOne(plan.text, chosen)
                        : rules.groupChoosesExactlyOne(plan.text, chosen));
            }
        }
    }

    /** The first index of {@code option} the document wrote, or -1. */
    private static int firstSeen(int[] option, boolean[] seen) {
        for (int at : option) {
            if (at >= 0 && seen[at]) {
                return at;
            }
        }
        return -1;
    }

    /**
     * One field group as field indexes: each option's members, and the subset its group does not mark
     * {@code ?}. A member naming no field of this record is -1. The texts are the option and the group as
     * messages show them, built once so a read builds none.
     */
    private record GroupPlan(FieldGroup group, int[][] options, int[][] required, String[] optionText,
                             String text) {

        static GroupPlan of(FieldGroup group, Map<String, Integer> fieldIndex) {
            List<List<String>> members = group.members();
            int[][] options = new int[members.size()][];
            int[][] required = new int[members.size()][];
            String[] optionText = new String[members.size()];
            for (int o = 0; o < members.size(); o++) {
                List<String> option = members.get(o);
                options[o] = option.stream().mapToInt(member -> fieldIndex.getOrDefault(member, -1)).toArray();
                required[o] = option.stream().filter(member -> !group.optionalMembers().contains(member))
                        .mapToInt(member -> fieldIndex.getOrDefault(member, -1)).toArray();
                optionText[o] = String.join(" ", option);
            }
            return new GroupPlan(group, options, required, optionText, group.describe());
        }
    }

    /**
     * The value a field takes when the document wrote {@code _} at it, which differs from never mentioning
     * it at all ({@link #valueForMissingField}). A voidable field admits it; at any other, §7.6 makes an
     * explicit {@code _} a validation error. At a defaulted field this reports it and injects anyway:
     * omission is the injection route, and injecting silently would substitute a value the document
     * explicitly disclaimed -- for the retry loop the format targets, {@code _} at a defaulted field means
     * the emitter misread the schema, exactly the signal injection papers over. Plain omission still injects
     * silently, which is the whole point of a default.
     *
     * <p>The default is still what the field decodes to, so the value comes back whole and only the
     * verdict changes -- the same split {@link #verifyFixed} makes for a contradicted FIXED value. A FIXED
     * field never reaches here: {@link #readFields} routes it through {@link #verifyFixed}, which answers
     * {@code _} for itself.
     */
    final Object valueForVoidField(int schemaIndex, TsonReadContext ctx) {
        RecordField schema = fields.get(schemaIndex).schema();
        String schemaName = fields.get(schemaIndex).name();
        if (schema.voidable()) {
            // [TSON-DATA] §2.9: "A field or entry set to `_` is present with a void value -- distinct from
            // not appearing at all." Answering `valueForMissingField`'s `null` here would collapse the two,
            // and a voidable field is one where both are legal, so it is where the distinction has anything
            // to carry.
            return statedVoidValue();
        }
        if (schema.role() == FieldRole.DEFAULT) {
            ctx.schemaField(schemaName, schemaName, schema.position())
                    .report(rules.voidAtDefaultedField(schemaName, VOID));
            return precomputedValue[schemaIndex];
        }
        // A required field: the document *stated* absence, so it is not missing. Delegating to
        // valueForMissingField reported "missing required field", which tells an author they forgot a field
        // they can see themselves writing -- §5.2's rule is that `_` asserts absence at a position the schema
        // always fills, and that is what the diagnostic should say.
        ctx.schemaField(schemaName, schemaName, schema.position())
                .report(rules.voidAtRequiredField(schemaName, VOID));
        return null;
    }

    /**
     * The no-value form this reader's own output mode uses for a field the document wrote {@code _} at.
     *
     * <p>Per subclass because the two modes can represent different things. A tree has a node for it
     * ({@code TsonVoid}), so it keeps [TSON-DATA] §2.9's distinction between a field written {@code _} and
     * one never written -- which an array element and a tuple slot keep too, the record being the one
     * container of the four that would otherwise lose it. A bound object has no third state between {@code null} and a
     * component that was never set, so bind mode answers {@code null} and the two collapse there; that is a
     * limit of the target, not a reading of §2.9, and it is why this is a subclass's answer rather than one
     * shared here.
     */
    abstract Object statedVoidValue();

    /**
     * The value a field takes when the document never stated it -- {@link RecordField#omitted} answered here,
     * which is what lets both subclasses run a single "everything not seen" pass instead of pre-seeding some
     * fields and defaulting the rest. {@code ctx} is expected to still be scoped to the *enclosing* record
     * (not yet descended into the missing field) -- this itself
     * descends one level via {@link TsonReadContext#field}, so the reported {@link Diagnostic#path()}
     * still names the missing field while its own {@link Diagnostic#dataPosition()} reflects {@code
     * ctx}'s own {@link TsonReadContext#position()} -- both {@link #readFields}'s own callers pass a
     * plain {@code ctx} for a field noticed absent inline (the live cursor is already sitting right
     * at it) and an anchored one (see {@link ShapeResult#anchor()}, via {@link
     * TsonReadContext#withPosition}) for the second "never mentioned at all" pass, where the live
     * cursor has already moved past the whole record.
     */
    final Object valueForMissingField(int schemaIndex, TsonReadContext ctx) {
        RecordField schema = fields.get(schemaIndex).schema();
        String schemaName = fields.get(schemaIndex).name();
        return switch (omitted[schemaIndex]) {
            case MISSING -> {
                ctx.schemaField(schemaName, schemaName, schema.position())
                        .report(rules.missingRequiredField(schemaName));
                yield null;
            }
            // §5.2's Default injection: "the decoder injects the default (or fixed) value".
            case VALUE -> precomputedValue[schemaIndex];
            case NOTHING -> null;
        };
    }

    /**
     * Checks a FIXED field the document actually stated, and re-emits the <em>schema's</em> value for it
     * (§5.2: a fixed field "may be provided with a value matching the fixed value, or omitted"). The
     * document's token decides only whether the document is valid; it never becomes the field's value.
     *
     * <p>Two outcomes are wrong and each is reported: a value contradicting the fixed one, and {@code _}, since
     * a pinned field is never voidable ("at a plain REQUIRED or a REQUIRED_FIXED field, `_` is a validation
     * error").
     *
     * <p><b>One wrong token yields one diagnostic.</b> The stated token is decoded through the field's own
     * parser, which reports for its own reasons (an out-of-range integer, an enum non-member) and then hands
     * back whatever a failed parse returns. Comparing that to the fixed value would report a contradiction
     * inferred from a parse that already failed, so the {@code ctx.reported()} checkpoint idiom this reader
     * stack uses everywhere else applies here too: if decoding reported, the contradiction check is skipped.
     */
    private void verifyFixed(TsonReadContext ctx, int schemaIndex, FieldSink sink, String fieldName) {
        FixedCheck check = fixedCheck[schemaIndex];
        RecordField schema = fields.get(schemaIndex).schema();
        String schemaName = fields.get(schemaIndex).name();
        TsonReadContext fieldCtx = ctx.schemaField(fieldName, schemaName, schema.position());
        if (ctx.peek() instanceof VoidEvent) {
            // A pinned field is never voidable -- `_` is not the pin -- so absence here is always the refusal.
            ctx.next();
            fieldCtx.report(rules.voidAtFixedField(fieldName, String.valueOf(check.value()), VOID));
            return;
        }
        int before = ctx.reported();
        Object written = check.parser().read(fieldCtx);
        if (ctx.reported() > before) {
            // The token isn't a value of the field's own type at all, and that has just been reported against
            // this same path. Whatever `read` handed back is what a failed parse returned, not what the
            // document says, so comparing it to the fixed value would report a contradiction derived from a
            // parse that already failed -- two diagnostics for one wrong token, the second of them evidence
            // of nothing.
            return;
        }
        if (!Objects.equals(ValueIdentity.of(check.atom(), atoms, written),
                ValueIdentity.of(check.atom(), atoms, check.value()))) {
            fieldCtx.report(rules.fixedFieldContradicted(fieldName, Rendered.value(check.value()),
                    Rendered.value(written)));
            return;
        }
        // The precomputed value, which is the same one an omitted FIXED field gets -- whether the document
        // stated it decides nothing about what the field holds (§5.2), so the two routes must not hand over
        // different objects. Each mode's own: bind mode's was decoded by the field's bound parser and tree
        // mode's is the natural value it never narrows. `check` keeps the pre-rebind pair for the comparison
        // above and for that alone, so the written token and the schema's are still judged on one footing.
        sink.accept(schemaIndex, precomputedValue[schemaIndex]);
    }

    /**
     * Decodes every field's default or pin, once every reader of the compilation exists -- each subclass hands
     * this to {@link CompiledReaders#afterEveryReader} as its constructor's last step, after any rebinding, so
     * {@link #precomputedValue} is decoded through the reader the field reads with. A FIXED field's {@code
     * FixedCheck} is decoded through the reader the field was built with, as a written token at it will be.
     *
     * <p>Neither decode is a verdict. Linking has already judged the value one of the field's type, so a
     * refusal through the reader the field was built with is the linker and the reader disagreeing, an {@link
     * IllegalStateException}; a refusal through a rebound reader is the bound component unable to hold a value
     * the schema states, a {@link BindMismatchException}, which fails the compile as every other disagreement
     * between a schema and a class does.
     */
    final void settleHeldValues() {
        for (int i = 0; i < fields.size(); i++) {
            TsonTypeReader<?> built = heldParser[i];
            if (built == null) {
                continue;
            }
            CompiledField field = fields.get(i);
            RecordField schema = field.schema();
            Object value;
            try {
                value = readSchemaDefault(field, built);
            } catch (ReadException e) {
                throw new IllegalStateException("'" + displayName + "': field '" + field.name() + "''s "
                        + heldValueNoun(schema) + " was judged a value of '" + schema.type().text() + "' when the "
                        + "schema linked, but its reader refuses it -- " + e.getMessage(), e);
            }
            if (schema.role() == FieldRole.FIXED) {
                fixedCheck[i] = new FixedCheck(value, built, AtomTypeReader.atomAt(built));
            }
            if (field.parser() != built) {
                try {
                    value = readSchemaDefault(field, field.parser());
                } catch (ReadException e) {
                    throw new BindMismatchException("'" + displayName + "': field '" + field.name() + "''s "
                            + heldValueNoun(schema) + " " + schema.value().orElseThrow().text() + " does not "
                            + "decode to what the field binds -- " + e.getMessage(), e);
                }
            }
            precomputedValue[i] = value;
        }
    }

    private static String heldValueNoun(RecordField schema) {
        return schema.role() == FieldRole.FIXED ? "fixed value" : "default";
    }

    /**
     * The schema's own value for a field, decoded by {@code parser}.
     *
     * <p>Reads through a one-event {@link ListEventSource} wrapping the schema's own literal {@link Token}
     * and a fail-fast-only {@link TsonReadContext}: there is no real stream to pull a schema-composed
     * default from (this runs once, at load, before any document is read) and no real source
     * position for it either (a {@link Position} placeholder stands in). Only a bare token is a default or a pin
     * ([TSON-SCHEMA] §12.1).
     */
    private Object readSchemaDefault(CompiledField field, TsonTypeReader<?> parser) {
        RecordField schema = field.schema();
        String schemaName = field.name();
        Token token = schema.value().orElseThrow(() -> new IllegalStateException("'" + schemaName + "' on '"
                + displayName + "' is " + schema.describe() + " but the schema carries no value for it -- "
                + "DefinitionResolver should never produce this"));
        TokenEvent event = new TokenEvent(token.text(), TokenForm.valueOf(token.form().name()), new Position(0, 0, 0));
        // No policy deliberately: this replays a token the real stream already delivered, so it has been
        // judged once. Checking it again here would report one author token twice.
        TsonReadContext syntheticCtx = TsonReadContext.throwing(new ListEventSource(List.of(event)),
                IdentifierPolicy.none());
        return parser.read(syntheticCtx);
    }

    /** What field {@code i} yields when a document never writes it ({@link RecordField#omitted}). */
    final RecordField.Omitted omitted(int i) {
        return omitted[i];
    }
}
