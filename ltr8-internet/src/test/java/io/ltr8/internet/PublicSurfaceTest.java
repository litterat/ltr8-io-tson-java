package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The public surface of the package's parsers, readers and caller's functions is exactly the one the project settled,
 * so that nothing is added to it unnoticed; the values and exceptions are pinned by their type names.
 */
class PublicSurfaceTest {

    @Test
    void theOnlyPublicTypesAreTheSettled() throws Exception {
        Path root = Path.of(InternetAddress.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String packageName = InternetAddress.class.getPackageName();
        Path dir = root.resolve(packageName.replace('.', '/'));
        Set<String> exported = new TreeSet<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".class") || name.equals("package-info.class")) {
                    continue;
                }
                String binary = packageName + "." + name.substring(0, name.length() - ".class".length());
                if (accessible(Class.forName(binary))) {
                    exported.add(binary.substring(packageName.length() + 1));
                }
            }
        }
        assertEquals(new TreeSet<>(List.of("CidrConstraintException", "CidrConstraintException$Constraint",
                "CidrInet4Network", "CidrInet4NetworkRefusal", "CidrInet4NetworkValue", "CidrInet6Network",
                "CidrInet6NetworkRefusal", "CidrInet6NetworkValue", "CidrNetwork", "CidrNetworkParser",
                "CidrNetworkParser$Builder", "CidrNetworkReader", "CidrSyntaxException", "CidrSyntaxException$Reason",
                "Host", "Host$Address", "HostName", "HostNameConstraintException",
                "HostNameConstraintException$Constraint", "HostNameParser", "HostNameParser$Builder", "HostNameReader",
                "HostNameRefusal", "HostNameValue", "HostReader", "HostRefusal", "HostSyntaxException",
                "HostSyntaxException$Reason", "HostValue", "Idna", "Idna$Property", "Idna$Violation",
                "Idna$Violation$Rule", "Inet4AddressRefusal", "Inet4AddressValue", "Inet6AddressRefusal",
                "Inet6AddressValue", "InternetAddress", "InternetAddressConstraintException",
                "InternetAddressConstraintException$Constraint", "InternetAddressParser",
                "InternetAddressParser$Builder", "InternetAddressReader", "InternetAddressSyntaxException",
                "InternetAddressSyntaxException$Reason", "Iri", "Iri$Authority", "Iri$Grammar", "Iri$Host",
                "Iri$Host$Kind", "IriConstraintException", "IriConstraintException$Constraint",
                "IriConversionException", "IriReader", "IriReferenceParser", "IriReferenceParser$Builder",
                "IriRefusal", "IriSyntaxException", "IriSyntaxException$Reason", "IriValue",
                "JavaUriConversionException", "MacAddress", "MacAddressReader", "MacAddressRefusal",
                "MacAddressSyntaxException", "MacAddressSyntaxException$Reason", "MacAddressValue", "Mailbox",
                "MailboxParser", "MailboxParser$Builder", "MailboxReader", "MailboxRefusal", "MailboxSyntaxException",
                "MailboxSyntaxException$Reason", "MailboxValue", "HostPort", "HostPortConstraintException",
                "HostPortConstraintException$Constraint", "HostPortParser", "HostPortParser$Builder", "HostPortReader",
                "HostPortRefusal", "HostPortSyntaxException", "HostPortSyntaxException$Reason", "HostPortValue",
                "UriTemplate", "UriTemplate$Value", "UriTemplate$Value$Items", "UriTemplate$Value$Pairs",
                "UriTemplate$Value$Text", "UriTemplateConstraintException", "UriTemplateConstraintException$Constraint",
                "UriTemplateExpansionException", "UriTemplateExpansionException$Reason", "UriTemplateParser",
                "UriTemplateParser$Builder", "UriTemplateSyntaxException", "UriTemplateSyntaxException$Reason")),
                exported);
    }

    @Test
    void theAddressesHaveExactlyTheSettledMembers() {
        assertEquals(Set.of("inet4Address(int)", "inet6Address(long,long)", "ipv4Parser()", "ipv6Parser()",
                "isIpv4(CharSequence)", "isIpv4(CharSequence,int,int)", "isIpv6(CharSequence)",
                "isIpv6(CharSequence,int,int)", "parseIpv4(CharSequence)", "parseIpv4(CharSequence,int,int)",
                "parseIpv6(CharSequence)", "parseIpv6(CharSequence,int,int)", "text(Inet4Address)", "text(Inet6Address)",
                "tryParseIpv4(CharSequence)", "tryParseIpv4(CharSequence,int,int)", "tryParseIpv6(CharSequence)",
                "tryParseIpv6(CharSequence,int,int)", "writeIpv4(int,StringBuilder)", "writeIpv4(int,byte[],int)",
                "writeIpv6(long,long,byte[],int)"), publicMembers(InternetAddress.class));
        assertEquals(Set.of("excluding()", "field IPV4", "field IPV6", "isValid(CharSequence)",
                "isValid(CharSequence,int,int)", "parse(CharSequence)",
                "parse(CharSequence,Inet4AddressValue,Inet4AddressRefusal)",
                "parse(CharSequence,Inet6AddressValue,Inet6AddressRefusal)", "parse(CharSequence,int,int)",
                "parse(CharSequence,int,int,Inet4AddressValue,Inet4AddressRefusal)",
                "parse(CharSequence,int,int,Inet6AddressValue,Inet6AddressRefusal)",
                "parse(byte[],int,int,Inet4AddressValue,Inet4AddressRefusal)",
                "parse(byte[],int,int,Inet6AddressValue,Inet6AddressRefusal)",
                "reader(Inet4AddressValue,Inet4AddressRefusal)", "reader(Inet6AddressValue,Inet6AddressRefusal)",
                "tryParse(CharSequence)", "tryParse(CharSequence,int,int)", "violation(InetAddress)", "within()"),
                publicMembers(InternetAddressParser.class));
        assertEquals(Set.of("parser()", "read(CharSequence)", "read(CharSequence,int,int)", "read(byte[],int,int)"),
                publicMembers(InternetAddressReader.class));
    }

    @Test
    void theNetworksHaveExactlyTheSettledMembers() {
        assertEquals(Set.of("contains(CidrNetwork)", "contains(Inet4Address)", "contains(byte[])", "equals(Object)",
                "familyBits()", "field FAMILY_BITS", "halves()", "hashCode()", "hostBitsAreZero()",
                "isWellFormed(CharSequence)", "isWellFormed(CharSequence,int,int)",
                "new public io.ltr8.internet.CidrInet4Network(byte[],int)", "of(int,int)", "parse(CharSequence)",
                "parse(CharSequence,int,int)", "parser()", "prefix()", "prefixLength()", "text()", "toString()",
                "tryParse(CharSequence)", "tryParse(CharSequence,int,int)", "writeText(int,int,StringBuilder)",
                "writeText(int,int,byte[],int)"), publicMembers(CidrInet4Network.class));
        assertEquals(Set.of("contains(CidrNetwork)", "contains(Inet6Address)", "contains(byte[])", "equals(Object)",
                "familyBits()", "field FAMILY_BITS", "halves()", "hashCode()", "hostBitsAreZero()",
                "isWellFormed(CharSequence)", "isWellFormed(CharSequence,int,int)",
                "new public io.ltr8.internet.CidrInet6Network(byte[],int)", "of(long,long,int)", "parse(CharSequence)",
                "parse(CharSequence,int,int)", "parser()", "prefix()", "prefixLength()", "text()", "toString()",
                "tryParse(CharSequence)", "tryParse(CharSequence,int,int)", "writeText(long,long,int,byte[],int)"),
                publicMembers(CidrInet6Network.class));
        assertEquals(Set.of("excluding()", "field IPV4", "field IPV6", "isValid(CharSequence)",
                "isValid(CharSequence,int,int)", "maxPrefix()", "minPrefix()", "parse(CharSequence)",
                "parse(CharSequence,CidrInet4NetworkValue,CidrInet4NetworkRefusal)",
                "parse(CharSequence,CidrInet6NetworkValue,CidrInet6NetworkRefusal)", "parse(CharSequence,int,int)",
                "parse(CharSequence,int,int,CidrInet4NetworkValue,CidrInet4NetworkRefusal)",
                "parse(CharSequence,int,int,CidrInet6NetworkValue,CidrInet6NetworkRefusal)",
                "parse(byte[],int,int,CidrInet4NetworkValue,CidrInet4NetworkRefusal)",
                "parse(byte[],int,int,CidrInet6NetworkValue,CidrInet6NetworkRefusal)",
                "reader(CidrInet4NetworkValue,CidrInet4NetworkRefusal)",
                "reader(CidrInet6NetworkValue,CidrInet6NetworkRefusal)", "tryParse(CharSequence)",
                "tryParse(CharSequence,int,int)", "violation(CidrNetwork)", "within()"),
                publicMembers(CidrNetworkParser.class));
        assertEquals(Set.of("parser()", "read(CharSequence)", "read(CharSequence,int,int)", "read(byte[],int,int)"),
                publicMembers(CidrNetworkReader.class));
    }

    @Test
    void theEuisHaveExactlyTheSettledMembers() {
        assertEquals(Set.of("eui48Reader(MacAddressValue,MacAddressRefusal)",
                "eui64Reader(MacAddressValue,MacAddressRefusal)", "isEui48(CharSequence)", "isEui48(CharSequence,int,int)",
                "isEui64(CharSequence)", "isEui64(CharSequence,int,int)", "parseEui48(CharSequence)",
                "parseEui48(CharSequence,MacAddressValue,MacAddressRefusal)", "parseEui48(CharSequence,int,int)",
                "parseEui48(CharSequence,int,int,MacAddressValue,MacAddressRefusal)",
                "parseEui48(byte[],int,int,MacAddressValue,MacAddressRefusal)", "parseEui64(CharSequence)",
                "parseEui64(CharSequence,MacAddressValue,MacAddressRefusal)", "parseEui64(CharSequence,int,int)",
                "parseEui64(CharSequence,int,int,MacAddressValue,MacAddressRefusal)",
                "parseEui64(byte[],int,int,MacAddressValue,MacAddressRefusal)", "tryParseEui48(CharSequence)",
                "tryParseEui48(CharSequence,int,int)", "tryParseEui64(CharSequence)", "tryParseEui64(CharSequence,int,int)",
                "writeEui48(long,byte[],int)", "writeEui64(long,byte[],int)"), publicMembers(MacAddress.class));
        assertEquals(Set.of("read(CharSequence)", "read(CharSequence,int,int)", "read(byte[],int,int)"),
                publicMembers(MacAddressReader.class));
    }

    @Test
    void theFunctionsAreAValueOfThePrimitivesAndARefusalOfTwoKinds() {
        for (Class<?> type : List.of(Inet4AddressValue.class, Inet6AddressValue.class, Inet4AddressRefusal.class,
                Inet6AddressRefusal.class, CidrInet4NetworkValue.class, CidrInet6NetworkValue.class,
                CidrInet4NetworkRefusal.class, CidrInet6NetworkRefusal.class, MacAddressValue.class,
                MacAddressRefusal.class)) {
            assertTrue(type.isAnnotationPresent(FunctionalInterface.class), type::toString);
        }
        assertEquals(Set.of("of(int)"), publicMembers(Inet4AddressValue.class));
        assertEquals(Set.of("of(long,long)"), publicMembers(Inet6AddressValue.class));
        assertEquals(Set.of("constraint(CharSequence,int,int,Constraint,int)", "syntax(CharSequence,int,int,Reason,int)",
                "throwing()"), publicMembers(Inet4AddressRefusal.class));
        assertEquals(Set.of("constraint(CharSequence,int,int,Constraint,long,long)",
                "syntax(CharSequence,int,int,Reason,int)", "throwing()"), publicMembers(Inet6AddressRefusal.class));
        assertEquals(Set.of("of(int,int)"), publicMembers(CidrInet4NetworkValue.class));
        assertEquals(Set.of("of(long,long,int)"), publicMembers(CidrInet6NetworkValue.class));
        assertEquals(Set.of("constraint(CharSequence,int,int,Constraint,int,int)",
                "syntax(CharSequence,int,int,Reason,int)", "throwing()"), publicMembers(CidrInet4NetworkRefusal.class));
        assertEquals(Set.of("constraint(CharSequence,int,int,Constraint,long,long,int)",
                "syntax(CharSequence,int,int,Reason,int)", "throwing()"), publicMembers(CidrInet6NetworkRefusal.class));
        assertEquals(Set.of("of(long)"), publicMembers(MacAddressValue.class));
        assertEquals(Set.of("syntax(CharSequence,int,int,int,Reason,int)", "throwing()"),
                publicMembers(MacAddressRefusal.class));
    }

    @Test
    void theNamesHaveExactlyTheSettledMembers() {
        Set<String> parse = Set.of("parse(CharSequence)", "parse(CharSequence,int,int)", "tryParse(CharSequence)",
                "tryParse(CharSequence,int,int)", "isValid(CharSequence)", "isValid(CharSequence,int,int)");
        Set<String> read = Set.of("parser()", "read(CharSequence)", "read(CharSequence,int,int)",
                "read(byte[],int,int)");
        assertEquals(union(parse, Set.of("parser()", "value()", "unicode()", "ascii()", "isIdn()", "text()",
                "equals(Object)", "hashCode()", "toString()")), publicMembers(HostName.class));
        assertEquals(union(parse, Set.of("field ANY", "parse(CharSequence,HostNameValue,HostNameRefusal)",
                "parse(CharSequence,int,int,HostNameValue,HostNameRefusal)",
                "parse(byte[],int,int,HostNameValue,HostNameRefusal)", "reader(HostNameValue,HostNameRefusal)",
                "violation(HostName)", "allowIdn()")), publicMembers(HostNameParser.class));
        assertEquals(read, publicMembers(HostNameReader.class));
        assertEquals(Set.of("text()", "parse(CharSequence)", "tryParse(CharSequence)", "isValid(CharSequence)",
                "parse(CharSequence,HostValue,HostRefusal)", "parse(CharSequence,int,int,HostValue,HostRefusal)",
                "parse(byte[],int,int,HostValue,HostRefusal)", "reader(HostValue,HostRefusal)"),
                publicMembers(Host.class));
        assertEquals(Set.of("read(CharSequence)", "read(CharSequence,int,int)", "read(byte[],int,int)"),
                publicMembers(HostReader.class));
        assertEquals(union(parse, Set.of("field URI_REFERENCE", "field IRI_REFERENCE",
                "parse(CharSequence,IriValue,IriRefusal)", "parse(CharSequence,int,int,IriValue,IriRefusal)",
                "parse(byte[],int,int,IriValue,IriRefusal)", "reader(IriValue,IriRefusal)", "violation(Iri)",
                "grammar()", "schemes()", "allowRelative()", "allowFragment()")),
                publicMembers(IriReferenceParser.class));
        assertEquals(read, publicMembers(IriReader.class));
        assertEquals(union(parse, Set.of("parser()", "value()", "localPart()", "domain()", "toString()",
                "equals(Object)", "hashCode()")), publicMembers(Mailbox.class));
        assertEquals(union(parse, Set.of("field SMTP", "parse(CharSequence,MailboxValue,MailboxRefusal)",
                "parse(CharSequence,int,int,MailboxValue,MailboxRefusal)",
                "parse(byte[],int,int,MailboxValue,MailboxRefusal)", "reader(MailboxValue,MailboxRefusal)",
                "allowDotAtomDomain()", "allowInternationalized()")), publicMembers(MailboxParser.class));
        assertEquals(read, publicMembers(MailboxReader.class));
    }

    @Test
    void theNamesFunctionsAreTheirComponentsAndARefusal() {
        for (Class<?> type : List.of(HostNameValue.class, HostRefusal.class, HostNameRefusal.class, IriValue.class,
                IriRefusal.class, MailboxValue.class, MailboxRefusal.class)) {
            assertTrue(type.isAnnotationPresent(FunctionalInterface.class), type::toString);
        }
        assertEquals(Set.of("of(CharSequence,int,int,boolean)"), publicMembers(HostNameValue.class));
        assertEquals(Set.of("name(CharSequence,int,int,boolean)", "ipv4(int)", "ipv6(long,long)",
                "of(HostNameValue,Inet4AddressValue,Inet6AddressValue)"), publicMembers(HostValue.class));
        assertEquals(Set.of("syntax(CharSequence,int,int,Reason,int)", "throwing()"),
                publicMembers(HostRefusal.class));
        assertEquals(Set.of("constraint(CharSequence,int,int,Constraint)", "throwing()"),
                publicMembers(HostNameRefusal.class));
        assertEquals(Set.of("of(CharSequence,int,int,int,int,int,int,Kind,int,int,int,int)"),
                publicMembers(IriValue.class));
        assertEquals(Set.of("syntax(CharSequence,int,int,Reason,int)", "constraint(CharSequence,int,int,Constraint,int)",
                "throwing(Grammar)"), publicMembers(IriRefusal.class));
        assertEquals(Set.of("of(CharSequence,int,int,int)"), publicMembers(MailboxValue.class));
        assertEquals(Set.of("syntax(CharSequence,int,int,Reason,int)", "throwing()"),
                publicMembers(MailboxRefusal.class));
    }

    @Test
    void theHostPortAndTheUriTemplateHaveExactlyTheSettledMembers() {
        Set<String> parse = Set.of("parse(CharSequence)", "parse(CharSequence,int,int)", "tryParse(CharSequence)",
                "tryParse(CharSequence,int,int)", "isValid(CharSequence)", "isValid(CharSequence,int,int)");
        assertEquals(union(parse, Set.of("parser()", "value()", "of(Host)", "of(Host,int)", "host()", "port()",
                "text()", "equals(Object)", "hashCode()", "toString()",
                "new public io.ltr8.internet.HostPort(io.ltr8.internet.Host,java.util.OptionalInt)")),
                publicMembers(HostPort.class));
        assertEquals(union(parse, Set.of("field ANY", "parse(CharSequence,HostPortValue,HostPortRefusal)",
                "parse(CharSequence,int,int,HostPortValue,HostPortRefusal)",
                "parse(byte[],int,int,HostPortValue,HostPortRefusal)", "reader(HostPortValue,HostPortRefusal)",
                "violation(HostPort)", "allowIdn()", "allowNoPort()", "minPort()", "maxPort()")),
                publicMembers(HostPortParser.class));
        assertEquals(Set.of("allowIdn(boolean)", "allowNoPort(boolean)", "minPort(int)", "maxPort(int)", "build()"),
                publicMembers(HostPortParser.Builder.class));
        assertEquals(Set.of("parser()", "read(CharSequence)", "read(CharSequence,int,int)", "read(byte[],int,int)"),
                publicMembers(HostPortReader.class));
        assertEquals(Set.of("name(CharSequence,int,int,boolean,int)", "ipv4(int,int)", "ipv6(long,long,int)"),
                publicMembers(HostPortValue.class));
        assertTrue(HostPortRefusal.class.isAnnotationPresent(FunctionalInterface.class));
        assertEquals(Set.of("syntax(CharSequence,int,int,Reason,int)", "constraint(CharSequence,int,int,Constraint)",
                "throwing()"), publicMembers(HostPortRefusal.class));
        assertEquals(union(parse, Set.of("parser()", "text()", "level()", "variables()", "expand(Function)",
                "expand(Map)", "expand(Function,StringBuilder)", "expand(Function,IriReferenceParser)",
                "expand(Map,IriReferenceParser)", "equals(Object)", "hashCode()", "toString()")),
                publicMembers(UriTemplate.class));
        assertEquals(Set.of("of(String)", "of(List)", "of(SequencedMap)"), publicMembers(UriTemplate.Value.class));
        assertEquals(union(parse, Set.of("field ANY", "violation(UriTemplate)", "maxLevel()")),
                publicMembers(UriTemplateParser.class));
        assertEquals(Set.of("maxLevel(int)", "build()"), publicMembers(UriTemplateParser.Builder.class));
        for (Class<?> type : List.of(HostPortParser.class, HostPortParser.Builder.class, HostPortReader.class,
                UriTemplate.class, UriTemplateParser.class, UriTemplateParser.Builder.class)) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertFalse(Modifier.isPublic(constructor.getModifiers()) || Modifier.isProtected(
                        constructor.getModifiers()), constructor::toString);
            }
            assertTrue(Modifier.isFinal(type.getModifiers()), type::toString);
        }
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> all = new TreeSet<>(a);
        all.addAll(b);
        return all;
    }

    @Test
    void nothingIsMadeOutsideThePackage() {
        for (Class<?> type : List.of(InternetAddress.class, InternetAddressParser.class,
                InternetAddressParser.Builder.class, InternetAddressReader.class, CidrNetworkParser.class,
                CidrNetworkParser.Builder.class, CidrNetworkReader.class, MacAddress.class, MacAddressReader.class,
                HostName.class, HostNameParser.class, HostNameParser.Builder.class, HostNameReader.class,
                HostReader.class, IriReferenceParser.class, IriReferenceParser.Builder.class, IriReader.class,
                Mailbox.class, MailboxParser.class, MailboxParser.Builder.class, MailboxReader.class)) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertFalse(Modifier.isPublic(constructor.getModifiers()) || Modifier.isProtected(
                        constructor.getModifiers()), constructor::toString);
            }
            assertTrue(Modifier.isFinal(type.getModifiers()), type::toString);
        }
    }

    /** Public, and public all the way out, so that code outside the package can name it. */
    private static boolean accessible(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getEnclosingClass()) {
            if (!Modifier.isPublic(c.getModifiers())) {
                return false;
            }
        }
        return true;
    }

    /** The public members {@code type} declares, constructors and fields included, as name and parameter types. */
    private static Set<String> publicMembers(Class<?> type) {
        Set<String> members = new TreeSet<>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic() && !method.isBridge()) {
                StringJoiner parameters = new StringJoiner(",", method.getName() + "(", ")");
                for (Class<?> parameter : method.getParameterTypes()) {
                    parameters.add(parameter.getSimpleName());
                }
                members.add(parameters.toString());
            }
        }
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (Modifier.isPublic(constructor.getModifiers())) {
                members.add("new " + constructor);
            }
        }
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isPublic(field.getModifiers())) {
                members.add("field " + field.getName());
            }
        }
        return members;
    }
}
