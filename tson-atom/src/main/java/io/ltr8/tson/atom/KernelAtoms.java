package io.ltr8.tson.atom;

import static io.ltr8.tson.atom.AtomLibrary.Content.NUMBER;
import static io.ltr8.tson.atom.AtomLibrary.Content.STRING;
import static io.ltr8.tson.atom.AtomLibrary.Content.TYPED;

import io.ltr8.internet.Iri;
import io.ltr8.tson.atom.parser.BooleanParser;
import io.ltr8.tson.atom.parser.BytesParser;
import io.ltr8.tson.atom.parser.IdentifierParser;
import io.ltr8.tson.atom.parser.IntegerParser;
import io.ltr8.tson.atom.parser.IriParser;
import io.ltr8.tson.atom.parser.RegexParser;
import io.ltr8.tson.atom.parser.TextParser;
import io.ltr8.tson.atom.parser.UriParser;
import io.ltr8.tson.schema.binary.BytesType;
import io.ltr8.tson.schema.net.IriType;
import io.ltr8.tson.schema.numeric.IntegerType;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextType;
import java.math.BigInteger;
import java.net.URI;

/** The kernel's atoms, {@code meta.tn}'s. */
final class KernelAtoms {

    static final AtomLibrary LIBRARY = AtomLibrary.declaredBy("meta.tn")
            .family(IntegerType.class, IntegerParser::new)
            .family(TextType.class, TextParser::new)
            .family(IdentifierType.class, IdentifierParser::new)
            .family(RegexType.class, RegexParser::new)
            .family(IriType.class, IriParser::new)
            // The alphabet rides the body's own encoding selector, like every other facet.
            .family(BytesType.class, BytesParser::new)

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

            .reads(BigInteger.class, NUMBER, IntegerParser.UNCONSTRAINED)

            // One name over one value space: a schemaless document has no type to carry the encoding selector,
            // and [TSON-DATA] §5.3 fixes base64 rather than offering a name per alphabet.
            .atom(BytesParser.TYPENAME, byte[].class, STRING, BytesParser.BASE64)

            .name(IriParser.TYPENAME, IriParser.UNCONSTRAINED)
            .name(IriParser.REFERENCE_TYPENAME, IriParser.REFERENCE)
            // A URI reads as iri_reference, the widest of the four atoms the class holds: every URI, URI-reference
            // and IRI is an IRI-reference, so the class alone names no narrower contract.
            .reads(URI.class, STRING, IriParser.REFERENCE_AS_JAVA_URI)
            .writes(URI.class, new VocabularyAtoms.Entry(KernelAtoms::uriTypeRef, IriParser.REFERENCE_AS_JAVA_URI))
            .reads(Iri.class, STRING, IriParser.REFERENCE)
            .writes(Iri.class, new VocabularyAtoms.Entry(KernelAtoms::iriTypeRef, IriParser.REFERENCE))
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
