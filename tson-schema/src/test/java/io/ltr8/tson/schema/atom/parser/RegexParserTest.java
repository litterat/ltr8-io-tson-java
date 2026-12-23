package io.ltr8.tson.schema.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.base.LimitExceededException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RegexParserTest {

    private static String token(String text) {
        return text;
    }

    @Test
    void acceptsAValidIRegexpAndReturnsItsText() {
        assertEquals("[a-z]+", RegexParser.UNCONSTRAINED.read(token("[a-z]+")));
    }

    @Test
    void rejectsSyntacticallyInvalidRegex() {
        // Unbalanced character class -- invalid I-Regexp (and everything else).
        assertThrows(AtomParseException.class, () -> RegexParser.UNCONSTRAINED.read(token("[a-z")));
    }

    @Test
    void rejectsConstructsOutsideTheIRegexpSubset() {
        // A named capture group and a \d escape are valid java.util.regex but not I-Regexp -- validation
        // goes through ltr8-iregex (RFC 9485), so this atom rejects them rather than inheriting the JVM's
        // laxer grammar (the whole point of the regex_type spec pin; see RegexParser's Javadoc).
        assertThrows(AtomParseException.class, () -> RegexParser.UNCONSTRAINED.read(token("(?<year>[0-9]{4})")));
        assertThrows(AtomParseException.class, () -> RegexParser.UNCONSTRAINED.read(token("\\d+")));
    }

    // ── An I-Regexp past the library's limits is §9.1's refusal, never a verdict on the pattern ──

    @Test
    void aPatternExpandingPastTheLimitIsRefusedAsALimit() {
        LimitExceededException refused = assertThrows(LimitExceededException.class,
                () -> RegexParser.UNCONSTRAINED.read("a{200000}"));
        assertEquals(200_000, refused.limit());
        assertEquals("at most 200000 instructions expanded", refused.expected());
    }

    @Test
    void groupsNestedPastTheLimitAreRefusedAsALimit() {
        // Left open: the 1,001st group is refused before the end is read, and closed it would pass the length.
        String nested = "(".repeat(1_001);
        assertEquals(1_000, assertThrows(LimitExceededException.class,
                () -> RegexParser.UNCONSTRAINED.read(nested)).limit());
    }

    @Test
    void aCountPastTheLimitIsRefusedAsALimit() {
        assertEquals(Integer.MAX_VALUE, assertThrows(LimitExceededException.class,
                () -> RegexParser.UNCONSTRAINED.read("a{2147483648}")).limit());
    }

    @Test
    void aPatternLongerThanTheLibraryReadsIsRefusedAsALimit() {
        assertEquals("[a-z]".repeat(204) + "abcd", RegexParser.UNCONSTRAINED.read("[a-z]".repeat(204) + "abcd"));
        LimitExceededException refused = assertThrows(LimitExceededException.class,
                () -> RegexParser.UNCONSTRAINED.read("[a-z]".repeat(204) + "abcde"));
        assertEquals("at most 1024 code points", refused.expected());
    }

    @Test
    void quantifierBoundsOutOfOrderStayASyntaxError() {
        assertThrows(AtomParseException.class, () -> RegexParser.UNCONSTRAINED.read("a{2,1}"));
    }

    @Test
    void writeRoundTripsThroughRead() {
        String written = RegexParser.UNCONSTRAINED.write(RegexParser.UNCONSTRAINED.read(token("[a-z]+")));
        assertEquals("[a-z]+", written);
    }

    /**
     * The unconstrained parser's own cited document. That this passes says nothing about whether a
     * {@code regex_type} body <em>resolved from a schema</em> carries the citation -- the constant is
     * hand-written here, so it is right by construction; {@code DefinitionResolverTest} covers the
     * binding.
     */
    @Test
    void citesRfc9485NotUriTypesRfc3986() {
        // regex_type => text_type & atom.specification & { spec: = "https://.../rfc9485" } --
        // the same atom.specification mixin uri_type composes, but a different cited RFC.
        assertEquals("https://www.rfc-editor.org/rfc/rfc9485", RegexParser.UNCONSTRAINED.constraints().spec());
    }
}
