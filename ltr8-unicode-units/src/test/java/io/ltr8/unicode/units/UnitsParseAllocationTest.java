package io.ltr8.unicode.units;

import static io.ltr8.unicode.units.AllocationProbe.sink;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What each entry point allocates: a measure, a bound, an index, a judgement and a read with the caller's functions
 * nothing, whatever holds the text; a decode and a quotation their {@code String} and what they drop beside it; a
 * refusal thrown its exception. The README's table states these figures, and this test holds each.
 *
 * <p>Every form is measured over a {@code String} and a {@code StringBuilder}, or a {@code byte[]}, a heap
 * {@code ByteBuffer} and a direct one, whole and over a range within a larger text.
 */
class UnitsParseAllocationTest {

    /** Keeps a count a call returns, unboxed, so that a box is not counted as the call's. */
    private static volatile long lsink;

    /** ASCII, Latin-1, a CJK character, U+20AC's three octets and a pair: every length of sequence. */
    private static final String TEXT = "naïve café, 日本 costs 5€ 😀 and more";
    private static final String IN_BUFFER = "x=" + TEXT + ";";
    private static final int FROM = 2;
    private static final int TO = FROM + TEXT.length();
    private static final StringBuilder BUILDER = new StringBuilder(TEXT);

    private static final byte[] OCTETS = TEXT.getBytes(StandardCharsets.UTF_8);
    private static final byte[] OCTETS_IN_BUFFER = IN_BUFFER.getBytes(StandardCharsets.UTF_8);
    private static final int OCTETS_TO = FROM + OCTETS.length;
    private static final ByteBuffer HEAP = ByteBuffer.wrap(OCTETS);
    private static final ByteBuffer DIRECT = direct(OCTETS);
    private static final ByteBuffer DIRECT_IN_BUFFER = direct(OCTETS_IN_BUFFER);

    /** The same octets with a surrogate's encoding, {@code ED A0 80}, in place of the euro sign's. */
    private static final byte[] REFUSED = refused(OCTETS);
    private static final ByteBuffer REFUSED_HEAP = ByteBuffer.wrap(REFUSED);
    private static final ByteBuffer REFUSED_DIRECT = direct(REFUSED);

    /** The same octets with U+FFFD's own encoding, {@code EF BF BD}, in place of the euro sign's. */
    private static final byte[] REPLACEMENT = TEXT.replace('€', '\uFFFD').getBytes(StandardCharsets.UTF_8);
    private static final ByteBuffer REPLACEMENT_DIRECT = direct(REPLACEMENT);

    /** A value function and a refusal that capture nothing and return what they hold. */
    private static final Object HELD = new Object();
    private static final Utf8Value<byte[], Object> VALUE = (octets, from, to) -> HELD;
    private static final Utf8Refusal<byte[], Object> REFUSAL = (octets, from, to, reason, index, length) -> HELD;
    private static final Utf8Value<ByteBuffer, Object> BUFFER_VALUE = (octets, from, to) -> HELD;
    private static final Utf8Refusal<ByteBuffer, Object> BUFFER_REFUSAL =
            (octets, from, to, reason, index, length) -> HELD;

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @Test
    void codePoints() {
        AllocationProbe.Ledger ledger = ledger("CodePoints");
        ledger.none("length String", () -> lsink = CodePoints.length(TEXT));
        ledger.none("length String ranged", () -> lsink = CodePoints.length(IN_BUFFER, FROM, TO));
        ledger.none("length StringBuilder", () -> lsink = CodePoints.length(BUILDER));
        ledger.none("length byte[]", () -> lsink = CodePoints.length(OCTETS));
        ledger.none("length byte[] ranged", () -> lsink = CodePoints.length(OCTETS_IN_BUFFER, FROM, OCTETS_TO));
        ledger.none("length heap ByteBuffer", () -> lsink = CodePoints.length(HEAP));
        ledger.none("length direct ByteBuffer", () -> lsink = CodePoints.length(DIRECT));
        ledger.none("length direct ByteBuffer ranged",
                () -> lsink = CodePoints.length(DIRECT_IN_BUFFER, FROM, OCTETS_TO));
        // A bound of the length less one: the pairs must be counted to the end.
        int length = CodePoints.length(TEXT);
        ledger.none("isLongerThan String, read", () -> sink = CodePoints.isLongerThan(TEXT, length - 1));
        ledger.none("isLongerThan String ranged, read",
                () -> sink = CodePoints.isLongerThan(IN_BUFFER, FROM, TO, length - 1));
        ledger.none("isLongerThan StringBuilder, read", () -> sink = CodePoints.isLongerThan(BUILDER, length - 1));
        ledger.none("isShorterThan String, read", () -> sink = CodePoints.isShorterThan(TEXT, length + 1));
        ledger.none("isShorterThan StringBuilder, read", () -> sink = CodePoints.isShorterThan(BUILDER, length + 1));
        ledger.none("isLongerThan byte[], read", () -> sink = CodePoints.isLongerThan(OCTETS, length - 1));
        ledger.none("isShorterThan byte[] ranged, read",
                () -> sink = CodePoints.isShorterThan(OCTETS_IN_BUFFER, FROM, OCTETS_TO, length + 1));
        ledger.none("isLongerThan heap ByteBuffer, read", () -> sink = CodePoints.isLongerThan(HEAP, length - 1));
        ledger.none("isLongerThan direct ByteBuffer, read",
                () -> sink = CodePoints.isLongerThan(DIRECT, length - 1));
        ledger.none("isShorterThan direct ByteBuffer, read",
                () -> sink = CodePoints.isShorterThan(DIRECT, length + 1));
        ledger.none("at String", () -> lsink = CodePoints.at(TEXT, TEXT.length() - 11, TEXT.length()));
        ledger.none("at StringBuilder", () -> lsink = CodePoints.at(BUILDER, TEXT.length() - 11, TEXT.length()));
    }

    @Test
    void utf8Lengths() {
        AllocationProbe.Ledger ledger = ledger("Utf8, the length of a text");
        ledger.none("length String", () -> lsink = Utf8.length(TEXT));
        ledger.none("length String ranged", () -> lsink = Utf8.length(IN_BUFFER, FROM, TO));
        ledger.none("length StringBuilder", () -> lsink = Utf8.length(BUILDER));
        long length = Utf8.length(TEXT);
        // The length in units settles a bound under it and one over three times it; between, the text is read.
        ledger.none("isLongerThan String, settled", () -> sink = Utf8.isLongerThan(TEXT, 3L * TEXT.length()));
        ledger.none("isLongerThan String, read", () -> sink = Utf8.isLongerThan(TEXT, length - 1));
        ledger.none("isLongerThan String ranged, read",
                () -> sink = Utf8.isLongerThan(IN_BUFFER, FROM, TO, length - 1));
        ledger.none("isLongerThan StringBuilder, read", () -> sink = Utf8.isLongerThan(BUILDER, length - 1));
        ledger.none("isShorterThan String, read", () -> sink = Utf8.isShorterThan(TEXT, length + 1));
        ledger.none("isShorterThan StringBuilder, read", () -> sink = Utf8.isShorterThan(BUILDER, length + 1));
    }

    @Test
    void utf8Judged() {
        AllocationProbe.Ledger ledger = ledger("Utf8, octets judged and decoded");
        ledger.none("isValid byte[]", () -> sink = Utf8.isValid(OCTETS));
        ledger.none("isValid byte[] ranged", () -> sink = Utf8.isValid(OCTETS_IN_BUFFER, FROM, OCTETS_TO));
        ledger.none("isValid heap ByteBuffer", () -> sink = Utf8.isValid(HEAP));
        ledger.none("isValid direct ByteBuffer", () -> sink = Utf8.isValid(DIRECT));
        ledger.none("isValid direct ByteBuffer ranged",
                () -> sink = Utf8.isValid(DIRECT_IN_BUFFER, FROM, OCTETS_TO));
        ledger.none("isValid byte[] refused", () -> sink = Utf8.isValid(REFUSED));
        ledger.none("isValid heap ByteBuffer refused", () -> sink = Utf8.isValid(REFUSED_HEAP));
        ledger.none("isValid direct ByteBuffer refused", () -> sink = Utf8.isValid(REFUSED_DIRECT));

        ledger.none("check byte[]", () -> Utf8.check(OCTETS));
        ledger.none("check byte[] ranged", () -> Utf8.check(OCTETS_IN_BUFFER, FROM, OCTETS_TO));
        ledger.none("check heap ByteBuffer", () -> Utf8.check(HEAP));
        ledger.none("check direct ByteBuffer", () -> Utf8.check(DIRECT));
        ledger.throwsAtMost("check byte[] refused", Utf8SyntaxException.class, () -> Utf8.check(REFUSED), 4_630);
        ledger.throwsAtMost("check direct ByteBuffer refused", Utf8SyntaxException.class,
                () -> Utf8.check(REFUSED_DIRECT), 4_630);

        // The value is the JDK's own String of the same octets, which is what a decode hands them to.
        Runnable text = () -> sink = new String(OCTETS, StandardCharsets.UTF_8);
        ledger.noneBeyond("decode byte[]", () -> sink = Utf8.decode(OCTETS), text);
        ledger.noneBeyond("decode byte[] ranged", () -> sink = Utf8.decode(OCTETS_IN_BUFFER, FROM, OCTETS_TO), text);
        ledger.noneBeyond("decode heap ByteBuffer", () -> sink = Utf8.decode(HEAP), text);
        // A direct buffer's octets are copied to an array for the JDK's decoder: 64 bytes for these 45.
        ledger.beyondAtMost("decode direct ByteBuffer", () -> sink = Utf8.decode(DIRECT), text, 80);
        ledger.beyondAtMost("decode direct ByteBuffer ranged",
                () -> sink = Utf8.decode(DIRECT_IN_BUFFER, FROM, OCTETS_TO), text, 80);
        // A U+FFFD in the JDK's text sends the octets to its reporting decoder, which a refusal also passes through
        // before the scan: the decoder, a buffer for its text and one over the octets.
        Runnable replacement = () -> sink = new String(REPLACEMENT, StandardCharsets.UTF_8);
        ledger.beyondAtMost("decode byte[] holding U+FFFD", () -> sink = Utf8.decode(REPLACEMENT), replacement,
                330);
        ledger.beyondAtMost("decode direct ByteBuffer holding U+FFFD", () -> sink = Utf8.decode(REPLACEMENT_DIRECT),
                replacement, 420);
        ledger.throwsAtMost("decode byte[] refused", Utf8SyntaxException.class, () -> sink = Utf8.decode(REFUSED),
                5_320);
        ledger.throwsAtMost("decode heap ByteBuffer refused", Utf8SyntaxException.class,
                () -> sink = Utf8.decode(REFUSED_HEAP), 5_320);
        ledger.throwsAtMost("decode direct ByteBuffer refused", Utf8SyntaxException.class,
                () -> sink = Utf8.decode(REFUSED_DIRECT), 5_410);

        ledger.none("read byte[], the caller's functions", () -> sink = Utf8.read(OCTETS, VALUE, REFUSAL));
        ledger.none("read byte[] ranged, the caller's functions",
                () -> sink = Utf8.read(OCTETS_IN_BUFFER, FROM, OCTETS_TO, VALUE, REFUSAL));
        ledger.none("read heap ByteBuffer, the caller's functions",
                () -> sink = Utf8.read(HEAP, BUFFER_VALUE, BUFFER_REFUSAL));
        ledger.none("read direct ByteBuffer, the caller's functions",
                () -> sink = Utf8.read(DIRECT, BUFFER_VALUE, BUFFER_REFUSAL));
        ledger.none("read byte[] refused, the caller's functions", () -> sink = Utf8.read(REFUSED, VALUE, REFUSAL));
        ledger.none("read heap ByteBuffer refused, the caller's functions",
                () -> sink = Utf8.read(REFUSED_HEAP, BUFFER_VALUE, BUFFER_REFUSAL));
        ledger.none("read direct ByteBuffer refused, the caller's functions",
                () -> sink = Utf8.read(REFUSED_DIRECT, BUFFER_VALUE, BUFFER_REFUSAL));
        ledger.throwsAtMost("read byte[] refused, throwing()", Utf8SyntaxException.class,
                () -> sink = Utf8.read(REFUSED, VALUE, Utf8Refusal.throwing()), 4_630);
        ledger.throwsAtMost("read direct ByteBuffer refused, throwing()", Utf8SyntaxException.class,
                () -> sink = Utf8.read(REFUSED_DIRECT, BUFFER_VALUE, Utf8Refusal.throwing()), 4_630);
    }

    @Test
    void utf16() {
        AllocationProbe.Ledger ledger = ledger("Utf16");
        ledger.none("length byte[]", () -> lsink = Utf16.length(OCTETS));
        ledger.none("length byte[] ranged", () -> lsink = Utf16.length(OCTETS_IN_BUFFER, FROM, OCTETS_TO));
        ledger.none("length heap ByteBuffer", () -> lsink = Utf16.length(HEAP));
        ledger.none("length direct ByteBuffer", () -> lsink = Utf16.length(DIRECT));
        ledger.none("length byte[] refused", () -> lsink = Utf16.length(REFUSED));
        ledger.none("loneSurrogateIndex String", () -> lsink = Utf16.loneSurrogateIndex(TEXT));
        ledger.none("loneSurrogateIndex String ranged", () -> lsink = Utf16.loneSurrogateIndex(IN_BUFFER, FROM, TO));
        ledger.none("loneSurrogateIndex StringBuilder", () -> lsink = Utf16.loneSurrogateIndex(BUILDER));
    }

    @Test
    void indexes() {
        AllocationProbe.Ledger ledger = ledger("Indexes");
        // Past the pair, so that each scan reads every width of character.
        int codePoint = CodePoints.length(TEXT) - 3;
        int unit = TEXT.length() - 3;
        int octet = OCTETS.length - 3;
        int pair = TEXT.indexOf('\uD83D');
        int pairOctet = TEXT.substring(0, pair).getBytes(StandardCharsets.UTF_8).length;
        ledger.none("Utf16.index String", () -> lsink = Utf16.index(TEXT, codePoint));
        ledger.none("Utf16.index String ranged", () -> lsink = Utf16.index(IN_BUFFER, FROM, TO, codePoint));
        ledger.none("Utf16.index StringBuilder", () -> lsink = Utf16.index(BUILDER, codePoint));
        ledger.none("CodePoints.index String", () -> lsink = CodePoints.index(TEXT, unit));
        ledger.none("CodePoints.index String ranged", () -> lsink = CodePoints.index(IN_BUFFER, FROM, TO, FROM + unit));
        ledger.none("CodePoints.index StringBuilder", () -> lsink = CodePoints.index(BUILDER, unit));
        ledger.none("Utf8.index byte[]", () -> lsink = Utf8.index(OCTETS, codePoint));
        ledger.none("Utf8.index byte[] ranged", () -> lsink = Utf8.index(OCTETS_IN_BUFFER, FROM, OCTETS_TO, codePoint));
        ledger.none("Utf8.index heap ByteBuffer", () -> lsink = Utf8.index(HEAP, codePoint));
        ledger.none("Utf8.index direct ByteBuffer", () -> lsink = Utf8.index(DIRECT, codePoint));
        ledger.none("Utf8.index direct ByteBuffer ranged",
                () -> lsink = Utf8.index(DIRECT_IN_BUFFER, FROM, OCTETS_TO, codePoint));
        ledger.none("Utf8.index byte[] refused", () -> lsink = Utf8.index(REFUSED, codePoint));
        ledger.none("CodePoints.index byte[]", () -> lsink = CodePoints.index(OCTETS, octet));
        ledger.none("CodePoints.index byte[] ranged",
                () -> lsink = CodePoints.index(OCTETS_IN_BUFFER, FROM, OCTETS_TO, FROM + octet));
        ledger.none("CodePoints.index heap ByteBuffer", () -> lsink = CodePoints.index(HEAP, octet));
        ledger.none("CodePoints.index direct ByteBuffer", () -> lsink = CodePoints.index(DIRECT, octet));
        ledger.none("CodePoints.index direct ByteBuffer ranged",
                () -> lsink = CodePoints.index(DIRECT_IN_BUFFER, FROM, OCTETS_TO, FROM + octet));
        ledger.none("CodePoints.index byte[] refused", () -> lsink = CodePoints.index(REFUSED, octet));
        // Inside a character, its start: the pair's, or U+1F600's sequence's.
        ledger.none("CodePoints.index String, inside a pair", () -> lsink = CodePoints.index(TEXT, pair + 1));
        ledger.none("CodePoints.index StringBuilder, inside a pair", () -> lsink = CodePoints.index(BUILDER, pair + 1));
        ledger.none("CodePoints.index byte[], inside a sequence", () -> lsink = CodePoints.index(OCTETS, pairOctet + 1));
        ledger.none("CodePoints.index direct ByteBuffer, inside a sequence",
                () -> lsink = CodePoints.index(DIRECT, pairOctet + 1));
    }

    @Test
    void quote() {
        AllocationProbe.Ledger ledger = ledger("Quote");
        String plain = "café au lait";
        String escaped = "a\tb​c";
        String latin = "naïve café, " + "x".repeat(60);
        byte[] latinOctets = latin.getBytes(StandardCharsets.UTF_8);
        StringBuilder latinBuilder = new StringBuilder(latin);
        String latinInBuffer = "x=" + latin;
        ByteBuffer latinHeap = ByteBuffer.wrap(latinOctets);
        ByteBuffer latinDirect = direct(latinOctets);
        // Each value is the quotation built directly, as Latin-1, over a fresh copy. Beyond it is the StringBuilder
        // the quotation is written in, and for a direct buffer the head of its octets, copied to an array.
        ledger.beyondAtMost("of String, 12 code points", () -> sink = Quote.of(plain), value(plain), 80);
        ledger.beyondAtMost("of String, 2 of 5 code points escaped", () -> sink = Quote.of(escaped), value(escaped),
                120);
        ledger.beyondAtMost("of String, 72 code points", () -> sink = Quote.of(latin), value(latin), 110);
        ledger.beyondAtMost("of String ranged, 72 code points",
                () -> sink = Quote.of(latinInBuffer, FROM, FROM + latin.length()), value(latin), 110);
        ledger.beyondAtMost("of StringBuilder, 72 code points", () -> sink = Quote.of(latinBuilder), value(latin),
                110);
        ledger.beyondAtMost("of byte[], 72 code points", () -> sink = Quote.of(latinOctets), value(latin), 110);
        ledger.beyondAtMost("of heap ByteBuffer, 72 code points", () -> sink = Quote.of(latinHeap), value(latin),
                110);
        ledger.beyondAtMost("of direct ByteBuffer, 72 code points", () -> sink = Quote.of(latinDirect), value(latin),
                230);
    }

    private static Runnable value(String text) {
        byte[] latin1 = Quote.of(text).getBytes(StandardCharsets.ISO_8859_1);
        return () -> sink = new String(latin1, StandardCharsets.ISO_8859_1);
    }

    private static AllocationProbe.Ledger ledger(String title) {
        return new AllocationProbe.Ledger(title + ", " + TEXT.length() + " units, " + OCTETS.length + " octets");
    }

    private static ByteBuffer direct(byte[] octets) {
        return ByteBuffer.allocateDirect(octets.length).put(octets).flip();
    }

    private static byte[] refused(byte[] octets) {
        byte[] refused = octets.clone();
        int euro = new String(octets, StandardCharsets.UTF_8).indexOf('€');
        int at = TEXT.substring(0, euro).getBytes(StandardCharsets.UTF_8).length;
        refused[at] = (byte) 0xED;
        refused[at + 1] = (byte) 0xA0;
        refused[at + 2] = (byte) 0x80;
        assertThrows(Utf8SyntaxException.class, () -> Utf8.check(refused));
        return refused;
    }
}
