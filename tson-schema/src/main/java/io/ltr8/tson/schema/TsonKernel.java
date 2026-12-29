package io.ltr8.tson.schema;


import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.atom.constructor.CountTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.EnumTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.IdentifierTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.RefTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.RegexTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.SchemaReferenceTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.TextTypeConstructor;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.SchemaReferenceType;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Unicode;
import java.util.List;

/**
 * meta.tn, the kernel: the library it states, over {@link TsonBundledSchemas}' identity, digest and text. Every list a
 * registry's root is linked from starts with {@link #LIBRARY}.
 */
public final class TsonKernel {

    /** The kernel's families and instances. */
    public static final TsonLibrary LIBRARY = builder().build();

    /** The built-in name of the kernel's unconstrained text. */
    public static final String TEXT = "text";

    /** The built-in name of the kernel's enum of {@code true} and {@code false}. */
    public static final String BOOLEAN = "boolean";

    private TsonKernel() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        return TsonLibrary.of(TsonBundledSchemas.META_ID, TsonBundledSchemas.META_SHA256,
                () -> TsonBundledSchemas.fetch(TsonBundledSchemas.META_ID))
            .binds(CountType.class)
            .constructor(CountTypeConstructor.builder())
            .binds(TextType.class)
            .constructor(TextTypeConstructor.builder())
            .instance(TEXT, TextType.UNCONSTRAINED)
            .binds(IdentifierType.class)
            .constructor(IdentifierTypeConstructor.builder())
            .binds(RegexType.class)
            .constructor(RegexTypeConstructor.builder())
            .binds(SchemaReferenceType.class)
            .constructor(SchemaReferenceTypeConstructor.builder())
            .binds(RefBody.class)
            .constructor(RefTypeConstructor.builder())
            .constructor(EnumTypeConstructor.builder())
            .instance(BOOLEAN, new EnumBody(List.of("true", "false")))

            // [TSON-DATA] §2.6 makes NFC the minimum a processor relates, and the lexer leaves a quoted string as
            // written: a quoted decomposed "café" and an unquoted café are one value.
            .identity(String.class, Unicode::nfc)
            // Every string atom reads a String, and text, email and mac each hold one: text admits them all. A String
            // component nearly always means a string, and a consumer who wants a MAC checked says so with a schema,
            // which answers the question for every reader of the document where a second channel on the component
            // would answer it only for a reader that had been told.
            .defaultFor(String.class, TEXT)

            // No root name, so a value is written untagged: a schemaless reader reads a string, and a position the
            // class or meta.schema_reference types reads the reference.
            .defaultFor(SchemaReference.class, SchemaReferenceType.UNCONSTRAINED)
            .scalar(SchemaReference.class);
    }
}
