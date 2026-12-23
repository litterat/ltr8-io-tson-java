package io.ltr8.tson.compiler;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.*;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.schema.atom.IdentifierGrammar;
import io.ltr8.tson.schema.resolved.SlotType;
import io.ltr8.tson.schema.resolved.HeldValue;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.compiler.reader.ForeignScope;
import io.ltr8.tson.compiler.reader.ScopeCrossing;
import io.ltr8.tson.compiler.stream.FieldName;
import io.ltr8.tson.compiler.stream.TsonEvent;
import io.ltr8.tson.compiler.stream.TsonEventSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The one backing implementation of {@link TsonReadContext}. It holds no policy of its own -- {@link #report}
 * enriches a problem with the path and positions tracked here and hands it to the read's {@link
 * DiagnosticsReceiver}, which decides what happens next. Package-private: a caller only ever reaches this
 * through {@link TsonReadContext}'s own static factories, never by name -- see that interface's own Javadoc for
 * why it's an interface at all.
 */
final class DefaultTsonReadContext implements TsonReadContext {

    /**
     * Every scoped copy of a single read (see {@link #field}/{@link #index}/{@link
     * #schemaField}/{@link #withPosition}) shares one of these -- the real event source, its
     * own live cursor position (mutated by {@link #peek}/{@link #next} regardless of which copy made
     * the call, since there is only ever one real cursor per read), the receiver every copy reports
     * through, and the running count of what they have reported.
     */
    private static final class Cursor {
        final TsonEventSource events;
        final DiagnosticsReceiver receiver;

        /**
         * [TSON-DATA] §8.2's identifier policy over the names this document carries, defaulting to Highly
         * Restrictive as §8.2 says it SHOULD. Per read rather than per context, so every derived context
         * checks against the one a caller named.
         */
        final IdentifierPolicy identifierPolicy;

        /**
         * Where the cursor is: the position of the last event {@link #peek()} or {@link #next()} returned,
         * {@code null} before the first. <b>Held as the event's own {@link SourcePosition}, not wrapped</b>
         * -- {@link #position()} wraps it when asked, which is once per diagnostic, where this is assigned
         * on every pull. An {@link Optional} per pull was 2.6 KB of the ~23 KB a read allocated, for a value
         * the event already carries and almost no read ever looks at.
         */
        SourcePosition position;

        int reported;

        /**
         * Events consumed by a {@link #lookingAhead} pass and rewound, replayed ahead of {@code events}
         * until they run out. Empty for the whole of an ordinary read -- the one thing that fills it is a
         * caller that had to look further than {@link #peek()} reaches to know what to do next.
         */
        final Deque<TsonEvent> rewound = new ArrayDeque<>();

        /** Where {@link #next()} records what it consumes while a lookahead is running, else {@code null}. */
        List<TsonEvent> recording;

        /** The rule {@link #nextFieldName} is pulling a field name under, else {@code null}: a schemaless record's. */
        FieldNameRule fieldNameRule;

        /**
         * Field names a lookahead pulled from the source and nothing has yet read, each judged when a reader
         * does ({@link #next()}); {@code null} until a lookahead crosses one, so an ordinary read allocates none.
         */
        Set<TsonEvent> unjudged;

        /** False while {@link #discardUnjudged} skips a value no rule is judging; true for the whole of a read. */
        boolean judging = true;

        /**
         * True for a read without a schema of a document that names one ({@link #leavingFieldNamesToTheSchema}):
         * its field names are the named schema's to judge, so no schemaless rule judges them.
         */
        boolean fieldNamesTheSchemas;

        /**
         * Where a schema document's read hands each reference it produces by name ({@link #heldByName}); {@code
         * null} for every other read, which is what {@link #readsSchemaDocument()} answers from.
         */
        final TsonReadContext.HeldByName heldByName;

        /** Whether the document is a value body ({@link TsonReadContext#readsValueBody()}). */
        final boolean valueBody;

        /** Depth of {@link #readingSchemaNames} reads the cursor is inside; {@code 0} for a data document's read. */
        int schemaNames;

        /**
         * The foreign value the cursor is inside, innermost first; {@code null} in the document's own scope. On the
         * cursor rather than on each context, as one more field per context copy would be bytes on every read: a
         * foreign value is read by one call that returns before anything outside it reads on ({@link #CROSSING}).
         */
        Scope scope;

        Cursor(TsonEventSource events, DiagnosticsReceiver receiver, IdentifierPolicy identifierPolicy,
               TsonReadContext.HeldByName heldByName,
               boolean valueBody) {
            this.events = events;
            this.receiver = receiver;
            this.identifierPolicy = identifierPolicy;
            this.heldByName = heldByName;
            this.valueBody = valueBody;
        }
    }

    /**
     * One step of the descent, linked to the step before it -- {@code /lines}, {@code /2}, {@code /sku} as
     * three nodes rather than three progressively longer strings.
     *
     * <p><b>Both pointers a diagnostic carries are built from this, and only when one is built.</b> A read
     * that reports nothing -- which is every read of a valid document, the overwhelming majority -- pays a
     * node per step and no string at all, where concatenating eagerly cost a {@code StringBuilder}, a
     * {@code String} and its array at every field of every value, then threw them away. The structure is
     * what matters beyond this implementation: any port descends the same way and would inherit the same
     * waste from the same shape.
     *
     * <p>{@code schemaName} is what keeps the two pointers apart. Every schema step is a data step, but not
     * the reverse: an array index moves through the document without moving through the schema, whose
     * element type is declared once for the whole array. So one chain carries both, and the schema pointer
     * renders the subset that has a schema name. The two names of one step differ where a name type's form
     * matches a document's {@code Content-Type} to a declared {@code content-type}: the data path spells the
     * key as written, which is the only spelling RFC 6901 finds in the document, and the schema pointer the
     * declaration.
     *
     * @param name       the field name as the document wrote it, or {@code null} for an array index
     * @param index      the array index, meaningful only when {@code name} is {@code null}
     * @param schemaName the declared field's name, or {@code null} for a step the schema pointer does not take
     */
    private record PathStep(PathStep parent, String name, int index, String schemaName) {
    }

    private final Cursor cursor;

    /** The step this context sits at; {@code null} at the root, whose path is {@code ""}. */
    private final PathStep tail;

    /**
     * The schema pointer's own root -- the declaration the descent entered through, e.g. {@code "/person"}
     * -- or {@code null} where no schema is in scope. Held apart from {@link #tail} because a re-anchoring
     * record replaces the identity and the line while the pointer keeps growing ({@link SchemaLocation}).
     */
    private final String schemaRoot;
    private final String schemaId;
    private final Optional<SourcePosition> schemaPosition;

    private final Optional<SourcePosition> positionOverride;

    /**
     * One foreign value's scope ([TSON-SCHEMA] §7.9), entered at {@code start}: the schema pointer renders the steps
     * after it, into the foreign schema, and a schema document's sink hears nothing inside it, the names there being
     * the foreign schema's and judged by its own readers. {@code schemaNames} is the depth of {@link
     * #readingSchemaNames} reads the scope began inside, which a resolved form read within it counts above.
     */
    private record Scope(ForeignScope boundary, Scope parent, PathStep start, int schemaNames) {

        /** What a diagnostic raised inside the scope adds to its message: every boundary crossed, innermost first. */
        String suffix() {
            StringBuilder out = new StringBuilder(" (read in the scope of ").append(boundary.schema())
                    .append(", through the extern ").append(boundary.through());
            for (Scope outer = parent; outer != null; outer = outer.parent) {
                out.append(", within ").append(outer.boundary.through());
            }
            return out.append("; [TSON-SCHEMA] §7.9)").toString();
        }
    }

    private DefaultTsonReadContext(Cursor cursor, PathStep tail, String schemaRoot, String schemaId,
                                    Optional<SourcePosition> schemaPosition,
                                    Optional<SourcePosition> positionOverride) {
        this.cursor = cursor;
        this.tail = tail;
        this.schemaRoot = schemaRoot;
        this.schemaId = schemaId;
        this.schemaPosition = schemaPosition;
        this.positionOverride = positionOverride;
    }

    /**
     * Reading a foreign value ({@link ScopeCrossing}). The cast cannot fail for a context this library made (see
     * {@link #lookingAhead}).
     */
    static final ScopeCrossing CROSSING = (ctx, boundary, reader) -> {
        DefaultTsonReadContext outer = (DefaultTsonReadContext) ctx;
        Cursor cursor = outer.cursor;
        Scope enclosing = cursor.scope;
        cursor.scope = new Scope(boundary, enclosing, outer.tail, cursor.schemaNames);
        try {
            return reader.read(new DefaultTsonReadContext(cursor, outer.tail, null, null, Optional.empty(),
                    outer.positionOverride));
        } finally {
            cursor.scope = enclosing;
        }
    };

    static TsonReadContext of(TsonEventSource events, DiagnosticsReceiver receiver) {
        return of(events, receiver, IdentifierPolicy.defaults());
    }

    static TsonReadContext of(TsonEventSource events, DiagnosticsReceiver receiver,
                              IdentifierPolicy identifierPolicy) {
        return new DefaultTsonReadContext(new Cursor(events, receiver, identifierPolicy, null, false), null, null, null,
                Optional.empty(), Optional.empty());
    }

    /** {@link #of(TsonEventSource, DiagnosticsReceiver, IdentifierPolicy)} for a value inside a schema document. */
    static TsonReadContext ofSchemaDocument(TsonEventSource events, DiagnosticsReceiver receiver,
                                            IdentifierPolicy identifierPolicy,
                                            TsonReadContext.HeldByName heldByName, boolean valueBody) {
        return new DefaultTsonReadContext(new Cursor(events, receiver, identifierPolicy, heldByName, valueBody), null,
                null, null, Optional.empty(), Optional.empty());
    }

    private DefaultTsonReadContext stepping(PathStep step) {
        return new DefaultTsonReadContext(cursor, step, schemaRoot, schemaId, schemaPosition, positionOverride);
    }

    @Override
    public TsonEvent peek() {
        TsonEvent e = cursor.rewound.isEmpty() ? cursor.events.peek() : cursor.rewound.peekFirst();
        cursor.position = e.position();
        return e;
    }

    @Override
    public TsonEvent next() {
        boolean fresh = cursor.rewound.isEmpty();
        TsonEvent e = fresh ? cursor.events.next() : cursor.rewound.removeFirst();
        cursor.position = e.position();
        if (cursor.recording != null) {
            cursor.recording.add(e);
        }
        if (fresh && cursor.recording != null && e instanceof FieldName) {
            if (cursor.unjudged == null) {
                cursor.unjudged = Collections.newSetFromMap(new IdentityHashMap<>());
            }
            cursor.unjudged.add(e);
        } else if (fresh || cursor.recording == null && cursor.unjudged != null && cursor.unjudged.remove(e)) {
            checkNameHygiene(e);
        }
        return e;
    }

    @Override
    public FieldName nextFieldName(FieldNameRule rule) {
        FieldNameRule outer = cursor.fieldNameRule;
        cursor.fieldNameRule = rule;
        try {
            return (FieldName) next();
        } finally {
            cursor.fieldNameRule = outer;
        }
    }

    /**
     * [TSON-DATA] §8.2's <b>restricted-character and restricted-script</b> rules over the three names a Class 1
     * document carries -- a type-ref name, an annotation name and a record's field names: §7.4 makes the first two
     * qualified names, whose segments are identifiers, and matches a field name against §7.7 where no schema is named.
     *
     * <p>A field name reaches the same rules as the other two because it is the same thing: §2.5 makes it an
     * identifier at every layer, so there is one name rule and no per-conformance-class exception to it. The
     * look-alike rule is the one that is not here, and only because it is a property of a <em>set</em> rather
     * than of a name -- {@code SchemalessTreeReader} asks it of a record's field names once the record is
     * read.
     *
     * <p>Both default on, which §8.2 requires: the identifier profile MUST apply, and a name's scripts SHOULD
     * be judged at Highly Restrictive over the whole name. They are one report shape because they are one outcome -- the
     * document is refused, and which table said so is the message's business.
     *
     * <p><b>Here rather than beside the grammar in {@code TsonDataStream}, because a refusal is reported and
     * not thrown.</b> §8.2 makes a restricted-character failure a policy refusal: the document is not invalid,
     * it is refused by this processor under a policy reading data the UCD does not freeze, and it MUST NOT be
     * reported in any of §8.1's four categories. Where the stream reads a name it throws
     * {@link ParseException}, which can only say "invalid" -- the one thing this is not -- and the one
     * receiver it holds is its token surface's, present only when it was built with a policy. Every context
     * has a receiver. So the grammar stays there, where a failure really is a parse error
     * ({@code IdentifierGrammar.validate}), and the policy is applied here.
     *
     * <p><b>Only on a freshly pulled event.</b> {@link TsonReadContext#lookingAhead} rewinds what it
     * consumed and a reader replays it, so checking every event would report a refused name once per
     * lookahead that crossed it. {@code NameHygieneTest} pins exactly-once across every shape an annotation
     * takes, the nested and map-key ones included, because that is what would regress silently. A field name
     * differs only in when it is judged: one a lookahead pulls waits for the reader that reads it, since which
     * rule applies is that reader's to say ({@link #nextFieldName}) and the lookahead's scan cannot know it.
     *
     * <p><b>Not where the token surface's policy runs</b> -- that is {@code TsonDataStream}, which gets
     * exactly-once for free by sitting upstream of the rewind. The two surfaces sit on opposite sides of
     * it because they default differently: the token policy defaults <em>off</em>, so the stream's check is
     * a field read and a branch on every ordinary read, where this rule §8.2 defaults <em>on</em> and has
     * to run wherever a name is actually delivered.
     */
    private void checkNameHygiene(TsonEvent event) {
        if (!cursor.judging) {
            return;
        }
        String name = switch (event) {
            case io.ltr8.tson.compiler.stream.TypeRef typeRef -> typeRef.name();
            case io.ltr8.tson.compiler.stream.AnnotationStart annotation -> annotation.name();
            case FieldName field -> {
                judgeFieldName(field.name());
                yield null;
            }
            default -> null;
        };
        if (name != null) {
            judgeName(name, IdentifierGrammar.PROFILE, false);
        }
    }

    /**
     * [TSON-DATA] §2.5: a record's field name is read by its record's name type ([TSON-SCHEMA] §5.2). Under a
     * schema-directed record's {@link FieldNameRule}, a name the type refuses is reported nothing here: it can
     * match no declared field, the reader reports it {@code UNRECOGNIZED_FIELD} with the type's reason, and being
     * no name of the type it meets no hygiene rule. One the type admits meets the per-name rules under its profile.
     * A schemaless record has no type but §2.5's identifier, and no field list to report against, so there a name
     * the grammar refuses is {@code ATOM_FORM_INVALID}. Either refusal is at the field's own path.
     */
    private void judgeFieldName(String name) {
        FieldNameRule rule = cursor.fieldNameRule;
        if (rule != null) {
            if (rule.refusal(name).isEmpty()) {
                judgeName(name, rule.profile(), true);
            }
            return;
        }
        if (cursor.fieldNamesTheSchemas) {
            return;
        }
        Optional<String> violation = IdentifierGrammar.validate(name);
        if (violation.isPresent()) {
            field(name).report(Diagnostic.Code.ATOM_FORM_INVALID, "'" + name + "' is not a field name -- "
                    + violation.get() + ". A record's field names are identifiers (§2.5); a key that is not a name "
                    + "belongs in a map, written '{ key => value }'", "an identifier", "'" + name + "'");
            return;
        }
        judgeName(name, IdentifierGrammar.PROFILE, true);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The same two rules {@link #checkNameHygiene} applies to the names the stream carries, under this
     * value's own profile rather than §7.7's: the characters a profile adds are its own, as {@code -} is
     * §7.7's ({@link IdentifierProfile#restrictedCharacter}).
     */
    @Override
    public boolean refusesName(String name, IdentifierProfile profile) {
        return judgeName(name, profile, false);
    }

    @Override
    public IdentifierPolicy identifierPolicy() {
        return cursor.identifierPolicy;
    }

    @Override
    public boolean readsSchemaDocument() {
        return sink() != null;
    }

    @Override
    public boolean readsSchemaNames() {
        return sink() != null || cursor.schemaNames > (cursor.scope == null ? 0 : cursor.scope.schemaNames());
    }

    /** The schema document's sink, which a foreign value's scope does not reach ({@link Scope}). */
    private TsonReadContext.HeldByName sink() {
        return cursor.scope == null ? cursor.heldByName : null;
    }

    /**
     * Runs {@code read} with names at kind- and reference-typed positions resolving in the document ({@link
     * TsonReadContext#readsSchemaNames()}): the read of a value of the kernel's {@code schema}. The cast cannot fail
     * for a context this library made (see {@link #lookingAhead}).
     */
    static <T> T readingSchemaNames(TsonReadContext ctx, java.util.function.Supplier<T> read) {
        Cursor cursor = ((DefaultTsonReadContext) ctx).cursor;
        cursor.schemaNames++;
        try {
            return read.get();
        } finally {
            cursor.schemaNames--;
        }
    }

    @Override
    public boolean readsValueBody() {
        return cursor.valueBody && cursor.scope == null;
    }

    @Override
    public void heldByName(TypeRef reference, SlotType type, ValueRef<?> cell) {
        if (sink() == null) {
            return;
        }
        cursor.heldByName.held(slot(), type, reference, cell);
    }

    @Override
    public void heldAsWritten(String field, String sibling, io.ltr8.tson.schema.meta.TypeExpr named,
                              List<TsonEvent> written) {
        if (sink() == null) {
            return;
        }
        cursor.heldByName.heldAsWritten(new HeldValue(slot(), field, sibling, Optional.ofNullable(named),
                List.copyOf(written)));
    }

    /** The path this context has descended from the value's root: a field name, a key, or an index per step. */
    private List<String> slot() {
        List<String> slot = new ArrayList<>();
        for (PathStep step = tail; step != null; step = step.parent()) {
            slot.add(step.name() != null ? step.name() : Integer.toString(step.index()));
        }
        Collections.reverse(slot);
        return List.copyOf(slot);
    }

    /**
     * The per-name rules over {@code name}, reported at this context's position or, for a field name, at the
     * field's own -- a step built only when there is something to report, since this runs on every name.
     */
    private boolean judgeName(String name, IdentifierProfile profile, boolean fieldName) {
        List<IdentifierPolicy.Violation> violations = cursor.identifierPolicy.judge(name, profile);
        if (violations.isEmpty()) {
            return false;
        }
        TsonReadContext at = fieldName ? field(name) : this;
        for (IdentifierPolicy.Violation violation : violations) {
            refuse(at, name, violation.reason(), violation.code());
        }
        return true;
    }

    /**
     * One shape for both name-hygiene rules: refused under this read's <em>name</em> policy, never
     * invalid. The rule is the code -- a character outside the identifier profile and a script the policy
     * does not admit want different fixes, so they are two codes rather than one code and a discriminator
     * beside it.
     */
    private static void refuse(TsonReadContext at, String name, String violation, Diagnostic.Code code) {
        at.report(code, "the name " + violation, "a name this processor will accept", "'" + name + "'");
    }

    /**
     * Marks {@code ctx}'s read as one without a schema of a document that names one: a Class 1 read, or one
     * told to ignore the schema. [TSON-DATA] §2.5's identifier rule holds a schemaless document's field names,
     * and a document that names a schema has field names of that schema's types ([TSON-SCHEMA] §5.2), which a
     * read without it cannot know; so its field names meet neither the identifier grammar nor the per-name
     * rules, and the read judges what it can -- syntax, type-refs and annotation names, which are identifiers
     * at every layer, and the built-in vocabulary. The look-alike rule over a record's set stays, being a
     * relation between names whatever their type. The cast cannot fail (see {@link #lookingAhead}).
     */
    static void leavingFieldNamesToTheSchema(TsonReadContext ctx) {
        ((DefaultTsonReadContext) ctx).cursor.fieldNamesTheSchemas = true;
    }

    /**
     * Skips the data value at {@code ctx}'s cursor judging nothing in it: no name in it meets a name rule. For a
     * value a read abandons unread -- its schema could not be obtained or did not load, or names no type the
     * root could take -- since a document no schema is judging is not judged ([TSON-DATA] §8.1), and judging its
     * names by the schemaless rule would hand down verdicts a schema might have relaxed, beside the one problem
     * that is the real one. The syntax is still read, because skipping a value is parsing it. The cast cannot
     * fail for a context this library made (see {@link #lookingAhead}).
     */
    static void discardUnjudged(TsonReadContext ctx) {
        unjudged(ctx, io.ltr8.tson.compiler.stream.EventSkip::dataValue);
    }

    /** {@link TsonReadContext#skipUnjudged}'s implementation, which carries the contract. */
    static void skipUnjudged(TsonReadContext ctx) {
        unjudged(ctx, io.ltr8.tson.compiler.stream.EventSkip::dataValue);
    }

    private static void unjudged(TsonReadContext ctx, java.util.function.Consumer<TsonReadContext> skip) {
        Cursor cursor = ((DefaultTsonReadContext) ctx).cursor;
        boolean outer = cursor.judging;
        cursor.judging = false;
        try {
            skip.accept(ctx);
        } finally {
            cursor.judging = outer;
        }
    }

    /**
     * {@link TsonReadContext#lookingAhead}'s implementation, which carries the contract and the reasoning.
     * The cast cannot fail for a context this library made: this class is the interface's one implementation
     * (see the class note), and every context reaches a reader through {@link TsonReadContext#of}.
     */
    static <T> T lookingAhead(TsonReadContext ctx, Function<TsonReadContext, T> lookahead) {
        Cursor cursor = ((DefaultTsonReadContext) ctx).cursor;
        List<TsonEvent> consumed = new ArrayList<>();
        List<TsonEvent> outer = cursor.recording;
        cursor.recording = consumed;
        try {
            return lookahead.apply(ctx);
        } finally {
            cursor.recording = outer;
            // Front of the queue, in the order they were read: these events precede whatever is still
            // unread, and a nested lookahead's rewind must land ahead of the enclosing one's.
            // The rewound queue is the single record of what has been read and put back: an enclosing
            // lookahead does not also take these, or it would push back a second copy of events this one
            // has already returned. It records them again itself if it reads through them.
            for (int i = consumed.size() - 1; i >= 0; i--) {
                cursor.rewound.addFirst(consumed.get(i));
            }
        }
    }

    /** {@link TsonReadContext#asWritten}: the lookahead's own record of what it consumed is the value's events. */
    static List<TsonEvent> asWritten(TsonReadContext ctx) {
        Cursor cursor = ((DefaultTsonReadContext) ctx).cursor;
        return lookingAhead(ctx, lookahead -> {
            io.ltr8.tson.compiler.stream.EventSkip.dataValue(lookahead);
            return List.copyOf(cursor.recording);
        });
    }

    /**
     * {@link TsonReadContext#spendTypeRef}: the annotations are looked past and put back, and the type-ref behind them
     * is the one event taken out of the queue. A lookahead records what it reads to rewind it, and a type-ref taken
     * out from under one would be missing from what it puts back.
     */
    static void spendTypeRef(TsonReadContext ctx) {
        Cursor cursor = ((DefaultTsonReadContext) ctx).cursor;
        if (cursor.recording != null) {
            throw new IllegalStateException("a type-ref is spent by a read, never inside a lookahead");
        }
        List<TsonEvent> annotations = lookingAhead(ctx, lookahead -> {
            io.ltr8.tson.compiler.stream.EventSkip.annotations(lookahead);
            return List.copyOf(cursor.recording);
        });
        annotations.forEach(ignored -> cursor.rewound.removeFirst());
        if (ctx.peek() instanceof io.ltr8.tson.compiler.stream.TypeRef) {
            ctx.next();
        }
        for (int i = annotations.size() - 1; i >= 0; i--) {
            cursor.rewound.addFirst(annotations.get(i));
        }
    }

    @Override
    public Optional<SourcePosition> position() {
        return positionOverride.isPresent() ? positionOverride : Optional.ofNullable(cursor.position);
    }

    /** Built on demand, from {@link #schemaRoot} plus the marked steps -- see {@link PathStep}. */
    @Override
    public Optional<SchemaLocation> schemaLocation() {
        if (schemaRoot == null) {
            return Optional.empty();
        }
        return Optional.of(new SchemaLocation(schemaId, render(true), schemaPosition));
    }

    /** Built on demand, from every step -- see {@link PathStep}. */
    @Override
    public String path() {
        return render(false);
    }

    /**
     * The RFC 6901 pointer {@link #tail}'s chain spells: every step for the data path, the ones with a
     * {@code schemaName} for the schema pointer, by that name. Rendered nowhere else, and reached only by
     * {@link #report} and a caller that asks.
     */
    private String render(boolean schemaOnly) {
        StringBuilder out = new StringBuilder();
        if (schemaOnly) {
            out.append(schemaRoot);
        }
        append(out, tail, schemaOnly, schemaOnly && cursor.scope != null ? cursor.scope.start() : null);
        return out.toString();
    }

    /** {@code step}'s chain back to {@code from}, exclusive: a foreign scope's pointer begins inside it. */
    private static void append(StringBuilder out, PathStep step, boolean schemaOnly, PathStep from) {
        if (step == null || step == from) {
            return;
        }
        // Parent first: the chain links backwards, the pointer reads forwards.
        append(out, step.parent(), schemaOnly, from);
        if (schemaOnly) {
            if (step.schemaName() != null) {
                out.append('/').append(escape(step.schemaName()));
            }
            return;
        }
        out.append('/');
        if (step.name() != null) {
            out.append(escape(step.name()));
        } else {
            out.append(step.index());
        }
    }

    @Override
    public TsonReadContext field(String name) {
        return stepping(new PathStep(tail, name, -1, null));
    }

    @Override
    public TsonReadContext index(int i) {
        return stepping(new PathStep(tail, null, i, null));
    }

    @Override
    public TsonReadContext schemaField(String stated, String declared, Optional<SourcePosition> fieldPosition) {
        // The same one allocation stepping() makes for every other descent; the ternary only chooses which
        // position it carries, and an absent one leaves the enclosing record's exactly as before.
        return new DefaultTsonReadContext(cursor, new PathStep(tail, stated, -1, schemaRoot != null ? declared : null),
                schemaRoot, schemaId, fieldPosition.isPresent() ? fieldPosition : schemaPosition,
                positionOverride);
    }

    @Override
    public TsonReadContext inRecord(SchemaLocation declaration) {
        reached(declaration);
        // The pointer survives, the anchor does not: this record declares the field the pointer now ends
        // with, so it is what a reader following the pointer needs opened. Only an outermost record, with no
        // pointer to extend, contributes its own name as the path's root.
        if (schemaRoot == null) {
            return anchoredOn(declaration.pointer(), declaration.schemaId(), declaration.position());
        }
        return anchoredOn(schemaRoot, declaration.schemaId(),
                declaration.position().isPresent() ? declaration.position() : schemaPosition);
    }

    @Override
    public TsonReadContext underDeclaration(SchemaLocation declaration) {
        reached(declaration);
        return schemaRoot != null
                ? this
                : anchoredOn(declaration.pointer(), declaration.schemaId(), declaration.position());
    }

    @Override
    public void typeNamed(String name) {
        if (sink() != null) {
            cursor.heldByName.typeNamed(name);
        }
    }

    @Override
    public void pinsUnmatched(String base, Set<String> selectors, BiPredicate<String, String> samePin) {
        if (sink() != null) {
            cursor.heldByName.pinsUnmatched(base, selectors, samePin);
        }
    }

    /** A schema document's read tells its sink each declaration a reader reads against ({@link HeldByName#reached}). */
    private void reached(SchemaLocation declaration) {
        if (sink() != null) {
            cursor.heldByName.reached(declaration);
        }
    }

    private TsonReadContext anchoredOn(String root, String id, Optional<SourcePosition> position) {
        return new DefaultTsonReadContext(cursor, tail, root, id, position, positionOverride);
    }

    @Override
    public TsonReadContext withPosition(Optional<SourcePosition> position) {
        return new DefaultTsonReadContext(cursor, tail, schemaRoot, schemaId, schemaPosition, position);
    }

    /** The one place a read builds a {@link Diagnostic} -- every report, refusal included, lands here. */
    @Override
    public void report(Diagnostic.Code code, String message, String expected, String actual) {
        // All three schema-end components come from the one SchemaLocation the descent accumulated, so they
        // cannot disagree about which document to open. A read with no schema behind it carries none of them:
        // Diagnostic spells a missing identity "" and a missing pointer as an absence, since for a pointer
        // "" is the root.
        Diagnostic diagnostic = new Diagnostic(Optional.of(render(false)),
                schemaRoot == null ? Optional.empty() : Optional.of(render(true)),
                schemaRoot == null ? "" : schemaId, code, cursor.scope == null ? message : message + cursor.scope.suffix(),
                expected, actual,
                position(), schemaRoot == null ? Optional.empty() : schemaPosition);
        cursor.reported++;
        cursor.receiver.report(diagnostic);
    }

    @Override
    public int reported() {
        return cursor.reported;
    }

    private static String escape(String name) {
        return name.replace("~", "~0").replace("/", "~1");
    }
}
