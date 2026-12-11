package io.ltr8.internet;

import static io.ltr8.internet.AllocationProbe.sink;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a mailbox allocates: on success, beyond the value it returns; on a refusal, by the throwing form
 * and by the forms that do not throw. The README's table states these figures, and this test holds each.
 *
 * <p>A mailbox's value is its text: a {@code String} taken whole is the value's own, and a range or another
 * {@link CharSequence} is copied once into it, which the value is built over here too. Read from octets, a function is
 * handed them as a {@link CharSequence}, which is the one allocation of that read.
 */
class MailboxParseAllocationTest {

    /** A mailbox's value as the parse builds it: its constructor is private, so it is reached by a handle. */
    private static final MethodHandle MAILBOX;

    static {
        try {
            MAILBOX = MethodHandles.privateLookupIn(Mailbox.class, MethodHandles.lookup()).findConstructor(
                    Mailbox.class, MethodType.methodType(void.class, String.class, int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final String TEXT = "ada.lovelace@example.com";
    private static final int AT = TEXT.indexOf('@');
    private static final String IN_BUFFER = "To: <ada.lovelace@example.com>";
    private static final int FROM = IN_BUFFER.indexOf('<') + 1;
    private static final int TO = IN_BUFFER.indexOf('>');
    private static final StringBuilder BUILDER = new StringBuilder(TEXT);
    private static final String REFUSED = "ada..lovelace@example.com";
    private static final StringBuilder REFUSED_BUILDER = new StringBuilder(REFUSED);
    private static final byte[] BYTES = TEXT.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final MailboxParser DOT_ATOM = Mailbox.parser().allowDotAtomDomain(true).build();
    private static final MailboxReader<Object> READER = MailboxParser.SMTP.reader((text, from, to, at) -> Boolean.TRUE,
            (text, from, to, reason, index) -> Boolean.FALSE);

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @BeforeAll
    static void theValueIsBuiltAsTheParseBuildsIt() {
        Mailbox direct = mailbox(TEXT);
        assertEquals(Mailbox.parse(TEXT), direct);
        assertEquals(Mailbox.parse(IN_BUFFER, FROM, TO), direct);
        assertEquals(direct.localPart(), Mailbox.parse(BUILDER).localPart());
    }

    private static Mailbox mailbox(String text) {
        try {
            return (Mailbox) MAILBOX.invokeExact(text, AT);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void mailbox() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Mailbox");
        Runnable value = () -> sink = mailbox(TEXT);
        Runnable copied = () -> sink = mailbox(IN_BUFFER.substring(FROM, TO));
        Runnable built = () -> sink = mailbox(BUILDER.toString());
        ledger.noneBeyond("Mailbox.parse \"" + TEXT + "\"", () -> sink = Mailbox.parse(TEXT), value);
        ledger.noneBeyond("Mailbox.parse ranged", () -> sink = Mailbox.parse(IN_BUFFER, FROM, TO), copied);
        ledger.noneBeyond("Mailbox.parse StringBuilder", () -> sink = Mailbox.parse(BUILDER), built);
        ledger.beyondAtMost("Mailbox.tryParse", () -> sink = Mailbox.tryParse(TEXT), value, 24);
        ledger.beyondAtMost("Mailbox.tryParse ranged", () -> sink = Mailbox.tryParse(IN_BUFFER, FROM, TO), copied,
                24);
        ledger.beyondAtMost("Mailbox.tryParse StringBuilder", () -> sink = Mailbox.tryParse(BUILDER), built, 24);
        ledger.none("Mailbox.isValid", () -> sink = Mailbox.isValid(TEXT));
        ledger.none("Mailbox.isValid ranged", () -> sink = Mailbox.isValid(IN_BUFFER, FROM, TO));
        ledger.none("Mailbox.isValid StringBuilder", () -> sink = Mailbox.isValid(BUILDER));
        ledger.throwsAtMost("Mailbox.parse refused \"" + REFUSED + "\"", MailboxSyntaxException.class,
                () -> sink = Mailbox.parse(REFUSED), 3904);
        ledger.none("Mailbox.tryParse refused", () -> sink = Mailbox.tryParse(REFUSED));
        ledger.none("Mailbox.isValid refused", () -> sink = Mailbox.isValid(REFUSED));
        ledger.none("Mailbox.isValid refused StringBuilder", () -> sink = Mailbox.isValid(REFUSED_BUILDER));
        ledger.noneBeyond("allowDotAtomDomain parser .parse", () -> sink = DOT_ATOM.parse(TEXT), value);
        ledger.none("allowDotAtomDomain parser .isValid", () -> sink = DOT_ATOM.isValid(TEXT));
        ledger.none("its reader, .read", () -> sink = READER.read(TEXT));
        ledger.none("its reader, .read refused", () -> sink = READER.read(REFUSED));
        ledger.atMost("its reader, .read of octets", () -> sink = READER.read(BYTES, 0, BYTES.length), 24);
    }
}
