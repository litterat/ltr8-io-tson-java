package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.MailboxSyntaxException.Reason;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** A mailbox's refusals, in the judging order, its value, and what each option widens. */
class MailboxTest {

    private static final MailboxParser DOT_ATOM = Mailbox.parser().allowDotAtomDomain(true).build();
    private static final MailboxParser INTERNATIONALIZED = Mailbox.parser().allowInternationalized(true).build();
    private static final MailboxParser BOTH = Mailbox.parser().allowDotAtomDomain(true).allowInternationalized(true)
            .build();

    private static void refuses(String text, Reason reason, int index) {
        refuses(MailboxParser.SMTP, text, reason, index);
        MailboxSyntaxException thrown = assertThrows(MailboxSyntaxException.class, () -> Mailbox.parse(text));
        assertEquals(List.of(reason, index), List.of(thrown.reason(), thrown.index()), text);
        assertFalse(Mailbox.isValid(text), text);
        assertTrue(Mailbox.tryParse(text).isEmpty(), text);
    }

    private static void refuses(MailboxParser parser, String text, Reason reason, int index) {
        MailboxSyntaxException thrown = assertThrows(MailboxSyntaxException.class, () -> parser.parse(text));
        assertEquals(List.of(reason, index), List.of(thrown.reason(), thrown.index()), text);
        assertFalse(parser.isValid(text), text);
        assertTrue(parser.tryParse(text).isEmpty(), text);
        String buffer = "<<" + text + ">>";
        MailboxSyntaxException ranged = assertThrows(MailboxSyntaxException.class,
                () -> parser.parse(buffer, 2, 2 + text.length()));
        assertEquals(List.of(reason, index < 0 ? index : index + 2), List.of(ranged.reason(), ranged.index()),
                buffer);
        assertFalse(parser.isValid(buffer, 2, 2 + text.length()), buffer);
        assertTrue(parser.tryParse(buffer, 2, 2 + text.length()).isEmpty(), buffer);
    }

    @Test
    void eachReasonWithItsIndex() {
        assertAll(
                () -> refuses("", Reason.MISSING_AT, 0),
                () -> refuses("ada", Reason.MISSING_AT, 3),
                () -> refuses("ada.", Reason.MISSING_AT, 4),
                () -> refuses("a.b.c", Reason.MISSING_AT, 5),
                () -> refuses("a@b@c", Reason.SECOND_AT, 3),
                () -> refuses("a@@b", Reason.SECOND_AT, 2),
                () -> refuses("a@b@", Reason.SECOND_AT, 3),
                () -> refuses("@", Reason.EMPTY_LOCAL_PART, 0),
                () -> refuses("@example.com", Reason.EMPTY_LOCAL_PART, 0),
                () -> refuses("@@", Reason.EMPTY_LOCAL_PART, 0),
                () -> refuses("a@", Reason.EMPTY_DOMAIN, 2),
                () -> refuses("a.b@", Reason.EMPTY_DOMAIN, 4),
                () -> refuses(".", Reason.EMPTY_ATOM, 0),
                () -> refuses(".a@b", Reason.EMPTY_ATOM, 0),
                () -> refuses("a..b@c", Reason.EMPTY_ATOM, 2),
                () -> refuses("a.@b", Reason.EMPTY_ATOM, 2),
                () -> refuses("a@.b", Reason.DOMAIN, 2),
                () -> refuses("a@b..c", Reason.DOMAIN, 4),
                () -> refuses("a@b.", Reason.DOMAIN, 3),
                () -> refuses("a@b.c.", Reason.DOMAIN, 5),
                () -> refuses("a b@c", Reason.CHARACTER, 1),
                () -> refuses("\"a b\"@example.com", Reason.CHARACTER, 0),
                () -> refuses("a@[192.0.2.1]", Reason.DOMAIN, 2),
                () -> refuses("a(note)@b", Reason.CHARACTER, 1),
                () -> refuses("a@b\n", Reason.DOMAIN, 3),
                () -> refuses("j\u00F6rg@example.com", Reason.CHARACTER, 1),
                () -> refuses("a\uD83D\uDE00@b", Reason.CHARACTER, 1),
                () -> refuses("a@b\uDE00", Reason.CHARACTER, 3),
                () -> refuses("a@b\u00FCcher.example", Reason.CHARACTER, 3),
                () -> refuses("a\uFF20b", Reason.CHARACTER, 1),
                () -> refuses("a".repeat(65) + "@b", Reason.LOCAL_PART_TOO_LONG, -1),
                () -> refuses("a@-example.com", Reason.DOMAIN, 2),
                () -> refuses("a@#.com", Reason.DOMAIN, 2),
                () -> refuses("a@192.0.2.1", Reason.DOMAIN, 10),
                () -> refuses("a@" + "b".repeat(64) + ".com", Reason.DOMAIN, 2),
                () -> refuses("a@" + ("b".repeat(63) + ".").repeat(3) + "b".repeat(62), Reason.DOMAIN_TOO_LONG, -1));
    }

    /** The judging order: the length of the local part before an empty domain, a second {@code @} before either. */
    @Test
    void theJudgingOrder() {
        assertAll(
                () -> refuses("a".repeat(65) + "@", Reason.LOCAL_PART_TOO_LONG, -1),
                () -> refuses("a@b@#", Reason.SECOND_AT, 3),
                () -> refuses("a@#\u00E9@", Reason.SECOND_AT, 4),
                () -> refuses("a@#\u00E9", Reason.CHARACTER, 3),
                () -> refuses("a@b\u00E9#", Reason.CHARACTER, 3),
                () -> refuses(INTERNATIONALIZED, "a@-b\u00FCcher.example", Reason.DOMAIN, 2),
                () -> refuses(DOT_ATOM, "a@b@#", Reason.SECOND_AT, 3),
                () -> refuses(DOT_ATOM, "a@#\u00E9", Reason.CHARACTER, 3));
    }

    @Test
    void theFirstFaultFromTheLeftIsTheOneReported() {
        assertAll(
                () -> refuses(".a@@b", Reason.EMPTY_ATOM, 0),
                () -> refuses("a b@@", Reason.CHARACTER, 1),
                () -> refuses("a@b@.c ", Reason.SECOND_AT, 3),
                () -> refuses("a.@", Reason.EMPTY_ATOM, 2),
                () -> refuses(DOT_ATOM, "a@b. ", Reason.CHARACTER, 4),
                () -> refuses("a@b. ", Reason.DOMAIN, 4));
    }

    @Test
    void theThreeFormsAgree() {
        for (String text : List.of("ada@example.com", "x@y", "a!#$%&'*+/=?^_`{|}~-@example.com",
                "a.b.c@d.e.f", "UPPER@EXAMPLE.COM")) {
            Mailbox parsed = Mailbox.parse(text);
            assertEquals(parsed, Mailbox.tryParse(text).orElseThrow(), text);
            assertTrue(Mailbox.isValid(text), text);
            String buffer = " " + text + " ";
            assertEquals(parsed, Mailbox.parse(buffer, 1, buffer.length() - 1), buffer);
            assertEquals(parsed, Mailbox.tryParse(buffer, 1, buffer.length() - 1).orElseThrow(), buffer);
            assertTrue(Mailbox.isValid(buffer, 1, buffer.length() - 1), buffer);
            assertFalse(Mailbox.isValid(buffer), buffer);
        }
    }

    @Test
    void aMailboxIsItsTextAsWritten() {
        String text = "Ada.Lovelace+notes@Example.COM";
        Mailbox mailbox = Mailbox.parse(text);
        assertSame(text, mailbox.toString());
        assertEquals("Ada.Lovelace+notes", mailbox.localPart());
        assertEquals("Example.COM", mailbox.domain());
        Mailbox ranged = Mailbox.parse("to: " + text + ";", 4, 4 + text.length());
        assertEquals(text, ranged.toString());
        assertEquals("Ada.Lovelace+notes", ranged.localPart());
        assertEquals("Example.COM", ranged.domain());
        assertEquals(text, Mailbox.parse(new StringBuilder(text)).toString());
    }

    @Test
    void twoMailboxesAreEqualExactlyWhenTheirTextsAre() {
        Mailbox mailbox = Mailbox.parse("ada@example.com");
        assertEquals(mailbox, Mailbox.parse(new StringBuilder("ada@example.com")));
        assertEquals(mailbox.hashCode(), Mailbox.parse("x ada@example.com", 2, 17).hashCode());
        assertNotEquals(mailbox, Mailbox.parse("Ada@example.com"));
        assertNotEquals(mailbox, Mailbox.parse("ada@Example.com"));
        assertNotEquals(mailbox, Mailbox.parse("ada@example.com.au"));
        assertFalse(mailbox.equals("ada@example.com"));
    }

    @Test
    void aRangeOutsideTheTextOrANullTextIsRefusedAtEntry() {
        assertThrows(IndexOutOfBoundsException.class, () -> Mailbox.parse("a@b", 2, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> Mailbox.tryParse("a@b", 0, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> Mailbox.isValid("a@b", -1, 3));
        assertThrows(NullPointerException.class, () -> Mailbox.parse(null));
        assertThrows(NullPointerException.class, () -> Mailbox.tryParse(null));
        assertThrows(NullPointerException.class, () -> Mailbox.isValid(null));
        assertThrows(NullPointerException.class, () -> Mailbox.isValid(null, 0, 0));
    }

    @Test
    void aRefusalNamesTheTextAndTheIndex() {
        MailboxSyntaxException thrown = assertThrows(MailboxSyntaxException.class,
                () -> Mailbox.parse("[a..b@c]", 1, 7));
        assertEquals("not a mailbox: expected an atom at index 3 in \"a..b@c\"", thrown.getMessage());
        assertEquals("not a mailbox: expected a local part of at most 64 octets in \"" + "a".repeat(40) + "...\"",
                assertThrows(MailboxSyntaxException.class, () -> Mailbox.parse("a".repeat(65) + "@b")).getMessage());
    }

    /** The README's examples of where a mailbox differs from the standards, under each option. */
    @Test
    void theDifferencesTheReadmeListsHold() {
        String longDomain = "b".repeat(253) + ".cd";
        String longLocal = "a".repeat(65) + "@example.com";
        for (String text : List.of("a@-example.com", "a@example-.com", "a@_dmarc.example.com", "a@ex!ample.com",
                "a@#.com", "a@192.0.2.1", "a@" + "b".repeat(64) + ".com", "a@" + longDomain, longLocal)) {
            assertFalse(Mailbox.isValid(text), text);
            assertTrue(DOT_ATOM.isValid(text), text);
        }
        for (String text : List.of("a@localhost", "a@xn--bcher-kva.example",
                "a".repeat(64) + "@" + ("b".repeat(63) + ".").repeat(3) + "b".repeat(61))) {
            assertTrue(Mailbox.isValid(text), text);
            assertTrue(DOT_ATOM.isValid(text), text);
        }
        assertEquals(256, longDomain.length());
        assertNotEquals(Mailbox.parse("ada@Example.COM"), Mailbox.parse("ada@example.com"));
        for (String text : List.of("j\u00F6rg@example.com", "\u7528\u6237@example.com", "a@b\u00FCcher.example",
                "\u7528\u6237@\u4F8B\u3048.\u30C6\u30B9\u30C8")) {
            assertFalse(Mailbox.isValid(text), text);
            assertFalse(DOT_ATOM.isValid(text), text);
            assertTrue(INTERNATIONALIZED.isValid(text), text);
            assertTrue(BOTH.isValid(text), text);
        }
        assertFalse(INTERNATIONALIZED.isValid("\u00E9@-b\u00FCcher.example"));
        assertTrue(BOTH.isValid("\u00E9@-b\u00FCcher.example"));
        assertFalse(INTERNATIONALIZED.isValid("\u00E9".repeat(33) + "@example.com"));
        assertTrue(INTERNATIONALIZED.isValid("\u00E9".repeat(32) + "@example.com"));
        for (String text : List.of("a@[192.0.2.1]", "a@[IPv6:2001:db8::1]", "\"a b\"@example.com",
                "\"a\\\"b\"@example.com", "a(note)@example.com", "a@example.com (note)", "a@example.com ",
                "a. b@example.com", "\"a\".b@example.com", "a@example .com", "a\uD800@example.com")) {
            for (MailboxParser parser : List.of(MailboxParser.SMTP, DOT_ATOM, INTERNATIONALIZED, BOTH)) {
                assertFalse(parser.isValid(text), text);
            }
        }
    }

    @Test
    void theOptionsAreAsBuilt() {
        assertFalse(MailboxParser.SMTP.allowDotAtomDomain());
        assertFalse(MailboxParser.SMTP.allowInternationalized());
        assertTrue(BOTH.allowDotAtomDomain());
        assertTrue(BOTH.allowInternationalized());
    }

    @Test
    void octetsAreReadAsUtf8AndIndexesCountOctets() {
        byte[] text = "<\u7528\u6237@\u4F8B\u3048.\u30C6\u30B9\u30C8>".getBytes(StandardCharsets.UTF_8);
        Mailbox mailbox = INTERNATIONALIZED.parse(text, 1, text.length - 1, Mailbox.value(),
                MailboxRefusal.throwing());
        assertEquals("\u7528\u6237", mailbox.localPart());
        assertEquals("\u4F8B\u3048.\u30C6\u30B9\u30C8", mailbox.domain());
        assertEquals(7, (int) INTERNATIONALIZED.parse(text, 1, text.length - 1, (t, from, to, at) -> at,
                (t, from, to, reason, index) -> -1));
        assertEquals(List.of(Reason.CHARACTER, 1), MailboxParser.SMTP.parse(text, 1, text.length - 1,
                (t, from, to, at) -> List.of(), (t, from, to, reason, index) -> List.of(reason, index)));
        byte[] illFormed = {'a', (byte) 0xC0, (byte) 0x80, '@', 'b'};
        assertEquals(List.of(Reason.CHARACTER, 1), BOTH.parse(illFormed, 0, illFormed.length,
                (t, from, to, at) -> List.of(), (t, from, to, reason, index) -> List.of(reason, index)));
        MailboxSyntaxException thrown = assertThrows(MailboxSyntaxException.class, () -> MailboxParser.SMTP.parse(
                text, 1, text.length - 1, Mailbox.value(), MailboxRefusal.throwing()));
        assertTrue(thrown.getMessage().endsWith("at index 1 in \"\\u7528\\u6237@\\u4F8B\\u3048.\\u30C6\\u30B9\\u30C8\""),
                thrown.getMessage());
    }

    @Test
    void theValueFunctionCalledDirectlyJudgesItsRange() {
        assertEquals("a@b", Mailbox.value().of("a@b", 0, 3, 1).toString());
        assertThrows(IllegalArgumentException.class, () -> Mailbox.value().of("a@b", 0, 3, 2));
        assertThrows(IllegalArgumentException.class, () -> Mailbox.value().of("a b@c", 0, 5, 3));
    }

    @Test
    void theSurfaceIsExactlyTheSettled() {
        assertEquals(Set.of("static parse(CharSequence)", "static parse(CharSequence,int,int)",
                "static tryParse(CharSequence)", "static tryParse(CharSequence,int,int)", "static isValid(CharSequence)",
                "static isValid(CharSequence,int,int)", "static parser()", "static value()", "localPart()", "domain()",
                "toString()", "equals(Object)", "hashCode()"), publicMethods(Mailbox.class));
        assertTrue(Modifier.isFinal(Mailbox.class.getModifiers()));
        for (Constructor<?> constructor : Mailbox.class.getDeclaredConstructors()) {
            assertTrue(Modifier.isPrivate(constructor.getModifiers()), constructor::toString);
        }
        assertEquals(Set.of("reason()", "index()"), publicMethods(MailboxSyntaxException.class));
        assertTrue(Modifier.isFinal(MailboxSyntaxException.class.getModifiers()));
        assertEquals(IllegalArgumentException.class, MailboxSyntaxException.class.getSuperclass());
        for (Constructor<?> constructor : MailboxSyntaxException.class.getDeclaredConstructors()) {
            assertFalse(Modifier.isPublic(constructor.getModifiers()), constructor::toString);
        }
        assertEquals(List.of("MISSING_AT", "SECOND_AT", "EMPTY_LOCAL_PART", "EMPTY_DOMAIN", "EMPTY_ATOM", "CHARACTER",
                "LOCAL_PART_TOO_LONG", "DOMAIN", "DOMAIN_TOO_LONG"), Arrays.stream(Reason.values()).map(Enum::name)
                .toList());
    }

    private static Set<String> publicMethods(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).filter(m -> Modifier.isPublic(m.getModifiers()))
                .map(MailboxTest::signature).collect(Collectors.toSet());
    }

    private static String signature(Method method) {
        return (Modifier.isStatic(method.getModifiers()) ? "static " : "") + method.getName() + "("
                + Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName).collect(Collectors.joining(","))
                + ")";
    }
}
