package io.ltr8.tson.atom;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.NUMBER;
import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;
import static io.ltr8.tson.schema.atom.AtomLibrary.Content.TYPED;

import io.ltr8.internet.Iri;
import io.ltr8.tson.atom.parser.BooleanParser;
import io.ltr8.tson.atom.parser.BytesParser;
import io.ltr8.tson.atom.parser.IdentifierParser;
import io.ltr8.tson.atom.parser.IntegerParser;
import io.ltr8.tson.atom.parser.IriParser;
import io.ltr8.tson.atom.parser.RegexParser;
import io.ltr8.tson.atom.parser.TextParser;
import io.ltr8.tson.atom.parser.UriParser;
import io.ltr8.tson.atom.parser.TypeRefParser;
import io.ltr8.tson.atom.parser.ValueRefParser;
import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.WrittenAtom;
import io.ltr8.tson.schema.binary.BytesType;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.net.IriType;
import io.ltr8.tson.schema.numeric.IntegerType;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Unicode;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;

/** The kernel's atoms, {@code meta.tn}'s. */
final class KernelAtoms {

    static final TsonLibrary LIBRARY = TsonLibrary.of(TsonBundledSchemas.META_ID, TsonBundledSchemas.META_SHA256,
                () -> TsonBundledSchemas.fetch(TsonBundledSchemas.META_ID))
            .family(IntegerType.class, IntegerParser::new, AtomFamily.Form.NUMBER, body -> true)
            .family(TextType.class, TextParser::new)
            .family(IdentifierType.class, IdentifierParser::new)
            .family(RegexType.class, RegexParser::new)
            .family(IriType.class, IriParser::new)
            // The alphabet rides the body's own encoding selector, like every other facet.
            .family(BytesType.class, BytesParser::new)
            // A reference that names types judges membership in the closure its members were computed over, the
            // reading document's ([TSON-SCHEMA] §4.2); one that names values reads its qualified name and judges
            // what it reaches in that closure, as the linker judges a value body's names (§5.12).
            .family(RefBody.class, body -> body.namesTypes() ? new TypeRefParser(body) : new ValueRefParser(body))

            .name(BooleanParser.TYPENAME, BooleanParser.INSTANCE)
            .reads(boolean.class, TYPED, BooleanParser.INSTANCE)
            .reads(Boolean.class, TYPED, BooleanParser.INSTANCE)

            // No write: String is what a writer emits bare, so an entry would annotate every string with !text,
            // where [TSON-DATA] §5.5's annotation exists to assert the string case where it is in doubt. And
            // String, which mac, email and regex read to as well, answers text alone: a String component nearly
            // always means a string, and a consumer who wants a MAC checked says so with a schema, which answers
            // the question for every reader of the document where a second channel on the component would
            // answer it only for a reader that had been told.
            .name(TextParser.TYPENAME, TextParser.UNCONSTRAINED)
            .reads(String.class, TYPED, TextParser.UNCONSTRAINED)
            // [TSON-DATA] §2.6 makes NFC the minimum a processor relates, and the lexer leaves a quoted string as
            // written: a quoted decomposed "café" and an unquoted café are one value.
            .identity(String.class, Unicode::nfc)

            .reads(BigInteger.class, NUMBER, IntegerParser.UNCONSTRAINED)

            // One name over one value space: a schemaless document has no type to carry the encoding selector,
            // and [TSON-DATA] §5.3 fixes base64 rather than offering a name per alphabet.
            .atom(BytesParser.TYPENAME, byte[].class, STRING, BytesParser.BASE64)
            // A byte[] carries Java's identity equality, so without this no two decoded binary values are equal: a
            // set admits every duplicate and a FIXED field rejects the one value it exists to accept. ByteBuffer.wrap
            // is a view, not a copy, adding the value equality and hash the array does not have; nothing mutates a
            // decoded value, so sharing is safe.
            .identity(byte[].class, ByteBuffer::wrap)

            .name(IriParser.TYPENAME, IriParser.UNCONSTRAINED)
            .name(IriParser.REFERENCE_TYPENAME, IriParser.REFERENCE)
            // A URI reads as iri_reference, the widest of the four atoms the class holds: every URI, URI-reference
            // and IRI is an IRI-reference, so the class alone names no narrower contract.
            .reads(URI.class, STRING, IriParser.REFERENCE_AS_JAVA_URI)
            .writes(URI.class, new WrittenAtom(KernelAtoms::uriTypeRef, IriParser.REFERENCE_AS_JAVA_URI))
            .reads(Iri.class, STRING, IriParser.REFERENCE)
            .writes(Iri.class, new WrittenAtom(KernelAtoms::iriTypeRef, IriParser.REFERENCE))
            .build();

    private KernelAtoms() {
    }

    private static String uriTypeRef(Object value) {
        URI uri = (URI) value;
        return typeRef(uri.toString(), uri.isAbsolute());
    }

    private static String iriTypeRef(Object value) {
        Iri iri = (Iri) value;
        return typeRef(iri.text(), !iri.isRelative());
    }

    private static String typeRef(String text, boolean absolute) {
        boolean ascii = text.chars().allMatch(c -> c <= 0x7F);
        if (ascii) {
            return absolute ? UriParser.TYPENAME : UriParser.REFERENCE_TYPENAME;
        }
        return absolute ? IriParser.TYPENAME : IriParser.REFERENCE_TYPENAME;
    }
}
