package io.ltr8.tson.binary;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;

import io.ltr8.tson.binary.schema.BytesType;
import io.ltr8.tson.schema.TsonLibrary;
import java.nio.ByteBuffer;

/** binary.tn, the binary library: its identity, its content-hash digest, and the library it states. */
public final class TsonBinary {

    /** binary.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/binary.tn";

    /**
     * binary.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2), which
     * the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "0a2147c0a780da5ebd7b8715cd0deee1079851d1fafd56c3d32d46a4df95a72f";

    /** binary.tn's one family and its instance, over its packaged text. */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonBinary.class, "/binary.tn")
            // The alphabet rides the body's own encoding selector, like every other facet.
            .family(BytesType.class, BytesParser::new)
            // One name over one value space: a schemaless document has no type to carry the encoding selector,
            // and [TSON-DATA] §5.3 fixes base64 rather than offering a name per alphabet.
            .atom(BytesParser.TYPENAME, byte[].class, STRING, BytesParser.BASE64)
            // A byte[] carries Java's identity equality, so without this no two decoded binary values are equal: a
            // set admits every duplicate and a FIXED field rejects the one value it exists to accept. ByteBuffer.wrap
            // is a view, not a copy, adding the value equality and hash the array does not have; nothing mutates a
            // decoded value, so sharing is safe.
            .identity(byte[].class, ByteBuffer::wrap)
            .build();

    private TsonBinary() {
    }
}
