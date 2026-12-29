package io.ltr8.tson.binary;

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
    public static final String SHA256 = "9f0ff753a0290b6d7a05782ba810425c596670044d153a2acd30af60197bf7d3";

    /** binary.tn's one family and its instance, over its packaged text. */
    public static final TsonLibrary LIBRARY = builder().build();

    private TsonBinary() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        return TsonLibrary.of(ID, SHA256, TsonBinary.class, "/binary.tn")
                .binds(BytesType.class)
                .scalar(byte[].class)
                // A byte[] carries Java's identity equality, so without this no two decoded binary values are equal: a set
                // admits every duplicate and a FIXED field rejects the one value it exists to accept. ByteBuffer.wrap is a
                // view, not a copy, adding the value equality and hash the array does not have; nothing mutates a decoded
                // value, so sharing is safe.
                .identity(byte[].class, ByteBuffer::wrap)
                .constructor(BytesTypeConstructor.builder())
                .instance("bytes", BytesType.UNCONSTRAINED);
    }
}
