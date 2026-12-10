package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** A {@link BytesParser}'s options: what each admits and refuses, the order they are judged in, and the builder. */
class ConfigurableParserTest {

    static BytesParser readyMade(BytesEncoding encoding) {
        return switch (encoding) {
            case BASE64 -> BytesParser.BASE64;
            case BASE64URL -> BytesParser.BASE64URL;
            case BASE32 -> BytesParser.BASE32;
            case BASE16 -> BytesParser.BASE16;
        };
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theReadyMadeParserIsItsEncodingWithNoOptionSet(BytesEncoding encoding) {
        BytesParser parser = readyMade(encoding);
        assertSame(encoding, parser.encoding());
        assertEquals(OptionalLong.empty(), parser.length());
        assertEquals(OptionalLong.empty(), parser.minLength());
        assertEquals(OptionalLong.empty(), parser.maxLength());
        Random random = new Random(encoding.ordinal());
        for (int n = 0; n < 2_000; n++) {
            String text = EquivalenceTest.randomText(random, encoding.quantum * random.nextInt(4),
                    EquivalenceTest.alphabetOf(encoding) + "=$");
            Optional<byte[]> read = encoding.tryParse(text);
            assertEquals(read.isPresent(), parser.isValid(text), text);
            read.ifPresent(octets -> assertArrayEquals(octets, parser.parse(text), text));
            if (read.isEmpty()) {
                assertEquals(assertThrows(BytesSyntaxException.class, () -> encoding.parse(text)).getMessage(),
                        assertThrows(BytesSyntaxException.class, () -> parser.parse(text)).getMessage());
            }
        }
    }

    @Test
    void eachOptionAdmitsItsCountsAndRefusesTheRest() {
        BytesParser exact = BytesEncoding.BASE16.parser().length(2).build();
        BytesParser atLeast = BytesEncoding.BASE16.parser().minLength(2).build();
        BytesParser atMost = BytesEncoding.BASE16.parser().maxLength(2).build();
        List<String> texts = List.of("", "aa", "aabb", "aabbcc");
        for (int count = 0; count < texts.size(); count++) {
            String text = texts.get(count);
            judged(exact, text, count == 2 ? null : Constraint.LENGTH, count);
            judged(atLeast, text, count >= 2 ? null : Constraint.MIN_LENGTH, count);
            judged(atMost, text, count <= 2 ? null : Constraint.MAX_LENGTH, count);
        }
    }

    @Test
    void zeroIsAnOption() {
        judged(BytesEncoding.BASE64.parser().length(0).build(), "", null, 0);
        judged(BytesEncoding.BASE64.parser().length(0).build(), "TQ==", Constraint.LENGTH, 1);
        judged(BytesEncoding.BASE64.parser().maxLength(0).build(), "TQ==", Constraint.MAX_LENGTH, 1);
        judged(BytesEncoding.BASE64.parser().minLength(0).build(), "", null, 0);
    }

    /** Options beyond the octets an array can hold are coherent, and judged as numbers. */
    @Test
    void anOptionBeyondAnArraysLengthIsJudgedAsANumber() {
        judged(BytesEncoding.BASE64.parser().maxLength(Long.MAX_VALUE).build(), "TWFu", null, 3);
        judged(BytesEncoding.BASE64.parser().minLength(Long.MAX_VALUE).build(), "TWFu", Constraint.MIN_LENGTH, 3);
        judged(BytesEncoding.BASE64.parser().length(1L << 40).build(), "TWFu", Constraint.LENGTH, 3);
    }

    /** The bounds are judged before the exact length, so a count outside both is refused by the bound. */
    @Test
    void theBoundsAreJudgedBeforeTheExactLength() {
        BytesParser all = BytesEncoding.BASE16.parser().minLength(2).maxLength(4).length(3).build();
        judged(all, "aa", Constraint.MIN_LENGTH, 1);
        judged(all, "aabbccddee", Constraint.MAX_LENGTH, 5);
        judged(all, "aabb", Constraint.LENGTH, 2);
        judged(all, "aabbccdd", Constraint.LENGTH, 4);
        judged(all, "aabbcc", null, 3);
        assertEquals(List.of(Constraint.MIN_LENGTH, Constraint.MAX_LENGTH, Constraint.LENGTH),
                List.of(Constraint.values()));
    }

    /** Text not of the encoding is refused as such, though the count its length implies breaks an option too. */
    @Test
    void theTextIsJudgedBeforeItsCount() {
        BytesParser one = BytesEncoding.BASE64.parser().length(1).build();
        assertEquals(BytesSyntaxException.Reason.CHARACTER,
                assertThrows(BytesSyntaxException.class, () -> one.parse("TW$=")).reason());
        assertEquals(BytesSyntaxException.Reason.TRAILING,
                assertThrows(BytesSyntaxException.class, () -> one.parse("TQ==TWFu")).reason());
        assertEquals(BytesSyntaxException.Reason.LENGTH,
                assertThrows(BytesSyntaxException.class, () -> one.parse("TWFuT")).reason());
        assertEquals(BytesSyntaxException.Reason.PADDING, assertThrows(BytesSyntaxException.class,
                () -> BytesEncoding.BASE32.parser().length(9).build().parse("MZXW6Y==")).reason());
    }

    @Test
    void aRefusalCarriesTheCountAndSaysWhatRefusedIt() {
        BytesConstraintException refused = assertThrows(BytesConstraintException.class,
                () -> BytesEncoding.BASE32.parser().minLength(2).build().parse("MY======"));
        assertEquals(Constraint.MIN_LENGTH, refused.constraint());
        assertEquals(1, refused.count());
        assertEquals("1 octets are fewer than minLength 2", refused.getMessage());
        assertEquals("5 octets are more than maxLength 4", assertThrows(BytesConstraintException.class,
                () -> BytesEncoding.BASE16.parser().maxLength(4).build().parse("aabbccddee")).getMessage());
        assertEquals("3 octets are not length 32", assertThrows(BytesConstraintException.class,
                () -> BytesEncoding.BASE64.parser().length(32).build().parse("TWFu")).getMessage());
    }

    @Test
    void aRangeIsJudgedByTheOctetsItHolds() {
        BytesParser two = BytesEncoding.BASE16.parser().length(2).build();
        String buffer = "zzaabbzz";
        assertArrayEquals(new byte[] {(byte) 0xAA, (byte) 0xBB}, two.parse(buffer, 2, 6));
        assertTrue(two.isValid(buffer, 2, 6));
        assertTrue(two.tryParse(buffer, 2, 6).isPresent());
        assertFalse(two.isValid(buffer, 2, 4));
        assertEquals(Constraint.LENGTH,
                assertThrows(BytesConstraintException.class, () -> two.parse(buffer, 2, 4)).constraint());
        assertEquals(0, assertThrows(BytesSyntaxException.class, () -> two.parse(buffer, 0, 4)).index());
    }

    @Test
    void violationJudgesAnArraysLength() {
        BytesParser all = BytesEncoding.BASE64.parser().minLength(2).maxLength(4).length(3).build();
        assertEquals(Optional.of(Constraint.MIN_LENGTH), all.violation(new byte[1]));
        assertEquals(Optional.of(Constraint.LENGTH), all.violation(new byte[2]));
        assertEquals(Optional.empty(), all.violation(new byte[3]));
        assertEquals(Optional.of(Constraint.MAX_LENGTH), all.violation(new byte[5]));
        assertEquals(Optional.empty(), BytesParser.BASE16.violation(new byte[0]));
        assertEquals("octets", assertThrows(NullPointerException.class, () -> all.violation(null)).getMessage());
    }

    /** {@link BytesParser#tryParse} and {@link BytesParser#isValid} agree with {@link BytesParser#parse} everywhere. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theFormsThatDoNotThrowAgreeWithParse(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 100);
        for (int n = 0; n < 300; n++) {
            BytesParser.Builder builder = encoding.parser();
            int min = random.nextInt(6);
            int max = min + random.nextInt(6);
            if (random.nextBoolean()) {
                builder.minLength(min);
            }
            if (random.nextBoolean()) {
                builder.maxLength(max);
            }
            if (random.nextInt(3) == 0) {
                builder.length(min + random.nextInt(max - min + 1));
            }
            BytesParser parser = builder.build();
            for (int t = 0; t < 30; t++) {
                String text = EquivalenceTest.randomText(random, random.nextInt(4) == 0 ? random.nextInt(20)
                        : encoding.quantum * random.nextInt(5), EquivalenceTest.alphabetOf(encoding) + "==$");
                byte[] parsed;
                try {
                    parsed = parser.parse(text);
                } catch (BytesSyntaxException | BytesConstraintException e) {
                    parsed = null;
                }
                Optional<byte[]> tried = parser.tryParse(text);
                assertEquals(parsed != null, parser.isValid(text), text);
                assertEquals(parsed != null, tried.isPresent(), text);
                if (parsed != null) {
                    assertArrayEquals(parsed, tried.get(), text);
                    assertEquals(Optional.empty(), parser.violation(parsed));
                }
            }
        }
    }

    @Test
    void theBuilderRefusesOptionsThatAdmitNothingNamingThem() {
        refusedNaming(BytesEncoding.BASE64.parser().minLength(-1), "minLength");
        refusedNaming(BytesEncoding.BASE64.parser().maxLength(-1), "maxLength");
        refusedNaming(BytesEncoding.BASE64.parser().length(-1), "length");
        refusedNaming(BytesEncoding.BASE64.parser().minLength(3).maxLength(2), "minLength 3 is above maxLength 2");
        refusedNaming(BytesEncoding.BASE64.parser().minLength(3).length(2), "length 2 is below minLength 3");
        refusedNaming(BytesEncoding.BASE64.parser().maxLength(3).length(4), "length 4 is above maxLength 3");
    }

    @Test
    void anOptionGivenTwiceIsTheSecond() {
        BytesParser parser = BytesEncoding.BASE32.parser().length(1).length(2).minLength(5).minLength(1)
                .maxLength(1).maxLength(9).build();
        assertEquals(OptionalLong.of(2), parser.length());
        assertEquals(OptionalLong.of(1), parser.minLength());
        assertEquals(OptionalLong.of(9), parser.maxLength());
        assertSame(BytesEncoding.BASE32, parser.encoding());
    }

    @Test
    void aBuilderMakesIndependentParsers() {
        BytesParser.Builder builder = BytesEncoding.BASE16.parser().length(1);
        BytesParser one = builder.build();
        BytesParser two = builder.length(2).build();
        assertEquals(OptionalLong.of(1), one.length());
        assertEquals(OptionalLong.of(2), two.length());
    }

    private static void judged(BytesParser parser, String text, Constraint expected, int count) {
        if (expected == null) {
            assertEquals(count, parser.parse(text).length, text);
            assertTrue(parser.isValid(text), text);
            assertTrue(parser.tryParse(text).isPresent(), text);
            return;
        }
        BytesConstraintException refused = assertThrows(BytesConstraintException.class, () -> parser.parse(text));
        assertEquals(expected, refused.constraint(), text);
        assertEquals(count, refused.count(), text);
        assertFalse(parser.isValid(text), text);
        assertTrue(parser.tryParse(text).isEmpty(), text);
        assertEquals(Optional.of(expected), parser.violation(new byte[count]), text);
    }

    private static void refusedNaming(BytesParser.Builder builder, String words) {
        String message = assertThrows(IllegalArgumentException.class, builder::build).getMessage();
        assertTrue(message.startsWith(words), message);
    }
}
