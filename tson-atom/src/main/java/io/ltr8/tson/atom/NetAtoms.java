package io.ltr8.tson.atom;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;

import io.ltr8.http.MediaType;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Host;
import io.ltr8.internet.Iri;
import io.ltr8.internet.HostName;
import io.ltr8.tson.atom.parser.Cidr4Parser;
import io.ltr8.tson.atom.parser.Cidr6Parser;
import io.ltr8.tson.atom.parser.EmailParser;
import io.ltr8.tson.atom.parser.HostParser;
import io.ltr8.tson.atom.parser.HostnameParser;
import io.ltr8.tson.atom.parser.IriParser;
import io.ltr8.tson.atom.parser.Ipv4Parser;
import io.ltr8.tson.atom.parser.Ipv6Parser;
import io.ltr8.tson.atom.parser.MacParser;
import io.ltr8.tson.atom.parser.MediaTypeParser;
import io.ltr8.tson.atom.parser.UriParser;
import io.ltr8.tson.atom.parser.UuidParser;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.WrittenAtom;
import io.ltr8.tson.schema.net.Cidr4Type;
import io.ltr8.tson.schema.net.Cidr6Type;
import io.ltr8.tson.schema.net.EmailType;
import io.ltr8.tson.schema.net.HostType;
import io.ltr8.tson.schema.net.HostnameType;
import io.ltr8.tson.schema.net.IriType;
import io.ltr8.tson.schema.net.Ipv4Type;
import io.ltr8.tson.schema.net.Ipv6Type;
import io.ltr8.tson.schema.net.MacType;
import io.ltr8.tson.schema.net.MediaTypeType;
import io.ltr8.tson.schema.net.UriType;
import io.ltr8.tson.schema.net.UuidType;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.URI;
import java.util.UUID;

/** {@code net.tn}'s atoms. */
final class NetAtoms {

    static final TsonLibrary LIBRARY = TsonLibrary.of(TsonBundledSchemas.NET_ID, TsonBundledSchemas.NET_SHA256,
                () -> TsonBundledSchemas.fetch(TsonBundledSchemas.NET_ID))
            .family(UriType.class, UriParser::new)
            .family(IriType.class, IriParser::new)
            .family(UuidType.class, UuidParser::new)
            .family(EmailType.class, EmailParser::new)
            .family(MacType.class, MacParser::new)
            .family(Ipv4Type.class, Ipv4Parser::of)
            .family(Ipv6Type.class, Ipv6Parser::of)
            .family(Cidr4Type.class, Cidr4Parser::new)
            .family(Cidr6Type.class, Cidr6Parser::new)
            .family(HostnameType.class, HostnameParser::new)
            .family(HostType.class, HostParser::new)
            .family(MediaTypeType.class, MediaTypeParser::new)

            .atom(UuidParser.TYPENAME, UUID.class, STRING, UuidParser.UNCONSTRAINED)
            .name(UriParser.TYPENAME, UriParser.UNCONSTRAINED)
            .name(UriParser.REFERENCE_TYPENAME, UriParser.REFERENCE)
            .name(IriParser.TYPENAME, IriParser.UNCONSTRAINED)
            .name(IriParser.REFERENCE_TYPENAME, IriParser.REFERENCE)
            // A URI reads as iri_reference, the widest of the four atoms the class holds: every URI, URI-reference
            // and IRI is an IRI-reference, so the class alone names no narrower contract.
            .reads(URI.class, STRING, IriParser.REFERENCE_AS_JAVA_URI)
            .writes(URI.class, new WrittenAtom(NetAtoms::uriTypeRef, IriParser.REFERENCE_AS_JAVA_URI))
            .reads(Iri.class, STRING, IriParser.REFERENCE)
            .writes(Iri.class, new WrittenAtom(NetAtoms::iriTypeRef, IriParser.REFERENCE))
            .name(MacParser.TYPENAME, MacParser.UNCONSTRAINED)
            .name(EmailParser.TYPENAME, EmailParser.UNCONSTRAINED)
            .atom(Ipv4Parser.TYPENAME, Inet4Address.class, STRING, Ipv4Parser.UNCONSTRAINED)
            .atom(Ipv6Parser.TYPENAME, Inet6Address.class, STRING, Ipv6Parser.UNCONSTRAINED)
            // Nothing recommends cidr4 over cidr6, so each has a host type of its own, as the address families do;
            // a component naming the sealed CidrNetwork supertype is ambiguous, and binds as the union it is.
            .name(Cidr4Parser.TYPENAME, Cidr4Parser.UNCONSTRAINED)
            .reads(CidrInet4Network.class, STRING, Cidr4Parser.UNCONSTRAINED)
            .name(Cidr6Parser.TYPENAME, Cidr6Parser.UNCONSTRAINED)
            .reads(CidrInet6Network.class, STRING, Cidr6Parser.UNCONSTRAINED)
            .atom(HostnameParser.TYPENAME, HostName.class, STRING, HostnameParser.UNCONSTRAINED)
            .name(HostParser.TYPENAME, HostParser.UNCONSTRAINED)
            .reads(Host.class, STRING, HostParser.UNCONSTRAINED)
            .writes(Host.Address.class, HostParser.TYPENAME, HostParser.UNCONSTRAINED)
            // Read as the Host it is a case of, so no read states it, and a component of it is still one value.
            .scalar(Host.Address.class)
            .atom(MediaTypeParser.TYPENAME, MediaType.class, STRING, MediaTypeParser.UNCONSTRAINED)
            .build();

    private NetAtoms() {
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
