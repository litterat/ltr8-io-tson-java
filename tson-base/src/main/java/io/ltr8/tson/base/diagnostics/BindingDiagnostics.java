package io.ltr8.tson.base.diagnostics;

import io.ltr8.tson.base.Diagnostic;

import java.util.List;
import java.util.stream.Collectors;

/**
 * What a bound class's refusal says -- its constructor, its bridge, or a collection's {@code put} throwing for
 * the values a read hands it -- and a binding refused before any read, stated once, for both encodings. A compact
 * constructor's own check is the common case; a collection that refuses {@code null} meeting a void value is another.
 *
 * <p><b>The code follows the contract the document is read against.</b> Under a schema the schema is the
 * contract, so a value it admits and the class refuses is the binding disagreeing with the schema:
 * {@code BIND_MISMATCH}, which is no verdict on the document. With no schema the class is the contract, and its
 * refusal is the document not fitting it: {@code TYPE_MISMATCH}, a verdict.
 */
public final class BindingDiagnostics {

    private BindingDiagnostics() {
    }

    /** What the class was handed: the noun a message names it by, and the one {@code expected} names it by. */
    public enum Handed {
        VALUE("the value", "a value"),
        ELEMENTS("the elements", "elements"),
        ENTRIES("the entries", "entries"),
        POSITIONS("the positions", "positions");

        private final String read;
        private final String accepted;

        Handed(String read, String accepted) {
            this.read = read;
            this.accepted = accepted;
        }
    }

    /** {@code type} refused what a schema-directed read handed it: the class and the schema disagree. */
    public static Refusal rejectedUnderSchema(Class<?> type, Handed handed, Throwable cause) {
        return new Refusal(Diagnostic.Code.BIND_MISMATCH,
                "%s rejected %s the schema admits: %s -- the bound class and the schema do not agree"
                        .formatted(type.getSimpleName(), handed.read, cause),
                handed.accepted + " " + type.getSimpleName() + " accepts", String.valueOf(cause.getMessage()));
    }

    /**
     * A bind refusal's words, raised when the reader is built: {@code variants} of {@code choice}, which types a key
     * or a set's element, each read to {@code held}, so the class at {@code where} holds two values differing only in
     * their variant as one, where the schema counts them as two ([TSON-SCHEMA] §7.5).
     *
     * @param what    the position, as a message names it -- {@code field 'm''s key}
     * @param where   the class's position -- {@code Map's key}
     * @param counted what the position holds, plural -- {@code keys}
     */
    public static String variantsShareAClass(String what, String where, String choice, List<String> variants,
                                             Class<?> held, String counted) {
        String named = variants.stream().map(variant -> "'" + variant + "'").collect(Collectors.joining(", "));
        int last = named.lastIndexOf(", ");
        return "%s is typed by the choice '%s', whose variants %s each read to %s, so %s holds two %s that differ in "
                .formatted(what, choice, named.substring(0, last) + " and " + named.substring(last + 2),
                        held.getName(), where, counted)
                + "their variant alone as one -- declare it a sealed interface or an @Union over a class of each "
                + "variant's own, which a record variant binds; an atom variant reads to its family's value whatever "
                + "its binding, so where two atom variants share a class no bound class keeps them apart, and only a "
                + "tree read does";
    }

    /** {@code type} refused what a read directed by the class alone handed it: the document does not fit it. */
    public static Refusal rejectedByClass(Class<?> type, Handed handed, Throwable cause) {
        return new Refusal(Diagnostic.Code.TYPE_MISMATCH,
                "%s rejected %s read for it: %s".formatted(type.getSimpleName(), handed.read, cause),
                handed.accepted + " " + type.getSimpleName() + " accepts", String.valueOf(cause.getMessage()));
    }
}
