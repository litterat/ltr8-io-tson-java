package io.ltr8.tson.internet;

import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Host;
import io.ltr8.internet.HostPort;
import io.ltr8.internet.Iri;
import io.ltr8.internet.HostName;
import io.ltr8.internet.UriTemplate;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.internet.schema.Cidr4Type;
import io.ltr8.tson.internet.schema.Cidr6Type;
import io.ltr8.tson.internet.schema.EmailType;
import io.ltr8.tson.internet.schema.HostPortType;
import io.ltr8.tson.internet.schema.HostType;
import io.ltr8.tson.internet.schema.HostnameType;
import io.ltr8.tson.internet.schema.IriType;
import io.ltr8.tson.internet.schema.Ipv4Type;
import io.ltr8.tson.internet.schema.Ipv6Type;
import io.ltr8.tson.internet.schema.MacType;
import io.ltr8.tson.internet.schema.UriTemplateType;
import io.ltr8.tson.internet.schema.UriType;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.URI;

/** net.tn, the network library: its identity, its content-hash digest, and the library it states. */
public final class TsonInternet {

    /** net.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/net.tn";

    /**
     * net.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2), which
     * the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "3dc8c08475df6809288a3beb0de7275e56d0d5cd2e34d7e208f646d101de5c3f";

    /** net.tn's twelve families and their instances, over its packaged text. */
    public static final TsonLibrary LIBRARY = builder().build();

    private TsonInternet() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        return TsonLibrary.of(ID, SHA256, TsonInternet.class, "/net.tn")
                .binds(UriType.class)
                .binds(IriType.class)
                .binds(EmailType.class)
                .binds(MacType.class)
                .binds(Ipv4Type.class)
                .binds(Ipv6Type.class)
                .binds(Cidr4Type.class)
                .binds(Cidr6Type.class)
                .binds(HostnameType.class)
                .binds(HostType.class)
                .binds(HostPortType.class)
                .binds(UriTemplateType.class)
                .scalar(URI.class)
                .scalar(Iri.class)
                // uri, uri_reference, iri and iri_reference each read and write both classes, and the last admits
                // every value the others do: the class alone names no narrower contract, so it is read and written
                // as iri_reference, whatever one value's text would admit.
                .defaultFor(URI.class, "iri_reference")
                .defaultFor(Iri.class, "iri_reference")
                .scalar(Inet4Address.class)
                .scalar(Inet6Address.class)
                // Nothing recommends cidr4 over cidr6, so each has a host type of its own, as the address families do;
                // a component naming the sealed CidrNetwork supertype is ambiguous, and binds as the union it is.
                .scalar(CidrInet4Network.class)
                .scalar(CidrInet6Network.class)
                .scalar(HostName.class)
                .scalar(Host.class)
                // An address is one kind of the Host the host atom holds, so no atom has it as its natural type.
                .defaultFor(Host.Address.class, "host")
                .scalar(Host.Address.class)
                .scalar(HostPort.class)
                .scalar(UriTemplate.class)
                .constructor(Ipv4TypeConstructor.builder())
                .instance("ipv4", Ipv4Type.UNCONSTRAINED)
                .constructor(Ipv6TypeConstructor.builder())
                .instance("ipv6", Ipv6Type.UNCONSTRAINED)
                .constructor(Cidr4TypeConstructor.builder())
                .instance("cidr4", Cidr4Type.UNCONSTRAINED)
                .constructor(Cidr6TypeConstructor.builder())
                .instance("cidr6", Cidr6Type.UNCONSTRAINED)
                .constructor(MacTypeConstructor.builder())
                .instance("mac", MacType.UNCONSTRAINED)
                .instance("eui64", MacType.EUI_64)
                .constructor(HostTypeConstructor.builder())
                .instance("host", HostType.UNCONSTRAINED)
                .constructor(HostnameTypeConstructor.builder())
                .instance("hostname", HostnameType.UNCONSTRAINED)
                .constructor(EmailTypeConstructor.builder())
                .instance("email", EmailType.UNCONSTRAINED)
                .constructor(UriTypeConstructor.builder())
                .instance("uri", UriType.URI)
                .instance("uri_reference", UriType.REFERENCE)
                .constructor(IriTypeConstructor.builder())
                .instance("iri", IriType.IRI)
                .instance("iri_reference", IriType.REFERENCE)
                .constructor(HostPortTypeConstructor.builder())
                .instance("host_port", HostPortType.UNCONSTRAINED)
                .constructor(UriTemplateTypeConstructor.builder())
                .instance("uri_template", UriTemplateType.UNCONSTRAINED);
    }
}
