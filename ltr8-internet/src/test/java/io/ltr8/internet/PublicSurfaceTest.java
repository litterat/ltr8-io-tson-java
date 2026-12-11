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
 * The public surface of the addresses, networks and EUIs is exactly the one the project settled, so that nothing is
 * added to it unnoticed; the package's other formats are pinned by their type names alone.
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
                "HostNameConstraintException$Constraint", "HostNameParser", "HostNameParser$Builder",
                "HostSyntaxException", "HostSyntaxException$Reason", "Idna", "Idna$Property", "Idna$Violation",
                "Idna$Violation$Rule", "Inet4AddressRefusal", "Inet4AddressValue", "Inet6AddressRefusal",
                "Inet6AddressValue", "InternetAddress", "InternetAddressConstraintException",
                "InternetAddressConstraintException$Constraint", "InternetAddressParser",
                "InternetAddressParser$Builder", "InternetAddressReader", "InternetAddressSyntaxException",
                "InternetAddressSyntaxException$Reason", "Iri", "Iri$Authority", "Iri$Grammar", "Iri$Host",
                "Iri$Host$Kind", "IriConstraintException", "IriConstraintException$Constraint",
                "IriConversionException", "IriReferenceParser", "IriReferenceParser$Builder", "IriSyntaxException",
                "IriSyntaxException$Reason", "JavaUriConversionException", "MacAddress", "MacAddressReader",
                "MacAddressRefusal", "MacAddressSyntaxException", "MacAddressSyntaxException$Reason",
                "MacAddressValue", "Mailbox", "MailboxSyntaxException", "MailboxSyntaxException$Reason")),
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
    void nothingIsMadeOutsideThePackage() {
        for (Class<?> type : List.of(InternetAddress.class, InternetAddressParser.class,
                InternetAddressParser.Builder.class, InternetAddressReader.class, CidrNetworkParser.class,
                CidrNetworkParser.Builder.class, CidrNetworkReader.class, MacAddress.class, MacAddressReader.class)) {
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
