package io.ltr8.tson.compiler;

import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.KernelAtoms;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.IdentifierGrammar;
import io.ltr8.tson.base.*;
import io.ltr8.tson.base.diagnostics.Refusal;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.schema.resolved.SlotType;
import io.ltr8.tson.schema.resolved.HeldValue;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.compiler.stream.FieldName;
import io.ltr8.tson.compiler.stream.TsonEvent;
import io.ltr8.tson.compiler.stream.TsonEventSource;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Carried through every {@link TsonTypeReader#read(TsonReadContext)} call -- the read's own pull
 * cursor over a {@link TsonEventSource}, error sink, current path, and position tracking. Orthogonal
 * to DOM vs. object-binding mode: both share the same composite readers (record/array/map/tuple/
 * atom), which are the only things that ever touch this.
 *
 * <p>An interface, not a concrete class, deliberately -- the backing implementation can change later
 * (e.g. a different {@link TsonEventSource}) without breaking this contract. Kept in mind but not
 * built yet: {@link TsonTypeReader#read} could eventually take *only* a {@code TsonReadContext} with
 * no separate value parameter at all if every remaining caller moved to pull-based reading; today's
 * shape (a single {@code ctx} parameter already) is the step that got taken.
 *
 * <p><b>{@link #peek()}/{@link #next()} are the core primitives</b> every reader consumes, delegating
 * to a single {@link TsonEventSource} shared across an entire read -- every scoped copy this
 * interface hands back (see {@link #field}/{@link #index}/{@link #schemaField}) points at the
 * *same* underlying source and diagnostic sink, so pulling an event through any one copy is visible
 * to all of them. {@link #position()} is not a stored, per-copy value -- it always reflects whichever
 * event was most recently peeked or consumed, on *any* copy, since there is only ever one real cursor
 * per read.
 *
 * <p><b>Where a problem goes is the {@link DiagnosticsReceiver}'s decision, not this context's</b>
 * -- {@link #report} builds the {@link Diagnostic} from the path and positions tracked here, then hands
 * it over. A fail-fast receiver throws {@link ReadException} the instant it's called; a collecting
 * one accumulates and returns normally, letting the read continue. Every reader calls {@code report(...)}
 * identically either way, and no call site branches on the policy. A reader needing to know whether its
 * own children reported anything asks {@link #reported()}, which works for every receiver -- including
 * one that streams its diagnostics somewhere and keeps no list at all.
 *
 * <p><b>The "offer my own declaration" convention</b>: every reader's {@code read(ctx)} starts by offering
 * its own declaration to the schema location before doing anything else -- {@link #inRecord} for a record,
 * {@link #underDeclaration} for everything else -- and the two differ in exactly the way {@link
 * SchemaLocation} explains: a record re-anchors the identity and position on itself because it declares the
 * field the pointer ends with, while an atom's or container's own declaration is only a seed, taken when
 * nothing encloses it. So a diagnostic from inside the {@code int32} reader for {@code person}'s {@code age}
 * field carries person.tn's {@code /person/age}, not numeric.tn's {@code int32}; the same atom read at the root
 * of a document still carries its own.
 *
 * <p>The pointer itself is accumulated on descent, not claimed: {@link #schemaField} steps both the data path
 * and the schema pointer, {@link #field}/{@link #index} step the data path alone. A map key or an array index
 * is a data step with no schema step -- the schema says one thing about every entry of a map, so {@code
 * /person/tags} is the schema location of every {@code /tags/<key>}. An <em>unrecognized</em> field is the
 * other case for plain {@link #field}: it names nothing in the schema, so extending the schema pointer with
 * it would invent a location that does not exist.
 *
 * <p><b>A missing value (e.g. a missing required field) needs no special casing when it's noticed
 * inline</b> -- a reader that decides a field is absent without ever calling {@link #peek()}/{@link
 * #next()} for it (there is nothing in the stream to pull) simply reports against whatever {@link
 * #position()} the shared cursor was already at -- the enclosing container's own nearest real anchor
 * in the submitted text, for free, with no null-value parameter or fallback logic needed anywhere.
 * A field never mentioned by the data at all can only be noticed *after* the whole enclosing record
 * has already been consumed (there's no event of its own to notice it at), by which point the shared
 * cursor has moved on -- {@link #withPosition} exists for exactly this: pinning a context's own
 * {@link #position()} to a value captured earlier (the record's own opening position) rather than
 * whatever the live cursor has drifted to since.
 *
 * <p><b>Continue-on-failure, not stop-on-failure</b>: after a call to {@link #report} returns
 * (collecting mode -- in fail-fast mode it never returns), the caller continues with {@code null} as
 * that field's/element's/entry's own value and keeps reading its siblings, so one pass finds every
 * problem. An array/tuple element is never dropped from the read on failure -- its index still counts,
 * so later elements' own {@link #index} positions stay accurate against the original data. The value
 * those reads were building is then abandoned: every read is all-or-nothing ({@code ConstructionGuard}).
 */
public interface TsonReadContext {

    /** The next event, without consuming it -- repeated calls with no intervening {@link #next()} return the same event. */
    TsonEvent peek();

    /** Consumes and returns the next event, advancing {@link #position()} to reflect it. */
    TsonEvent next();

    /** The position of whichever event was most recently peeked or consumed, on any copy of this context sharing the same read. */
    Optional<SourcePosition> position();

    /** The declaration currently governing this read -- absent for a read with no schema behind it at all. */
    Optional<SchemaLocation> schemaLocation();

    /** The path to the value currently being read, as an RFC 6901 JSON Pointer accumulated by {@link #field}/{@link #index}. */
    String path();

    /**
     * A copy of this context scoped one step deeper in the <em>data</em> only -- {@code name} is RFC
     * 6901-escaped into the path. For a map entry, or a field the schema does not declare; a declared record
     * field uses {@link #schemaField} so both ends descend together.
     */
    TsonReadContext field(String name);

    /** A copy of this context scoped one array/tuple element deeper -- a data step, with no schema step. */
    TsonReadContext index(int i);

    /**
     * A copy of this context scoped one <em>declared record field</em> deeper, stepping the data path, the
     * schema pointer <em>and</em> the schema position together -- the one descent where the schema has a name
     * of its own for where we went, and a line of its own to go with it.
     *
     * <p>{@code fieldPosition} is the field's own declaration position, so a diagnostic against
     * {@code /person/age} is located at {@code age} rather than at {@code person}'s line -- the finest a
     * per-declaration table could offer, and one level coarser than the pointer it sits beside. It is a
     * parameter rather than an overload because every caller has the field in hand: a second method would be
     * a second way to take this descent, and the one that forgot the position would be the tempting one.
     *
     * <p><b>Absent keeps the enclosing record's position</b>, which is the honest answer for a document whose
     * source this resolver never saw -- a hand-built one, or the bootstrap.
     *
     * <p><b>Two names, because the document and the schema may spell one field two ways</b>: under a
     * case-folding name type a document's {@code Content-Type} is the field {@code content-type}. The data path
     * takes {@code stated}, the name as the document wrote it, since RFC 6901 compares exactly and a pointer to
     * the declared spelling names nothing in the document; the schema pointer takes {@code declared}. A field
     * the document never wrote -- a missing or defaulted one -- passes its declared name as both.
     */
    TsonReadContext schemaField(String stated, String declared, Optional<SourcePosition> fieldPosition);

    /**
     * A copy of this context anchored on the record now reading: {@code declaration}'s identity and position
     * replace whatever was there, and its pointer is taken only if none has been established. See this
     * interface's own "offer my own declaration" note.
     */
    TsonReadContext inRecord(SchemaLocation declaration);

    /**
     * A copy of this context with {@code declaration} taken <em>only</em> if no schema location has been
     * established yet -- what every non-record reader offers, so its own declaration locates a value read at
     * the root of a document without displacing the enclosing record's when there is one.
     */
    TsonReadContext underDeclaration(SchemaLocation declaration);

    /**
     * A copy of this context whose {@link #position()} is pinned to {@code position} rather than
     * following the shared cursor -- see this interface's own note on a field never mentioned by the
     * data at all. {@link #peek()}/{@link #next()} on the returned copy still pull from the same
     * live, shared cursor as always; only {@link #position()} itself is overridden.
     */
    TsonReadContext withPosition(Optional<SourcePosition> position);

    /**
     * Builds a {@link Diagnostic} for one problem at the current {@link #path()}/{@link #position()}/{@link
     * #schemaLocation()} and hands it to this read's {@link DiagnosticsReceiver}, which decides its
     * fate -- a fail-fast receiver throws {@link ReadException} from here and never returns.
     */
    void report(Diagnostic.Code code, String message, String expected, String actual);

    /**
     * Hands one of a family's rules to this read's receiver, located here.
     *
     * <p>The rule states four of a {@link Diagnostic}'s nine components and this context supplies the other
     * five ({@code base.diagnostics}), so the unpacking lives here rather than in each reader -- one place
     * adds a location, so one place takes a {@link Refusal} apart.
     */
    default void report(Refusal refusal) {
        report(refusal.code(), refusal.message(), refusal.expected(), refusal.actual());
    }


    // A [TSON-DATA] §8.2 name-hygiene refusal reports through this same method, and has no channel of its
    // own: what distinguishes it is its `code` (CONFUSABLE_NAMES / RESTRICTED_CHARACTER / RESTRICTED_SCRIPT,
    // one per rule), which is what a consumer routes on. The Unicode data version §8.2 requires a refusal to
    // name is a fact about this processor rather than about the problem, so it is stated once per run beside
    // the diagnostics -- ProcessorPolicy -- rather than stamped onto each one.

    /**
     * [TSON-DATA] §8.2's restricted-character and restricted-script rules over a value whose type is an
     * identifier family, under this read's identifier policy and {@code profile}: the per-name rules reach
     * every identifier-typed value, a map key or a field value alike, as they reach every name the stream
     * carries. A refusal is reported at this context's position; the answer is whether there was one, so a
     * caller can leave the value out rather than admit a name the processor declined.
     */
    boolean refusesName(String name, IdentifierProfile profile);

    /**
     * Pulls the next event, a record's field name, under {@code rule} -- the name type of the schema-directed
     * record reading it ([TSON-SCHEMA] §5.2), where {@link #next()} reads a field name as a schemaless record's,
     * an identifier or {@code ATOM_FORM_INVALID}. A name its type admits meets §8.2's per-name rules under the
     * type's profile; one it refuses is reported nothing here, since it can match no declared field and the
     * reader's {@code UNRECOGNIZED_FIELD} says so with the type's reason ({@link FieldNameRule#refusal}). A field
     * name a lookahead pulls is judged when it is read, so it is judged once.
     */
    FieldName nextFieldName(FieldNameRule rule);

    /**
     * What a schema-directed record's field names are judged by: its name type, an identifier family, by name for
     * messages, the reader of its values, the identifier profile §8.2's per-name rules apply under, and the form a
     * name is matched against the declared ones in.
     */
    record FieldNameRule(String typeName, RuntimeAtom<?, ?> type, IdentifierProfile profile, Normalization form) {

        /** The kernel's {@code meta.identifier}, a record's name type where it states none: [TSON-DATA] §7.7's grammar. */
        public static final FieldNameRule DEFAULT_NAME_TYPE = new FieldNameRule(RecordBody.DEFAULT_NAME_TYPE,
                KernelAtoms.forType(IdentifierType.IDENTIFIER).orElseThrow(), IdentifierGrammar.PROFILE,
                Normalization.NFC);

        public FieldNameRule {
            Objects.requireNonNull(typeName, "typeName");
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(profile, "profile");
            Objects.requireNonNull(form, "form");
        }

        /**
         * Why {@code name} is no value of this type, or empty when it is one. The default asks the grammar, which
         * answers without allocating, since it is asked of every field name of an ordinary document.
         */
        public Optional<String> refusal(String name) {
            if (this == DEFAULT_NAME_TYPE) {
                return IdentifierGrammar.validate(name);
            }
            try {
                type.read(name);
                return Optional.empty();
            } catch (AtomTypeException refused) {
                return Optional.of(refused.getMessage());
            }
        }
    }

    /**
     * The identifier policy this read judges names under -- what a reader enumerating a scope asks before it
     * builds one, since skeleton distinctness is the policy's to switch off ({@link
     * IdentifierPolicy#appliesSkeletonDistinctness()}). Never a validity rule.
     */
    IdentifierPolicy identifierPolicy();

    /**
     * Whether this read is of a value inside a <b>schema document</b> -- a constructor's binding record or a value
     * entry's payload, replayed through the readers of a checkpoint of that document by the resolver ({@link
     * #schemaDocument}).
     * There, and only there, a bare name at a record position is a value written by name rather than §5.6's
     * positional fill ([TSON-SCHEMA] §5.6): a schema has a namespace to resolve the name in, and a data document
     * has none. False for every data document, so a data read is unchanged by the rule.
     */
    boolean readsSchemaDocument();

    /**
     * Whether a name at a kind- or reference-typed position here resolves in the document being read rather than
     * in the closure this read's readers were compiled over: a schema document's value, which the resolver reads
     * ({@link #readsSchemaDocument()}), or a value of the kernel's {@code schema} read as data, a resolved form.
     * Such a name is read by its grammar alone, and what it names is judged where that schema links, or at ingest
     * ([TSON-SCHEMA] §4.2, §8.1). False for every data document, whose kinds are judged by membership.
     */
    boolean readsSchemaNames();

    /**
     * Whether this reads a value body in a schema document -- a value entry's payload, a value of an ordinary type,
     * where nothing is closed, so a kind-typed slot holds a bare name -- rather than a construction's binding record,
     * where desugaring may leave an application in a slot for the materialiser to close.
     */
    boolean readsValueBody();

    /**
     * Records {@code reference}, read by name at this context's position ([TSON-SCHEMA] §5.12), with the slot it
     * fills -- the path this context has descended from the value's root -- and that slot's declared type, which
     * the recording reader was built from. Only a schema document's read keeps it, handing it to the sink its
     * factory was given ({@link #schemaDocument}); anywhere else it is dropped, a data document having no namespace
     * to judge it in.
     */
    void heldByName(io.ltr8.tson.schema.meta.TypeRef reference, SlotType type,
                    ValueRef<?> cell);

    /**
     * Records the value of the dependent field this context is at, held as written in a schema document ([TSON-SCHEMA]
     * §5.2), with the slot it fills: {@code sibling} is the field typing it, and {@code named} the type the sibling
     * holds in this instance, a name or a type written in place, null where the read produced none there. {@code
     * written} is the value's events ({@link #asWritten}). Only a schema document's read keeps it, handing it to the
     * sink its factory was given ({@link #schemaDocument}), for the linker to judge against the type the sibling
     * holds, a name read in the reading schema's namespace.
     */
    void heldAsWritten(String field, String sibling, io.ltr8.tson.schema.meta.TypeExpr named,
                       List<TsonEvent> written);

    /**
     * Where a schema document's read hands each reference it produces by name: its slot, the slot's declared type,
     * the name, and the host's {@code ValueRef} cell where the host holds one -- and each dependent field's value it holds
     * as written ({@link #heldAsWritten(HeldValue)}).
     */
    @FunctionalInterface
    interface HeldByName {
        void held(List<String> slot, SlotType type, io.ltr8.tson.schema.meta.TypeRef reference,
                  ValueRef<?> cell);

        /** A dependent field's value the read held as written ({@link TsonReadContext#heldAsWritten}). */
        default void heldAsWritten(HeldValue value) {
        }

        /**
         * The read reached {@code declaration}: a reader began reading a part of the value against the entry it
         * locates ({@link #inRecord}, {@link #underDeclaration}). What a resolution counts as a wait of the entry it
         * is making ready ([TSON-SCHEMA] §3.4.1: a read waits on each type a part of the value is read against).
         */
        default void reached(SchemaLocation declaration) {
        }

        /**
         * The read is about to decide by {@code name}, written as a tag or an annotation's name. A resolution stops
         * the read here ({@code PendingTypeReader.NotReady}) where {@code name} is a declaration of its document the
         * readers do not hold ([TSON-SCHEMA] §3.4.1), and returns otherwise.
         */
        default void typeNamed(String name) {
        }

        /**
         * The read met a value of the family {@code base} whose pins at {@code selectors} no member the readers hold
         * states, {@code samePin} telling whether a pin written for a selector is the value's there. A resolution stops
         * the read where a declaration the readers do not hold may be that member ([TSON-SCHEMA] §3.4.1, §5.2).
         */
        default void pinsUnmatched(String base, Set<String> selectors, BiPredicate<String, String> samePin) {
        }
    }

    /** {@link HeldByName#typeNamed} of a schema document's read; nothing anywhere else. */
    void typeNamed(String name);

    /** {@link HeldByName#pinsUnmatched} of a schema document's read; nothing anywhere else. */
    void pinsUnmatched(String base, Set<String> selectors, BiPredicate<String, String> samePin);

    /**
     * How many problems have been reported through this read so far, counting every scoped copy since they
     * share one cursor. Monotonic, and independent of what the receiver does with them, so a reader can
     * checkpoint around a child read ({@code int before = ctx.reported(); ...; if (ctx.reported() > before)})
     * whether the receiver collects, streams, or throws.
     */
    int reported();

    /**
     * A context over a <em>raw</em> {@link TsonEventSource}, reporting through {@code receiver}. Raw: no
     * document-level framing is assumed or performed, so a caller passing a mid-document or replay source
     * (e.g. a {@code ListEventSource}) gets exactly the events it supplied.
     *
     * <p><b>This is not a whole-document read.</b> Framing -- consuming the leading {@code DocumentStart},
     * and pulling past the root value so a lazy {@link TsonDataStream} actually checks for trailing content
     * -- belongs to whoever owns the document: {@link TsonTreeReader}/{@link TsonObjectReader}, which is what
     * a consumer reads through. Driving a {@link TsonTypeReader} over a raw source here reads one value at
     * the cursor and polices nothing around it.
     *
     * <p><b>The identifier policy is [TSON-DATA] §8.2's default</b> -- {@link IdentifierPolicy#defaults()}, Highly
     * Restrictive over the whole name, which §8.2 says a name's scripts SHOULD be judged at -- so a caller that states no
     * policy still gets every type-ref, annotation and field name checked. The <em>token</em> policy is no
     * part of a context: it is {@link TsonDataStream}'s, applied as an event leaves the stream, so a source
     * that is not one carries none.
     */
    static TsonReadContext of(TsonEventSource events, DiagnosticsReceiver receiver) {
        return of(events, receiver, IdentifierPolicy.defaults());
    }

    /**
     * As above, stating the <b>identifier</b> policy -- [TSON-DATA] §8.2's name-hygiene mechanisms, applied where a
     * type-ref, annotation or field name is delivered rather than to every token. §8.2 makes names and tokens separate
     * surfaces: a value may legitimately be anything, so the token policy defaults to Unrestricted and is {@link
     * TsonDataStream}'s to apply, while a name's scripts SHOULD be judged at Highly Restrictive, which is the default
     * the overload above carries.
     *
     * <p><b>Required rather than nullable.</b> §8.2 requires that a relaxation be a code decision, greppable
     * and attributable rather than ambient, so a caller relaxing the name surface names
     * {@link IdentifierPolicy#none()} -- a fine answer, and the right one for a source whose events did
     * not come from document text; it is just not an answer a caller gives by accident.
     */
    static TsonReadContext of(TsonEventSource events, DiagnosticsReceiver receiver,
                              IdentifierPolicy identifierPolicy) {
        Objects.requireNonNull(identifierPolicy, "identifierPolicy -- state one, IdentifierPolicy.none() if this"
                + " source's names are not to be checked");
        return DefaultTsonReadContext.of(events, receiver, identifierPolicy);
    }

    /**
     * {@link #of(TsonEventSource, DiagnosticsReceiver, IdentifierPolicy)} with the fail-fast receiver --
     * the first problem throws {@link ReadException}. {@code identifierPolicy} judges names and not tokens;
     * the token policy is the stream's.
     */
    static TsonReadContext throwing(TsonEventSource events, IdentifierPolicy identifierPolicy) {
        return of(events, DiagnosticsReceiver.throwing(), identifierPolicy);
    }

    /**
     * {@link #throwing} for a value inside a schema document, which {@link #readsSchemaDocument()} answers true
     * for -- the resolver's replay of a constructor's binding record or a value entry's payload, and nothing else.
     * Each reference the read produces by name reaches {@code heldByName} with its slot ({@link #heldByName}).
     */
    static TsonReadContext schemaDocument(TsonEventSource events, IdentifierPolicy identifierPolicy,
                                          HeldByName heldByName, boolean valueBody) {
        Objects.requireNonNull(identifierPolicy, "identifierPolicy");
        Objects.requireNonNull(heldByName, "heldByName");
        return DefaultTsonReadContext.ofSchemaDocument(events, DiagnosticsReceiver.throwing(), identifierPolicy,
                heldByName, valueBody);
    }

    /**
     * Runs {@code lookahead} against {@code ctx}'s cursor and then rewinds every event it consumed, so
     * whatever reads next sees a stream nothing has touched.
     *
     * <p><b>Why one event of lookahead is not always enough.</b> {@link #peek()} answers "what is here". A
     * reader that has to <em>dispatch</em> asks something else: {@code data-value = *annotation [type-ref]
     * core-value}, so the type-ref it decides on sits behind a run of annotations that can be any length.
     * Reading the annotations to get past them is not a substitute -- they belong to the value, and the
     * reader that ends up building it would never see them, which is a silent loss rather than a failure.
     * Looking and rewinding lets the dispatcher decide and the delegate still read the whole value, framing
     * included, exactly as it would if nothing had dispatched to it.
     *
     * <p>Consumed events are replayed from a buffer rather than re-lexed, so a lookahead costs what it looked
     * past and never the document. {@link #position()} is deliberately left where the lookahead reached
     * rather than restored: a caller looks ahead in order to say something about what it found, and that is
     * where the saying belongs.
     *
     * <p>A static method taking the context rather than an instance method, so it adds nothing an
     * implementation of this interface has to provide.
     */
    static <T> T lookingAhead(TsonReadContext ctx, java.util.function.Function<TsonReadContext, T> lookahead) {
        return DefaultTsonReadContext.lookingAhead(ctx, lookahead);
    }

    /**
     * The events of the one data-value at {@code ctx}'s cursor, looked ahead at and put back ({@link #lookingAhead}):
     * a value held as written, which something reads again later against a type the read does not know.
     */
    static List<TsonEvent> asWritten(TsonReadContext ctx) {
        return DefaultTsonReadContext.asWritten(ctx);
    }

    /**
     * Consumes the type-ref of the data-value at {@code ctx}'s cursor and nothing else, its annotations left to be
     * read: a tag spent naming a choice's variant that is itself a choice, where the value is read untagged
     * ([TSON-SCHEMA] §5.4). A value with no type-ref is left as it is. Static for the reason {@link #lookingAhead} is.
     */
    static void spendTypeRef(TsonReadContext ctx) {
        DefaultTsonReadContext.spendTypeRef(ctx);
    }

    /**
     * Skips the data value at {@code ctx}'s cursor -- a record field's --
     * holding no name in it to a name rule: the value of a field its record does not declare, which is reported
     * once, at the field, and read no further. No type governs it, so judging its names by the schemaless rule
     * would hand down verdicts its producer's schema might not share, beside the one problem that is real; the
     * JSON reader skips the same member the same way. Its syntax is still read, since skipping it is parsing it.
     * Static for the reason {@link #lookingAhead} is.
     */
    static void skipUnjudged(TsonReadContext ctx) {
        DefaultTsonReadContext.skipUnjudged(ctx);
    }
}
