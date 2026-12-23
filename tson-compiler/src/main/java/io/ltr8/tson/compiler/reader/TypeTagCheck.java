package io.ltr8.tson.compiler.reader;

import io.ltr8.bind.annotation.Typename;
import io.ltr8.bind.DataClass;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.schema.atom.AtomRefusal;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.compiler.stream.*;
import io.ltr8.tson.compiler.stream.VoidEvent;

/**
 * The wire type-ref rules a <b>schemaless</b> read applies, and the one wording each produces -- shared by
 * {@link SchemalessTreeReader} and {@link DataClassObjectReader} so the two report a given problem
 * identically. A schema-driven read never comes here: it resolves a type-ref against its compiled schema.
 *
 * <p>Given {@code !X} on a value being read with no schema in scope:
 *
 * <ol>
 *   <li>{@code X} <b>is</b> a built-in ([TSON-DATA] §5) -- the core-value must be a token ({@link
 *       #notScalar}), and the token must satisfy the atom ({@link #violation}).</li>
 *   <li>{@code X} is not a built-in but <b>names the target</b> the read is binding into ({@link #names}),
 *       on a reader the caller gave host types ({@code withHostTypes()}) -- accepted. Object-binding only; a
 *       tree read has no target to name.</li>
 *   <li>Otherwise the name links to nothing and is {@link #unknown}.</li>
 * </ol>
 *
 * <p><b>Rule 3 is a resolver error</b> ({@code UNKNOWN_TYPE_REF}): a schemaless document has no source of
 * type names but §5's vocabulary, so a name outside it names no type, at every processor ([TSON-DATA] §3.2). A
 * typo like {@code !Uuid} (case-sensitive per §5.1, so not {@code !uuid}) would otherwise disable the
 * validation its author intended and report nothing. {@code TsonDataStream} and {@code TsonDataParser} keep
 * every name they see, which is what lets the readers report one at its position; both schemaless readers
 * report by default, and {@code preservingUnknownTypeRefs()} is the caller's opt-out.
 */
final class TypeTagCheck {

    private TypeTagCheck() {
    }

    /** A type-ref naming neither a built-in type nor anything else this read can link it to. */
    static void unknown(TsonReadContext ctx, String name) {
        ctx.report(Diagnostic.Code.UNKNOWN_TYPE_REF,
                "unknown type '!" + name + "' -- not a built-in type, and no schema is in scope to define it",
                "a built-in type name", "!" + name);
    }

    /**
     * {@link #unknown} where a target class was in hand. With host types on, the name failed to name it, and
     * the diagnostic says what would have; with them off, a name that <em>would</em> have named it says how to
     * ask for that, since the tag is then a type the caller's own classes define.
     */
    static void unknown(TsonReadContext ctx, String name, DataClass target, boolean hostTypes, boolean wouldName) {
        if (hostTypes) {
            ctx.report(Diagnostic.Code.UNKNOWN_TYPE_REF,
                    "unknown type '!" + name + "' -- not a built-in type, and it does not name "
                            + target.typeClass().getName(),
                    "a built-in type name or '!" + preferredName(target) + "'", "!" + name);
        } else if (wouldName) {
            ctx.report(Diagnostic.Code.UNKNOWN_TYPE_REF,
                    "unknown type '!" + name + "' -- not a built-in type, and no schema is in scope to define it; it"
                            + " names " + target.typeClass().getName() + ", which a schemaless bind links a tag to only"
                            + " withHostTypes()",
                    "a built-in type name", "!" + name);
        } else {
            unknown(ctx, name);
        }
    }

    /**
     * A tag choosing a union member that is not a built-in name, on a reader without host types: only the
     * member classes could define it, and they are the schema here only when the caller says so.
     */
    static void unknownUnionMember(TsonReadContext ctx, String name, Class<?> union) {
        ctx.report(Diagnostic.Code.UNKNOWN_TYPE_REF,
                "unknown type '!" + name + "' -- not a built-in type, and no schema is in scope to define it; a"
                        + " schemaless bind chooses a member of " + union.getName() + " by a tag naming it only"
                        + " withHostTypes()",
                "a built-in type name", "!" + name);
    }

    /** A built-in type-ref on a value that isn't a token -- every built-in atom is scalar. */
    static void notScalar(TsonReadContext ctx, String name, TsonEvent core) {
        ctx.report(Diagnostic.Code.TYPE_MISMATCH, "built-in type '!" + name + "' expects a scalar value",
                "a scalar for !" + name, describe(core));
    }

/**
     * A token the built-in atom named by {@code name} rejected -- both {@code AtomTypeException} subtypes land
     * here, and {@link AtomRefusal} is what tells them apart: §8.1 files a contract rejection as a resolver
     * error and a range violation as a validation one. No target is in play at this call -- the check is
     * that the token satisfies the atom the author named, with no class on the other side of it. {@code expected} is the atom's own account of the constraint that failed, not the atom's name: see
     * {@link AtomTypeException} for the vocabulary, and {@link io.ltr8.tson.compiler.reader.AtomTypeReader} for
     * why naming the type there is a loss.
     */
    static void violation(TsonReadContext ctx, String name, AtomTypeException e, String text) {
        AtomRefusal refusal = AtomRefusal.of(e, text, Object.class);
        ctx.report(refusal.code(), refusal.message(), refusal.expected(), refusal.actual());
    }

    /**
     * Whether {@code target} answers to the wire name {@code name} -- its {@link DataClass#typeName} exactly, else its
     * simple class name case-insensitively, so {@code !point} links to a Java {@code Point} without every
     * fixture being annotated. The same match {@code DataClassObjectReader.bindUnion} applies to a union's
     * members, so a member and a directly-bound target are recognized by one rule.
     */
    static boolean names(DataClass target, String name) {
        return names(target.typeName().orElse(null), target.typeClass(), name);
    }

    /**
     * {@link #names(DataClass, String)} for a union's member, whose {@link Typename} is read off the class: describing
     * a member to ask its descriptor joins it to its open unions, so reading a value tagged for one member would
     * change which names another union answers to.
     */
    static boolean names(Class<?> member, String name) {
        return names(declaredName(member), member, name);
    }

    private static boolean names(String declared, Class<?> type, String name) {
        return declared != null ? declared.equals(name) : type.getSimpleName().equalsIgnoreCase(name);
    }

    /**
     * Whether {@code target} <em>declares</em> the wire name -- {@link DataClass#typeName} only, no simple-name
     * fallback. What an <b>atom</b> position uses, where the vocabulary is closed and a lookalike is a typo:
     * {@link #names} would match a UUID-targeted {@code !Uuid} against {@code UUID} and silently disable the
     * very check §5.1's case-sensitivity exists for. A container's wire name is a user-chosen type name, so
     * there the looser match is what a caller means.
     */
    static boolean declares(DataClass target, String name) {
        return declares(target.typeName().orElse(null), name);
    }

    /** {@link #declares(DataClass, String)} for a union's member, read off the class as {@link #names(Class, String)}. */
    static boolean declares(Class<?> member, String name) {
        return declares(declaredName(member), name);
    }

    private static boolean declares(String declared, String name) {
        return declared != null && declared.equals(name);
    }

    private static String declaredName(Class<?> member) {
        Typename typename = member.getAnnotation(Typename.class);
        return typename == null ? null : typename.name();
    }

    /** The name {@link #names} would accept for {@code target}, for a diagnostic's {@code expected}. */
    private static String preferredName(DataClass target) {
        return target.typeName().orElse(target.typeClass().getSimpleName());
    }

    /** A core-value's shape as a word, for a diagnostic's {@code actual} -- shared with {@link AtomTypeReader}. */
    static String describe(TsonEvent core) {
        return switch (core) {
            case RecordStart ignored -> "a record";
            case MapStart ignored -> "a map";
            case ArrayStart ignored -> "an array";
            case EmptyBraceEvent ignored -> "{}";
            case VoidEvent ignored -> "the void sentinel '_'";
            default -> String.valueOf(core);
        };
    }
}
