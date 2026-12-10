package io.ltr8.bytes;

import static io.ltr8.bytes.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What a read and a write allocate: on success, beyond the octets or the text returned; on a refusal, by the throwing
 * form and by the forms that do not throw. The README's table states these figures, and this test holds each.
 *
 * <p>A base64 or base64url {@code String} or {@code StringBuilder} that {@link JdkBase64} decodes is copied for it, so
 * its {@code parse} and {@code tryParse} cost that copy, in proportion to the text, and their refusals the JDK's
 * exception, which a {@code tryParse} catches. Every other read is in place, and costs the same for a {@code String},
 * another {@link CharSequence} and a range of a larger buffer. {@code isValid} always scans. Each is measured.
 */
class BytesParseAllocationTest {

    /** A SHA-256 digest's 32 octets. */
    private static final byte[] OCTETS = octets(32);

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void eachEncoding(BytesEncoding encoding) {
        boolean copied = encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
        String text = encoding.text(OCTETS);
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        StringBuilder builder = new StringBuilder(text);
        CharBuffer chars = CharBuffer.wrap(text);
        // The first character is outside every alphabet, so each refusal is found where the read begins.
        String refused = "$" + text.substring(1);
        String wrongLength = text.substring(1);
        BytesParser readyMade = ConfigurableParserTest.readyMade(encoding);
        BytesParser sixteen = encoding.parser().length(16).build();
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger(encoding + ", 32 octets, " + text.length()
                + " characters");
        Runnable octets = () -> sink = new byte[OCTETS.length];
        // A whole String is copied once, a range or a StringBuilder twice: to a String of the range, then its octets.
        beyond(ledger, copied, "parse", () -> sink = encoding.parse(text), octets, 80);
        beyond(ledger, copied, "parse ranged", () -> sink = encoding.parse(buffer, from, to), octets, 190);
        beyond(ledger, copied, "parse StringBuilder", () -> sink = encoding.parse(builder), octets, 190);
        ledger.noneBeyond("parse CharBuffer", () -> sink = encoding.parse(chars), octets);
        ledger.beyondAtMost("tryParse", () -> sink = encoding.tryParse(text), octets, copied ? 100 : 20);
        ledger.beyondAtMost("tryParse ranged", () -> sink = encoding.tryParse(buffer, from, to), octets,
                copied ? 210 : 20);
        ledger.none("isValid", () -> sink = encoding.isValid(text));
        ledger.none("isValid ranged", () -> sink = encoding.isValid(buffer, from, to));
        ledger.throwsAtMost("parse refused, a character", BytesSyntaxException.class,
                () -> sink = encoding.parse(refused), copied ? 9_940 : 4_930);
        ledger.throwsAtMost("parse refused, the length", BytesSyntaxException.class,
                () -> sink = encoding.parse(wrongLength), 4_890);
        ledger.atMost("tryParse refused, a character", () -> sink = encoding.tryParse(refused),
                copied ? 4_850 : 60);
        ledger.none("tryParse refused, the length", () -> sink = encoding.tryParse(wrongLength));
        ledger.none("isValid refused, a character", () -> sink = encoding.isValid(refused));
        ledger.none("isValid refused, the length", () -> sink = encoding.isValid(wrongLength));

        beyond(ledger, copied, "ready-made parser .parse", () -> sink = readyMade.parse(text), octets, 80);
        beyond(ledger, copied, "ready-made parser .parse ranged", () -> sink = readyMade.parse(buffer, from, to),
                octets, 190);
        ledger.beyondAtMost("ready-made parser .tryParse", () -> sink = readyMade.tryParse(text), octets,
                copied ? 100 : 20);
        ledger.none("ready-made parser .isValid", () -> sink = readyMade.isValid(text));
        ledger.throwsAtMost("ready-made parser .parse refused", BytesSyntaxException.class,
                () -> sink = readyMade.parse(refused), copied ? 9_940 : 4_930);
        ledger.atMost("ready-made parser .tryParse refused", () -> sink = readyMade.tryParse(refused),
                copied ? 4_850 : 60);
        ledger.none("ready-made parser .isValid refused", () -> sink = readyMade.isValid(refused));

        ledger.throwsAtMost("length(16) parser .parse refused, 32 octets", BytesConstraintException.class,
                () -> sink = sixteen.parse(text), 4_530);
        ledger.none("length(16) parser .tryParse refused", () -> sink = sixteen.tryParse(text));
        ledger.none("length(16) parser .isValid refused", () -> sink = sixteen.isValid(text));
        ledger.atMost("length(16) parser .violation", () -> sink = sixteen.violation(OCTETS), 20);

        // Base16's HexFormat builds its String on the array it writes; the others' String copies it, and base64's
        // encoder is given a copy of a part of the array.
        boolean hex = encoding == BytesEncoding.BASE16;
        Runnable written = () -> sink = new String(ascii, StandardCharsets.ISO_8859_1);
        beyond(ledger, !hex, "text", () -> sink = encoding.text(OCTETS), written, 100);
        beyond(ledger, !hex, "text ranged, the whole array", () -> sink = encoding.text(OCTETS, 0, OCTETS.length),
                written, 100);
        byte[] partAscii = encoding.text(OCTETS, 1, 31).getBytes(StandardCharsets.ISO_8859_1);
        beyond(ledger, !hex, "text ranged, 30 octets of the 32", () -> sink = encoding.text(OCTETS, 1, 31),
                () -> sink = new String(partAscii, StandardCharsets.ISO_8859_1), 130);
    }

    /** The copy {@link JdkBase64} takes grows with the text: a kibibyte's, and a refusal found at its end. */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void aKibibyteOfBase64(BytesEncoding encoding) {
        byte[] kibibyte = octets(1024);
        String text = encoding.text(kibibyte);
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        StringBuilder builder = new StringBuilder(text);
        CharBuffer chars = CharBuffer.wrap(text);
        String refused = text.substring(0, text.length() - 5) + "$" + text.substring(text.length() - 4);

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger(encoding + ", 1024 octets, " + text.length()
                + " characters");
        Runnable octets = () -> sink = new byte[kibibyte.length];
        ledger.beyondAtMost("parse", () -> sink = encoding.parse(text), octets, 1_730);
        ledger.beyondAtMost("parse ranged", () -> sink = encoding.parse(buffer, from, to), octets, 3_490);
        ledger.beyondAtMost("parse StringBuilder", () -> sink = encoding.parse(builder), octets, 3_490);
        ledger.noneBeyond("parse CharBuffer", () -> sink = encoding.parse(chars), octets);
        ledger.beyondAtMost("tryParse", () -> sink = encoding.tryParse(text), octets, 1_750);
        ledger.throwsAtMost("parse refused, a character at the end", BytesSyntaxException.class,
                () -> sink = encoding.parse(refused), 12_830);
        ledger.atMost("tryParse refused, a character at the end", () -> sink = encoding.tryParse(refused), 7_740);
        ledger.none("isValid refused, a character at the end", () -> sink = encoding.isValid(refused));
    }

    private static void beyond(AllocationProbe.Ledger ledger, boolean copied, String entry, Runnable call,
            Runnable value, long ceiling) {
        if (copied) {
            ledger.beyondAtMost(entry, call, value, ceiling);
        } else {
            ledger.noneBeyond(entry, call, value);
        }
    }

    private static byte[] octets(int count) {
        byte[] octets = new byte[count];
        for (int i = 0; i < count; i++) {
            octets[i] = (byte) (i * 37 + 11);
        }
        return octets;
    }
}
