package io.ltr8.bytes;

import static io.ltr8.bytes.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What a read and a write allocate: on success, beyond the octets or the text returned; on a refusal, by the throwing
 * form and by the forms that do not throw. The README's table states these figures, and this test holds each.
 *
 * <p>The text is read in place, so a {@code String}, another {@link CharSequence} and a range of a larger buffer cost
 * the same, and each is measured.
 */
class BytesParseAllocationTest {

    /** A SHA-256 digest's 32 octets. */
    private static final byte[] OCTETS = new byte[32];

    static {
        for (int i = 0; i < OCTETS.length; i++) {
            OCTETS[i] = (byte) (i * 37 + 11);
        }
    }

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void eachEncoding(BytesEncoding encoding) {
        String text = encoding.text(OCTETS);
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        StringBuilder builder = new StringBuilder(text);
        // The first character is outside every alphabet, so each refusal is found where the read begins.
        String refused = "$" + text.substring(1);
        String wrongLength = text.substring(1);
        BytesParser readyMade = ConfigurableParserTest.readyMade(encoding);
        BytesParser sixteen = encoding.parser().length(16).build();
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger(encoding + ", 32 octets, " + text.length()
                + " characters");
        Runnable octets = () -> sink = new byte[OCTETS.length];
        ledger.noneBeyond("parse", () -> sink = encoding.parse(text), octets);
        ledger.noneBeyond("parse ranged", () -> sink = encoding.parse(buffer, from, to), octets);
        ledger.noneBeyond("parse StringBuilder", () -> sink = encoding.parse(builder), octets);
        ledger.beyondAtMost("tryParse", () -> sink = encoding.tryParse(text), octets, 20);
        ledger.beyondAtMost("tryParse ranged", () -> sink = encoding.tryParse(buffer, from, to), octets, 20);
        ledger.none("isValid", () -> sink = encoding.isValid(text));
        ledger.none("isValid ranged", () -> sink = encoding.isValid(buffer, from, to));
        ledger.throwsAtMost("parse refused, a character", BytesSyntaxException.class,
                () -> sink = encoding.parse(refused), 4_930);
        ledger.throwsAtMost("parse refused, the length", BytesSyntaxException.class,
                () -> sink = encoding.parse(wrongLength), 4_890);
        ledger.atMost("tryParse refused, a character", () -> sink = encoding.tryParse(refused), 60);
        ledger.none("tryParse refused, the length", () -> sink = encoding.tryParse(wrongLength));
        ledger.none("isValid refused, a character", () -> sink = encoding.isValid(refused));
        ledger.none("isValid refused, the length", () -> sink = encoding.isValid(wrongLength));

        ledger.noneBeyond("ready-made parser .parse", () -> sink = readyMade.parse(text), octets);
        ledger.noneBeyond("ready-made parser .parse ranged", () -> sink = readyMade.parse(buffer, from, to), octets);
        ledger.beyondAtMost("ready-made parser .tryParse", () -> sink = readyMade.tryParse(text), octets, 20);
        ledger.none("ready-made parser .isValid", () -> sink = readyMade.isValid(text));
        ledger.throwsAtMost("ready-made parser .parse refused", BytesSyntaxException.class,
                () -> sink = readyMade.parse(refused), 4_930);
        ledger.atMost("ready-made parser .tryParse refused", () -> sink = readyMade.tryParse(refused), 60);
        ledger.none("ready-made parser .isValid refused", () -> sink = readyMade.isValid(refused));

        ledger.throwsAtMost("length(16) parser .parse refused, 32 octets", BytesConstraintException.class,
                () -> sink = sixteen.parse(text), 4_530);
        ledger.none("length(16) parser .tryParse refused", () -> sink = sixteen.tryParse(text));
        ledger.none("length(16) parser .isValid refused", () -> sink = sixteen.isValid(text));
        ledger.atMost("length(16) parser .violation", () -> sink = sixteen.violation(OCTETS), 20);

        Runnable written = () -> sink = new String(ascii, StandardCharsets.ISO_8859_1);
        ledger.beyondAtMost("text", () -> sink = encoding.text(OCTETS), written, 100);
        ledger.beyondAtMost("text ranged", () -> sink = encoding.text(OCTETS, 0, OCTETS.length), written, 100);
    }
}
