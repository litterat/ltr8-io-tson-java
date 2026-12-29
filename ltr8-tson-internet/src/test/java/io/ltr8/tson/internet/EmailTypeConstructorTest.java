package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.EmailTypeConstructor.EmailAtom;
import io.ltr8.tson.internet.schema.EmailType;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.unicode.identifier.Normalization;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EmailTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final EmailAtom UNCONSTRAINED = (EmailAtom) ATOMS.instance("email");

    private static final EmailType SHORT = facets(null, 12L, null, null, Normalization.NONE);
    private static final EmailType LONG = facets(10L, null, null, null, Normalization.NONE);
    private static final EmailType EXACT = facets(null, null, 7L, null, Normalization.NONE);
    private static final EmailType EXAMPLE = facets(null, null, null, ".*@example\\.com", Normalization.NONE);
    private static final EmailType FOLDED = facets(null, null, null, ".*@example\\.com", Normalization.NFKC_CASEFOLD);

    private static EmailType facets(Long minLength, Long maxLength, Long length, String pattern, Normalization form) {
        return new EmailType("https://www.rfc-editor.org/rfc/rfc5322", Optional.ofNullable(minLength),
                Optional.ofNullable(maxLength), Optional.ofNullable(length), Optional.ofNullable(pattern),
                Optional.empty(), form);
    }

    private static EmailAtom atom(EmailType definition) {
        return (EmailAtom) ATOMS.construct(definition);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, EmailType definition, String text) {
        return assertThrows(type, () -> atom(definition).read(text), text);
    }

    private static void assertSameRefusal(RuntimeException expected, RuntimeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        if (expected instanceof AtomTypeException refusal) {
            assertEquals(refusal.expected(), ((AtomTypeException) actual).expected());
        }
    }

    @Test
    void emailIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(EmailAtom.class, ATOMS.instance("email").getClass());
        assertSame(EmailType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(EmailType.class, EmailTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheTextAndTheWriteThatText() {
        EmailAtom email = UNCONSTRAINED;
        for (String text : List.of("a@example.com", "A.B@Example.COM", "a+tag@b", "a@123", "a@-x-",
                "!#$%&'*+/=?^_`{|}~@x", "ada@example.com", "ada.lovelace@example.co.uk", "user+tag@example.com",
                "a!#$%&'*/=?^_`{|}~-@example.com", "x@y", "UPPER@EXAMPLE.COM")) {
            String read = email.read(text);
            assertEquals(text, read);
            StringBuilder sink = new StringBuilder();
            email.write(sink, read);
            assertEquals(text, sink.toString());
        }
        assertEquals("a@example.com", atom(FOLDED).read("A@Example.COM"));
        assertSame(String.class, email.naturalType());
    }

    @Test
    void aTextPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        EmailAtom email = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(email, String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        assertEquals("A@b.c", (String) read.invokeExact((CharSequence) "A@b.c"));
        assertEquals("A@b.c", (Object) TextReads.bind(email, Object.class).invokeExact((CharSequence) "A@b.c"));
        assertEquals("A@b.c", (CharSequence) TextReads.bind(email, CharSequence.class)
                .invokeExact((CharSequence) "A@b.c"));
        assertEquals("a@example.com", (String) TextReads.bind(atom(FOLDED), String.class)
                .invokeExact((CharSequence) "A@EXAMPLE.com"));
        MethodHandle write = email.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, String.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, "A@b.c");
        email.bindWriterTo(Object.class).invokeExact(sink, (Object) "d@e");
        assertEquals("A@b.cd@e", sink.toString());
        StringBuilder refused = new StringBuilder("e=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "a@@b"); });
        assertEquals("e=", refused.toString());
    }

    @Test
    void aMalformedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("", "a", "a@", "@b", "a..b@c", "\"a b\"@c", "\"a\"@c", "a@[192.0.2.1]",
                "a@b (comment)", "é@b", "a@bücher.example", "a.@b", "ada", "ada@", "@example.com", "ada@@example.com",
                ".ada@example.com", "ada.@example.com", "ada..lovelace@example.com", "ada@example..com",
                "ada@.example.com", "ada lovelace@example.com", "\"ada lovelace\"@example.com", "ada@[192.0.2.1]",
                "ada(the countess)@example.com")) {
            AtomParseException read = readRefusal(AtomParseException.class, EmailType.UNCONSTRAINED, text);
            assertSameRefusal(read, assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        }
    }

    @Test
    void aTextPastTheLibrarysLengthIsALimitAndNoVerdict() throws Throwable {
        String longest = "x@" + "d".repeat(1_022);
        assertEquals(longest, UNCONSTRAINED.read(longest));
        assertEquals(1_024, readRefusal(LimitExceededException.class, EmailType.UNCONSTRAINED, longest + "d").limit());
        String past = "a@" + "b".repeat(1_100);
        LimitExceededException read = readRefusal(LimitExceededException.class, EmailType.UNCONSTRAINED, past);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        assertSameRefusal(read, assertThrows(LimitExceededException.class,
                () -> { write.invokeExact(new StringBuilder(), past); }));
    }

    @Test
    void aMalformedAddressIsRefusedInTheseWords() {
        AtomParseException thrown = readRefusal(AtomParseException.class, EmailType.UNCONSTRAINED,
                "ada..lovelace@example.com");
        assertEquals("\"ada..lovelace@example.com\" is not a valid email address -- expected RFC 5322's dot-atom form, "
                + "local@domain (quoted local parts, domain literals and comments are not accepted)",
                thrown.getMessage());
        assertEquals("an RFC 5322 dot-atom address", thrown.expected());
        EmailType nfkc = facets(null, null, null, null, Normalization.NFKC);
        assertEquals("ada@example.com", atom(nfkc).read("ada\uFF20example.com"));
        assertEquals("\"ada\uFF20\uFF20example.com\" (read as \"ada@@example.com\" under NFKC) is not a valid email "
                + "address -- expected RFC 5322's dot-atom form, local@domain (quoted local parts, domain literals "
                + "and comments are not accepted)",
                readRefusal(AtomParseException.class, nfkc, "ada\uFF20\uFF20example.com").getMessage());
    }

    /** A malformed address is a parse error and a facet broken a validation one ([TSON-DATA] §5.2). */
    @Test
    void theShapeIsJudgedBeforeTheLengthsAndTheLengthsBeforeThePattern() {
        EmailType upTo6 = facets(null, 6L, null, null, Normalization.NONE);
        assertEquals("a@b.co", atom(upTo6).read("a@b.co"));
        readRefusal(AtomValidationException.class, upTo6, "ada@example.com");
        readRefusal(AtomParseException.class, upTo6, "nope");
        EmailType both = facets(null, 6L, null, "x.*", Normalization.NONE);
        readRefusal(AtomParseException.class, both, "not an address");
        assertEquals("at most 6 characters",
                readRefusal(AtomValidationException.class, both, "ada@example.com").expected());
        assertEquals("matching x.*", readRefusal(AtomValidationException.class, both, "a@b.co").expected());
        assertEquals("ada@example.com", atom(EXAMPLE).read("ada@example.com"));
        readRefusal(AtomValidationException.class, EXAMPLE, "ada@other.com");
    }

    @Test
    void eachFacetIsRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        Map<EmailType, String> refused = Map.of(SHORT, "someone@example.com", LONG, "a@b.c",
                EXACT, "ab@c.def", EXAMPLE, "a@example.org");
        for (Map.Entry<EmailType, String> each : refused.entrySet()) {
            EmailAtom email = atom(each.getKey());
            String text = each.getValue();
            AtomValidationException read = readRefusal(AtomValidationException.class, each.getKey(), text);
            StringBuilder sink = new StringBuilder("e=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class, () -> email.write(sink, text)));
            assertEquals("e=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class, () -> email.validate(text)));
            assertFalse(email.contains(text));
        }
        assertEquals("ab@c.de", atom(EXACT).read("ab@c.de"));
        assertEquals("a@example.com", atom(EXAMPLE).read("a@example.com"));
    }

    @Test
    void aNormalizedTextIsRefusedNamingWhatWasWrittenAndWhatItWasReadAs() {
        AtomValidationException read = readRefusal(AtomValidationException.class, FOLDED, "A@EXAMPLE.ORG");
        assertTrue(read.getMessage().contains("(read as \"a@example.org\" under NFKC_CASEFOLD)"), read.getMessage());
        readRefusal(AtomParseException.class, FOLDED, "A..B@C");
    }

    @Test
    void aValueIsValidatedAsAReadOfItsText() {
        EmailAtom email = UNCONSTRAINED;
        for (String text : List.of("a..b@c", "\"a\"@c", "")) {
            assertSameRefusal(readRefusal(AtomParseException.class, EmailType.UNCONSTRAINED, text),
                    assertThrows(AtomParseException.class, () -> email.validate(text)));
            assertFalse(email.contains(text));
        }
        assertTrue(email.contains("a@b"));
    }

    @Test
    void anAddressIsItsText() {
        EmailAtom email = UNCONSTRAINED;
        assertEquals(email.identity(email.read("a@b.c")), email.identity("a@b.c"));
        assertNotEquals(email.identity(email.read("a@b.c")), email.identity(email.read("A@b.c")));
        assertNotEquals(email.identity(email.read("a@b.c")), email.identity(email.read("a@B.c")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        EmailAtom email = UNCONSTRAINED;
        assertEquals(Set.of(String.class), email.readTypes());
        assertEquals(Set.of(String.class), email.writeTypes());
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(email, Integer.class)).getMessage();
        assertTrue(refusal.contains("java.lang.String"), refusal);
        assertThrows(AtomBindException.class, () -> email.bindWriterTo(StringBuilder.class));
    }

    @Test
    void theFactsFollowTheDefinition() {
        EmailAtom email = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, email.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(EmailTypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.read(text.subSequence(begin, end))),
                (atom, sink, held) -> atom.write(sink, held.text()), "email", EmailType.UNCONSTRAINED,
                "A@Example.COM", "a..b@c");
    }
}
