package io.ltr8.tson.internet;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;

import io.ltr8.http.MediaType;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Host;
import io.ltr8.internet.Iri;
import io.ltr8.internet.HostName;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.WrittenAtom;
import io.ltr8.tson.internet.schema.Cidr4Type;
import io.ltr8.tson.internet.schema.Cidr6Type;
import io.ltr8.tson.internet.schema.EmailType;
import io.ltr8.tson.internet.schema.HostType;
import io.ltr8.tson.internet.schema.HostnameType;
import io.ltr8.tson.internet.schema.IriType;
import io.ltr8.tson.internet.schema.Ipv4Type;
import io.ltr8.tson.internet.schema.Ipv6Type;
import io.ltr8.tson.internet.schema.MacType;
import io.ltr8.tson.internet.schema.MediaTypeType;
import io.ltr8.tson.internet.schema.UriType;
import io.ltr8.tson.internet.schema.UuidType;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.URI;
import java.util.UUID;

/** net.tn, the network library: its identity, its content-hash digest, and the library it states. */
public final class TsonInternet {

    /** net.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/net.tn";

    /**
     * net.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2), which
     * the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "4355a484d5a3fb107f2a020f916d56cb62b7ece8930ada7bab04c004b48bc230";

    /** net.tn's twelve families and their instances, over its packaged text. */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonInternet.class, "/net.tn")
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
            .writes(URI.class, new WrittenAtom(TsonInternet::uriTypeRef, IriParser.REFERENCE_AS_JAVA_URI))
            .reads(Iri.class, STRING, IriParser.REFERENCE)
            .writes(Iri.class, new WrittenAtom(TsonInternet::iriTypeRef, IriParser.REFERENCE))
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

    private TsonInternet() {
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
