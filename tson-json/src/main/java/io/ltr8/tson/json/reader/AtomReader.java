package io.ltr8.tson.json.reader;

import io.ltr8.tson.encoding.atom.AtomReads;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomRefusal;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.tson.json.JsonReadContext;
import io.ltr8.tson.json.JsonSchemaLocation;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.json.atom.JsonAtoms;
import io.ltr8.tson.json.stream.JsonEvent;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.meta.Top;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.Optional;

/**
 * Reads one atom-typed position: [TSON-JSON] §5, which is one rule and a per-family table of admitted JSON
 * kinds. The kind is checked against the position's atom, its content handed to that atom, and a refusal reported
 * with the code the shared vocabulary picked. The kind never chooses the atom; the position did.
 *
 * <p><b>The split of labour is §5.1's and is the whole of the design.</b> This encoding adds no atom grammar:
 * a string's content faces the same parser, the same acceptance set and the same error split as the
 * equivalent TSON token, so the two encodings cannot disagree about whether {@code "2026-07-01"} is a
 * {@code date}. What is this encoding's own is {@link AtomForm} -- which of JSON's kinds reach the parser
 * -- and nothing else.
 *
 * <p><b>Contract rejection and constraint violation stay apart</b>, and neither is decided here: {@link
 * AtomRefusal} maps the vocabulary's own exception to {@code ATOM_FORM_INVALID} or {@code
 * ATOM_CONSTRAINT_VIOLATION}, which is §5.1's split ("contract rejection is a resolver error; constraint
 * violation after parsing is a validation error") applied by the same code that applies it for TSON text.
 */
final class AtomReader<T> implements JsonTypeReader<T> {

    /**
     * Every atom constructor but {@code void_type}. The atom is the position's own ({@link AtomReads#atomOf}), which
     * the TSON reader asks too, so there is never a second opinion about which atom reads which body.
     */
    static final ValueReaderFactory ATOM = AtomReader::of;

    /** {@code void_type}: the void sentinel and nothing else, read as [TSON-JSON] §5.7 states for JSON. */
    static final ValueReaderFactory VOID = (name, definition, context) ->
            new VoidReader(name, context.locationOf(name));

    private final String name;

    /** The atom of the position, whose natural value a read with no target produces. */
    private final RuntimeAtom<?, ?> atom;

    /** The read of {@link #atom} as the target a bound position declares, {@code (CharSequence)Object}, or null. */
    private final MethodHandle bound;

    private final AtomForm form;
    private final JsonSchemaLocation schemaLocation;

    /**
     * The profile of an identifier family, whose values are names ([TSON-DATA] §8.2), or {@code null} for every
     * other atom. A name the identifier policy refuses is reported and read as nothing.
     */
    private final IdentifierProfile names;

    /**
     * Whether this reads a reference ({@code meta.ref<T>}, a kind or a value by name), whose value is the {@code
     * TypeRef} or the {@code ValueRef} itself: a component holding one is bound to it directly ({@link
     * #readsAReference}).
     */
    private final boolean reference;

    /** Whether {@link #bound} reads a class other than the atom's natural type, which compares as the atom does not. */
    private final boolean another;

    /**
     * Whether a read hands back the value beside its identity ({@link ValueIdentity.Identified}): a position judging
     * identity that binds {@link #another} class, whose value cannot say what the schema's type compares it as.
     */
    private final boolean identifies;

    private AtomReader(String name, RuntimeAtom<?, ?> atom, MethodHandle bound,
                       JsonSchemaLocation schemaLocation, IdentifierProfile names, boolean reference,
                       boolean another, boolean identifies) {
        this.name = name;
        this.atom = atom;
        this.bound = bound;
        this.another = another;
        this.identifies = identifies;
        this.form = AtomForm.of(atom);
        this.schemaLocation = schemaLocation;
        this.names = names;
        this.reference = reference;
    }

    /**
     * Whether this reads a reference. A reference's value finds what it names ({@code TypeRef.referent}, and a {@code
     * ValueRef} the value delivered), which a bridge over its text would drop, so a component holding a {@code TypeRef} or
     * a {@code ValueRef} binds the family's own production rather than a bridge from its name.
     */
    boolean readsAReference() {
        return reference;
    }

    private static JsonTypeReader<?> of(String name, Top definition, ValueReaderContext context) {
        IdentifierProfile names = definition instanceof IdentifierType identifier ? identifier.profile() : null;
        return new AtomReader<>(name, atomOf(name, definition, context.linked()), null, context.locationOf(name),
                names, definition instanceof RefBody, false, false);
    }

    /**
     * {@link AtomReads#atomOf}, which every position this encoding reads as an atom has.
     *
     * @throws IllegalStateException where no constructor of the vocabulary builds {@code definition}
     */
    static RuntimeAtom<?, ?> atomOf(String name, Top definition, TsonSchema linked) {
        return AtomReads.atomOf(name, definition, linked).orElseThrow(() -> new IllegalStateException(
                "'" + name + "' is registered as an atom but no constructor of the vocabulary builds it: "
                        + definition));
    }

    /**
     * The atom {@code reader} reads through, past a tree's node and a bridge, or null where it reads none: a
     * structure.
     */
    static RuntimeAtom<?, ?> atomAt(JsonTypeReader<?> reader) {
        return switch (reader) {
            case AtomReader<?> position -> position.atom;
            case TreeAtomReader node -> atomAt(node.delegate());
            case BridgedReader bridged -> atomAt(bridged.wire());
            case null, default -> null;
        };
    }

    /**
     * This position reading into {@code target} -- the same atom, form and diagnostics, with the atom's read bound
     * to what a component holds ({@link AtomReads#bound}).
     *
     * @throws AtomBindException where the atom reads nothing that reaches that class, a disagreement between a schema
     *         and a bound class found before any document
     *
     * <p><b>HELD, awaiting the owner: a number-carried atom into a {@code String}.</b> Every atom binds a {@code
     * String} as the text given, and a JSON number's text is its literal where the text encoding's is the token's own
     * spelling ({@code 0x50}, {@code 1_000}), so one value would bind two host values, which [TSON-JSON] §1.5's
     * equivalence rule refuses. The position refuses the target.
     */
    AtomReader<?> boundTo(Class<?> target) throws AtomBindException {
        if (target == String.class && (form == AtomForm.NUMBER || form == AtomForm.NUMBER_OR_STRING)) {
            throw new AtomBindException("a number-carried atom binds no String");
        }
        boolean another = !MethodType.methodType(target).wrap().returnType()
                .isAssignableFrom(MethodType.methodType(atom.naturalType()).wrap().returnType());
        return new AtomReader<>(name, atom, AtomReads.bound(atom, target), schemaLocation, names, reference, another,
                false);
    }

    /**
     * {@code reader} as a position that judges identity reads it ([TSON-SCHEMA] §7.5, [TSON-DATA] §2.6): an atom bound
     * to another class than its natural type hands back each value beside the identity the atom's natural read of the
     * same content has, so the schema's type, not the bound class, says which two values are one. Every other reader
     * is returned as it is, and its values compare as {@link ValueIdentity#of} says.
     */
    static JsonTypeReader<?> identifying(JsonTypeReader<?> reader) {
        return reader instanceof AtomReader<?> atom && atom.another
                ? new AtomReader<>(atom.name, atom.atom, atom.bound, atom.schemaLocation, atom.names, atom.reference,
                        true, true)
                : reader;
    }

    @Override
    @SuppressWarnings("unchecked") // what the atom, or its read bound to the target, produces is this reader's T
    public T read(JsonReadContext ctx) {
        ctx = ctx.underDeclaration(schemaLocation);
        JsonEvent event = ctx.next();
        String content = form.contentOf(event);
        if (content == null) {
            // §5: a JSON value of the wrong kind at an atom position is a validation error -- and JSON null
            // is one of them here, §7 having already spent it as the void sentinel, which no REQUIRED
            // position admits. That is the same verdict TSON text gives `_` in the same position.
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "'%s' takes %s, and this is %s"
                    .formatted(name, form.describe(), JsonAtoms.describe(event)),
                    form.describe(), JsonAtoms.describe(event));
            EventSkip.value(ctx, event);
            return null;
        }
        try {
            T value = (T) (bound == null ? atom.read(content) : AtomReads.read(bound, content));
            // Hygiene judges the name the value is, in its type's normalization form, not the spelling.
            String named = switch (value) {
                case String name -> name;
                case io.ltr8.tson.schema.meta.TypeRef reference -> reference.text();
                case io.ltr8.tson.schema.meta.ValueRef<?> reference -> reference.name();
                default -> content;
            };
            if (names != null && NameHygiene.refusesValue(ctx, named, names)) {
                return null;
            }
            // The one second read: the atom's own value, which the bound one cannot stand in for.
            return identifies ? (T) new ValueIdentity.Identified(value, atom.identity(atom.read(content))) : value;
        } catch (UnsupportedOperationException gap) {
            // A value this library cannot judge yet, such as a type named by a qualified name (`geo.address<T>`).
            ctx.report(Diagnostic.Code.NOT_IMPLEMENTED, gap.getMessage(), "a value this library can judge", content);
            return null;
        } catch (LimitExceededException limit) {
            // The atom's library refused the text for its length, which the atom cannot place.
            throw limit.at(event.position());
        } catch (AtomTypeException e) {
            AtomRefusal refusal = AtomRefusal.of(e, content, Object.class).named(name);
            ctx.report(refusal.code(), refusal.message(), refusal.expected(), refusal.actual());
            return null;
        }
    }
}
