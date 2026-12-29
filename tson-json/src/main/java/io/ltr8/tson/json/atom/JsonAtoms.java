package io.ltr8.tson.json.atom;

import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.tson.encoding.atom.AtomReads;
import io.ltr8.tson.encoding.atom.SchemalessAtomReads;
import io.ltr8.tson.schema.atom.AtomLibrary;
import io.ltr8.tson.schema.atom.AtomRefusal;
import io.ltr8.tson.schema.atom.NumberNarrowing;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.json.JsonReadContext;
import io.ltr8.tson.json.stream.JsonEvent;

/**
 * One JSON leaf into one host value, at a {@link DataClassAtom} position.
 *
 * <p>The leaf half of the <em>bind</em> read, where the target class stands in for the schema: {@code
 * DataClassObjectReader} walks structure and hands each leaf here, so no reader that walks structure holds an
 * atom rule. A schema-directed position is {@code reader.AtomReader}'s instead, the schema naming the atom there
 * where the host class names it here; both hand content to the atom ([TSON-JSON] §5.1), so neither holds an atom
 * grammar of its own. {@link #describe} is the one thing the two share: how a JSON event is named in a diagnostic's
 * {@code actual}.
 *
 * <p><b>The target picks the atom; the JSON kind decides only whether the content is admitted.</b> That is
 * [TSON-JSON] §4.1's schema-directed reading with the class standing in for the schema: there is no untyped position
 * in this encoding and no base type resolution under it, so nothing here inspects a value to guess what it "is". The
 * atom is the one {@link io.ltr8.tson.schema.atom.AtomVocabulary#atomReading} names for the class, which the text
 * encoding's bind asks too, so a {@code UUID} component reads alike whichever encoding carried it; then its form
 * says whether a JSON string or a JSON number reaches it. A {@code JsonEvent.NumberValue} at an {@code int}
 * component faces {@code int32}'s own contract; the same event at a {@code BigDecimal} component faces {@code
 * number}'s and keeps every digit; §5.4's approximate families admit a string too, for the special values. A
 * string at a {@code BigInteger} is refused by kind: a class does not overrule the encoding's own kinds.
 *
 * <p><b>Exact or an error, never a silent round</b> (§3.1). The exact tier's own contracts do it: {@code 1.5} at an
 * {@code int} is a float form where §5.3 admits only an integer one, and {@code 2147483648} is outside {@code
 * int32}'s range. {@code float} and {@code double} are the exception and are meant to be: rounding onto the binary
 * grid is the approximate families' own contract (§5.4).
 *
 * <p><b>A bridged atom binds its serial type, then crosses.</b> {@code DataClassAtom.dataClass()} is the type on the
 * wire and {@code typeClass()} the one the class wants, so a bridged component is read as the type its bridge
 * declares and handed to {@code toObject}. That is how {@code ltr8-bind}'s own bridges -- an enum's, a {@code
 * Pattern}'s -- are covered without naming one of them, and why there is no enum rule here.
 */
public final class JsonAtoms {

    private JsonAtoms() {
    }

    /**
     * {@code leaf} at {@code atom}'s type, read by the family {@code atoms} names for it, bridge applied. {@code null}
     * only where the leaf was JSON null.
     */
    public static Object bind(SchemalessAtomReads reads, JsonReadContext ctx, JsonEvent leaf, DataClassAtom atom) {
        Class<?> wire = atom.dataClass();
        Object value = leaf instanceof JsonEvent.NullValue ? null : bindTo(reads, ctx, leaf, wire);
        DataClassBridge bridge = atom.bridge().orElse(null);
        if (bridge == null || value == null) {
            return value;
        }
        try {
            return bridge.toObject().invoke(value);
        } catch (Throwable e) {
            // The bridge's own rule refusing the content -- an enum constant that is not one, a malformed
            // UUID. A constraint on the value, which is what ATOM_CONSTRAINT_VIOLATION names.
            ctx.report(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "'%s' is not a %s: %s"
                    .formatted(text(leaf), atom.typeClass().getSimpleName(), e.getMessage()),
                    "a " + atom.typeClass().getSimpleName(), text(leaf));
            return null;
        }
    }

    /**
     * The three targets answered by kind alone come first: they are the encoding's own rather than any atom's,
     * {@code text} accepting every JSON string (§5.6) and {@code boolean} a JSON boolean. {@code Object} names no
     * atom, so the JSON kind answers for it too.
     */
    private static Object bindTo(SchemalessAtomReads reads, JsonReadContext ctx, JsonEvent leaf, Class<?> target) {
        if (target == boolean.class || target == Boolean.class) {
            return leaf instanceof JsonEvent.BooleanValue bool ? bool.value() : mismatch(ctx, describe(leaf), target);
        }
        if (target == String.class || target == CharSequence.class || target == Object.class) {
            return untyped(ctx, leaf, target);
        }
        if (target == char.class || target == Character.class) {
            return character(ctx, leaf, target);
        }
        SchemalessAtomReads.HostRead host = reads.untagged(target);
        if (host.refusal() != null) {
            ctx.report(Diagnostic.Code.BIND_MISMATCH, "cannot bind to " + target + ": " + host.refusal(),
                    target.getName(), "(unbindable)");
            return null;
        }
        if (host.read() == null) {
            return mismatch(ctx, describe(leaf), target);
        }
        String content = switch (leaf) {
            case JsonEvent.NumberValue number when host.atom().carriage().admits(AtomLibrary.Content.NUMBER) ->
                    number.literal();
            case JsonEvent.StringValue string when host.atom().carriage().admits(AtomLibrary.Content.STRING) ->
                    string.value();
            default -> null;
        };
        return content == null ? mismatch(ctx, describe(leaf), target) : content(ctx, host, content, target);
    }

    /** A position whose target names no atom: the JSON kind is the whole of what it can say. */
    private static Object untyped(JsonReadContext ctx, JsonEvent leaf, Class<?> target) {
        return switch (leaf) {
            case JsonEvent.StringValue string -> string.value();
            case JsonEvent.BooleanValue bool when target == Object.class -> bool.value();
            // Every digit is kept, the promise §5.3 makes.
            case JsonEvent.NumberValue value when target == Object.class -> NumberNarrowing.exact(value.literal());
            default -> mismatch(ctx, describe(leaf), target);
        };
    }

    private static Object character(JsonReadContext ctx, JsonEvent leaf, Class<?> target) {
        if (!(leaf instanceof JsonEvent.StringValue string)) {
            return mismatch(ctx, describe(leaf), target);
        }
        if (string.value().length() != 1) {
            ctx.report(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION,
                    "a char takes a one-character string, not %d".formatted(string.value().length()),
                    "one character", string.value().length() + " characters");
            return null;
        }
        return string.value().charAt(0);
    }

    /**
     * §5.1's contract boundary: the atom reads, and this only carries its refusal across.
     *
     * <p>Which code a refusal carries is {@link AtomRefusal}'s and not this reader's -- §8.1 files a contract
     * rejection and a range violation in different categories, and a copy of that mapping here is how this encoding
     * and the text one come to disagree about the same token.
     */
    private static Object content(JsonReadContext ctx, SchemalessAtomReads.HostRead host, String value,
                                  Class<?> target) {
        try {
            return AtomReads.read(host.read(), value);
        } catch (RuntimeException e) {
            AtomRefusal refusal = AtomRefusal.of(e, value, target);
            ctx.report(refusal.code(), refusal.message(), refusal.expected(), refusal.actual());
            return null;
        }
    }

    /** A JSON kind the position's own type does not admit -- §5's wrong-form validation error. */
    private static Object mismatch(JsonReadContext ctx, String found, Class<?> target) {
        ctx.report(Diagnostic.Code.TYPE_MISMATCH,
                "%s cannot be read into %s".formatted(found, target.getSimpleName()),
                target.getSimpleName(), found);
        return null;
    }

    /** How a leaf names itself in a message. */
    public static String describe(JsonEvent event) {
        return switch (event) {
            case JsonEvent.ObjectStart ignored -> "an object";
            case JsonEvent.ArrayStart ignored -> "an array";
            case JsonEvent.StringValue ignored -> "a string";
            case JsonEvent.NumberValue ignored -> "a number";
            case JsonEvent.BooleanValue ignored -> "a boolean";
            case JsonEvent.NullValue ignored -> "null";
            default -> "the end of a value";
        };
    }

    /** A leaf's own text, for a message that wants to show what arrived. */
    private static String text(JsonEvent event) {
        return switch (event) {
            case JsonEvent.StringValue string -> string.value();
            case JsonEvent.NumberValue number -> number.literal();
            case JsonEvent.BooleanValue bool -> Boolean.toString(bool.value());
            default -> describe(event);
        };
    }
}
