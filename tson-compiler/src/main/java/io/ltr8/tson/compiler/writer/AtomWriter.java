package io.ltr8.tson.compiler.writer;

import io.ltr8.tson.compiler.TsonDataEmitter;

import io.ltr8.bind.DataBindException;
import io.ltr8.number.NumberForms;
import io.ltr8.tson.encoding.atom.AtomWrites;
import io.ltr8.tson.schema.meta.Token;

/**
 * The write-side counterpart to {@code AtomBinder}: <b>framing a value that carries no type-ref of its
 * own</b>. Mostly that is §4's default resolution -- boolean/number/string/null -- where the framing follows
 * from the host type, since that is all such a value has to go on. Any other value is its named atom's to write
 * ({@link AtomWrites}). A {@code Double} or {@code Float} is written with no type-ref, its NaN and infinities
 * included: §4.3's default number resolution reads §7.6's {@code special-value} form, which is not the vocabulary's
 * alone as {@code hex-float}, {@code rational} and {@code complex} are.
 */
public final class AtomWriter {

    private AtomWriter() {
    }

    /**
     * Whether {@code value} is written bare by {@link #writeDefaultAtom}, never asking the vocabulary: a boolean, a
     * number, a string or a character is what an untagged token resolves to ([TSON-DATA] §4), so it reads back with
     * no tag, and a {@link Token} carries the form it was written in.
     */
    static boolean bare(Object value) {
        return value instanceof Boolean || value instanceof Number || value instanceof String
                || value instanceof Character || value instanceof Token;
    }

    /**
     * Writes {@code value}, which is not {@link #bare}, as {@code write} says: tagged with {@code tag} where it is not
     * null and with the atom's name otherwise, untagged where the atom has none, and quoted.
     *
     * @throws DataBindException where the vocabulary refuses the class
     */
    static void writeNamed(AtomWrites.Write write, Object value, String tag, TsonDataEmitter out)
            throws DataBindException {
        if (write.none()) {
            writeDefaultAtom(value, out);
            return;
        }
        String text = write.text(value);
        String typeRef = tag != null ? tag : write.tag();
        if (typeRef != null) {
            out.typeRef(typeRef);
        }
        out.quotedString(text);
    }

    public static void writeDefaultAtom(Object value, TsonDataEmitter writer) throws DataBindException {
        switch (value) {
            case Boolean b -> writer.booleanValue(b);
            case Double d -> writer.unquotedToken(NumberForms.floatToken(d));
            case Float f -> writer.unquotedToken(NumberForms.floatToken(f));
            case Number n -> writer.unquotedToken(n.toString());
            case String s -> writer.quotedString(s);
            case Character c -> writer.quotedString(c.toString());
            // The one value that knows its own framing rather than having it inferred: a Token records the
            // form it was written in, which a default or pin keeps as §8's resolved form carries it. Every
            // other case here reads its framing off the host type because it has nothing better.
            case Token t -> {
                switch (t.form()) {
                    case UNQUOTED -> writer.unquotedToken(t.text());
                    case SINGLE_LINE_QUOTED -> writer.quotedString(t.text());
                    case MULTI_LINE_QUOTED -> writer.multiLineString(t.text());
                }
            }
            default -> throw new DataBindException("don't know how to write a value of type " + value.getClass());
        }
    }
}
