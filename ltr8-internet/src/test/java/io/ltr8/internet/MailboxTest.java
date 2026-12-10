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
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** A mailbox's refusals, each the first fault from the left, and its value. */
class MailboxTest {

    private static void refuses(String text, Reason reason, int index) {
        MailboxSyntaxException thrown = assertThrows(MailboxSyntaxException.class, () -> Mailbox.parse(text));
        assertEquals(List.of(reason, index), List.of(thrown.reason(), thrown.index()), text);
        assertFalse(Mailbox.isValid(text), text);
        assertTrue(Mailbox.tryParse(text).isEmpty(), text);
        String buffer = "<<" + text + ">>";
        MailboxSyntaxException ranged = assertThrows(MailboxSyntaxException.class,
                () -> Mailbox.parse(buffer, 2, 2 + text.length()));
        assertEquals(List.of(reason, index + 2), List.of(ranged.reason(), ranged.index()), buffer);
        assertFalse(Mailbox.isValid(buffer, 2, 2 + text.length()), buffer);
        assertTrue(Mailbox.tryParse(buffer, 2, 2 + text.length()).isEmpty(), buffer);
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
                () -> refuses("a@.b", Reason.EMPTY_ATOM, 2),
                () -> refuses("a@b..c", Reason.EMPTY_ATOM, 4),
                () -> refuses("a@b.", Reason.EMPTY_ATOM, 4),
                () -> refuses("a@b.c.", Reason.EMPTY_ATOM, 6),
                () -> refuses("a b@c", Reason.CHARACTER, 1),
                () -> refuses("\"a b\"@example.com", Reason.CHARACTER, 0),
                () -> refuses("a@[192.0.2.1]", Reason.CHARACTER, 2),
                () -> refuses("a(note)@b", Reason.CHARACTER, 1),
                () -> refuses("a@b\n", Reason.CHARACTER, 3),
                () -> refuses("j\u00F6rg@example.com", Reason.CHARACTER, 1),
                () -> refuses("a\uD83D\uDE00@b", Reason.CHARACTER, 1),
                () -> refuses("a@b\uDE00", Reason.CHARACTER, 3),
                () -> refuses("a\uFF20b", Reason.CHARACTER, 1));
    }

    @Test
    void theFirstFaultFromTheLeftIsTheOneReported() {
        assertAll(
                () -> refuses(".a@@b", Reason.EMPTY_ATOM, 0),
                () -> refuses("a b@@", Reason.CHARACTER, 1),
                () -> refuses("a@b@.c ", Reason.SECOND_AT, 3),
                () -> refuses("a.@", Reason.EMPTY_ATOM, 2),
                () -> refuses("a@b. ", Reason.CHARACTER, 4));
    }

    @Test
    void theThreeFormsAgree() {
        for (String text : List.of("ada@example.com", "x@y", "a!#$%&'*+/=?^_`{|}~-@a!#$%&'*+/=?^_`{|}~-",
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
    }

    /** The README's examples of where a mailbox differs from the standards, each read or refused as it says. */
    @Test
    void theDifferencesTheReadmeListsHold() {
        for (String read : List.of("a@-example.com", "a@example-.com", "a@_dmarc.example.com", "a@ex!ample.com",
                "a@#.com", "a".repeat(65) + "@example.com", "a@" + "b".repeat(253) + ".cd",
                "a".repeat(64) + "@" + "b".repeat(186) + ".com", "a@localhost", "a@192.0.2.1",
                "a@" + "b".repeat(64) + ".com")) {
            assertTrue(Mailbox.isValid(read), read);
        }
        assertEquals(256, ("b".repeat(253) + ".cd").length());
        assertEquals(255, ("a".repeat(64) + "@" + "b".repeat(186) + ".com").length());
        assertNotEquals(Mailbox.parse("ada@Example.COM"), Mailbox.parse("ada@example.com"));
        for (String refused : List.of("a@[192.0.2.1]", "a@[IPv6:2001:db8::1]", "\"a b\"@example.com",
                "\"a\\\"b\"@example.com", "a(note)@example.com", "a@example.com (note)", "a@example.com ",
                "a. b@example.com", "\"a\".b@example.com", "a@example .com", "j\u00F6rg@example.com",
                "\u7528\u6237@example.com", "a@b\u00FCcher.example")) {
            assertFalse(Mailbox.isValid(refused), refused);
        }
        for (String domain : List.of("-example.com", "example-.com", "_dmarc.example.com", "ex!ample.com", "#.com",
                "192.0.2.1", "b".repeat(64) + ".com")) {
            assertFalse(HostName.isValid(domain), domain);
        }
    }

    @Test
    void theSurfaceIsExactlyTheSettled() {
        assertEquals(Set.of("static parse(CharSequence)", "static parse(CharSequence,int,int)",
                "static tryParse(CharSequence)", "static tryParse(CharSequence,int,int)", "static isValid(CharSequence)",
                "static isValid(CharSequence,int,int)", "localPart()", "domain()", "toString()", "equals(Object)",
                "hashCode()"), publicMethods(Mailbox.class));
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
        assertEquals(List.of("MISSING_AT", "SECOND_AT", "EMPTY_LOCAL_PART", "EMPTY_DOMAIN", "EMPTY_ATOM", "CHARACTER"),
                Arrays.stream(Reason.values()).map(Enum::name).toList());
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
