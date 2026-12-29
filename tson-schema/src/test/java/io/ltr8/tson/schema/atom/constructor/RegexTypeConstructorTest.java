package io.ltr8.tson.schema.atom.constructor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.schema.TextReads;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.RegexTypeConstructor.RegexAtom;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.units.Quote;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RegexTypeConstructorTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private static final String LONGEST = "[a-z]".repeat(204) + "abcd";

    /** A caller's own value class, read and written through the atom. */
    record Pattern(String source) {
    }

    private static RegexAtom regex(RegexType definition) {
        return (RegexAtom) VOCABULARY.constructor(RegexType.class).orElseThrow().construct(definition);
    }

    /** A regex whose text facets bound and fold it. */
    private static RegexType faceted() {
        return new RegexType(RegexType.UNCONSTRAINED.spec(), Optional.empty(), Optional.of(6L), Optional.empty(),
                Optional.of("[^0-9]*"), Optional.empty(), Normalization.NFKC_CASEFOLD);
    }

    private static String noIRegexp(String text, String reason) {
        return "AtomParseException: " + Quote.of(text) + " is not a valid I-Regexp (RFC 9485): " + reason
                + " | an I-Regexp pattern";
    }

    private static String pastALimit(String what, String expected, int limit) {
        return "LimitExceededException: a regex past what this processor reads (" + what + ", " + expected
                + "); the document is not being judged | " + expected + " | " + limit;
    }

    private static String longerThanSix(String text) {
        return "AtomValidationException: " + Quote.of(text) + " is " + text.codePointCount(0, text.length())
                + " characters, more than the maximum 6 | at most 6 characters";
    }

    /**
     * Each text with what the unconstrained regex and {@link #faceted()} read it to: valid, outside the grammar,
     * outside I-Regexp's subset, past each limit of the library, and judged by the facets.
     */
    private static final List<String[]> TABLE = List.of(
            new String[] {"[a-z]+", "String [a-z]+", "String [a-z]+"},
            new String[] {"[a-z", noIRegexp("[a-z", "unterminated character class (at position 0)"),
                    noIRegexp("[a-z", "unterminated character class (at position 0)")},
            new String[] {"(?<year>[0-9]{4})",
                    noIRegexp("(?<year>[0-9]{4})", "unexpected character where an atom was expected (at position 1)"),
                    longerThanSix("(?<year>[0-9]{4})")},
            new String[] {"\\d+", noIRegexp("\\d+", "invalid I-Regexp escape (at position 0)"),
                    noIRegexp("\\d+", "invalid I-Regexp escape (at position 0)")},
            new String[] {"a{200000}", pastALimit("pattern expands to too many states to compile",
                    "at most 200000 instructions expanded", 200_000), longerThanSix("a{200000}")},
            new String[] {"(".repeat(1_001), pastALimit("groups are nested too deeply",
                    "at most 1000 groups open at once", 1_000), longerThanSix("(".repeat(1_001))},
            new String[] {"a{2147483648}", pastALimit("quantifier is too large",
                    "at most 2147483647 as a quantifier's count", Integer.MAX_VALUE), longerThanSix("a{2147483648}")},
            new String[] {LONGEST, "String " + LONGEST, longerThanSix(LONGEST)},
            new String[] {LONGEST + "e", "LimitExceededException: a regex longer than this processor reads (1024 code "
                    + "points); the document is not being judged | at most 1024 code points | 1024",
                    longerThanSix(LONGEST + "e")},
            new String[] {"a{2,1}", noIRegexp("a{2,1}", "quantifier bounds are out of order (at position 1)"),
                    "AtomValidationException: \"a{2,1}\" does not match the required pattern [^0-9]* | matching [^0-9]*"},
            new String[] {"", "String ", "String "},
            new String[] {"caf" + "e\u0301", "String caf" + "e\u0301", "String caf\u00e9"},
            new String[] {"CAF\u00c9", "String CAF\u00c9", "String caf\u00e9"},
            new String[] {"abcdefghij", "String abcdefghij", longerThanSix("abcdefghij")},
            new String[] {"a\nb(", noIRegexp("a\nb(", "expected a closing parenthesis (at position 3)"),
                    noIRegexp("a\nb(", "expected a closing parenthesis (at position 3)")},
            new String[] {"(" + "a".repeat(1_000), noIRegexp("(" + "a".repeat(1_000),
                    "expected a closing parenthesis (at position 0)"), longerThanSix("(" + "a".repeat(1_000))});

    @Test
    void everyTextReadsToItsValueOrItsRefusal() throws AtomBindException {
        List<RegexAtom> atoms = List.of(regex(RegexType.UNCONSTRAINED), regex(faceted()));
        for (String[] row : TABLE) {
            String text = row[0];
            for (int i = 0; i < atoms.size(); i++) {
                RegexAtom atom = atoms.get(i);
                assertEquals(row[i + 1], Outcome.of(() -> atom.read(text)), text);
                assertEquals(row[i + 1], Outcome.of(TextReads.bind(atom, String.class), text), text);
            }
        }
    }

    @Test
    void anIRegexpReadsToItsText() {
        assertEquals("[a-z]+", regex(RegexType.UNCONSTRAINED).read("[a-z]+"));
    }

    /** I-Regexp's grammar, through {@code ltr8-iregex}: what {@code java.util.regex} admits beyond it is refused. */
    @Test
    void aTextOutsideTheGrammarOrTheSubsetIsAParseFailure() {
        for (String text : List.of("[a-z", "(?<year>[0-9]{4})", "\\d+", "a{2,1}")) {
            assertThrows(AtomParseException.class, () -> regex(RegexType.UNCONSTRAINED).read(text), text);
        }
    }

    /** An I-Regexp past the library's limits is §9.1's refusal, never a verdict on the pattern. */
    @Test
    void aPatternPastALimitIsRefusedAsALimit() {
        RegexAtom regex = regex(RegexType.UNCONSTRAINED);
        LimitExceededException expanding = assertThrows(LimitExceededException.class, () -> regex.read("a{200000}"));
        assertEquals(200_000, expanding.limit());
        assertEquals("at most 200000 instructions expanded", expanding.expected());
        // Left open: the 1,001st group is refused before the end is read, and closed it would pass the length.
        assertEquals(1_000, assertThrows(LimitExceededException.class, () -> regex.read("(".repeat(1_001))).limit());
        assertEquals(Integer.MAX_VALUE,
                assertThrows(LimitExceededException.class, () -> regex.read("a{2147483648}")).limit());
        assertEquals(LONGEST, regex.read(LONGEST));
        assertEquals("at most 1024 code points",
                assertThrows(LimitExceededException.class, () -> regex.read(LONGEST + "e")).expected());
    }

    @Test
    void aRefusedRegexIsQuotedOnOneLineAndToItsBound() {
        String feed = assertThrows(AtomParseException.class, () -> regex(RegexType.UNCONSTRAINED).read("a\nb("))
                .getMessage();
        assertTrue(feed.startsWith("\"a\\u000Ab(\" is not a valid I-Regexp (RFC 9485): "), feed);
        assertFalse(feed.contains("\n"), feed);
        String open = assertThrows(AtomParseException.class,
                () -> regex(RegexType.UNCONSTRAINED).read("(" + "a".repeat(1_000))).getMessage();
        assertTrue(open.startsWith("\"(" + "a".repeat(39) + "...\" is not a valid I-Regexp (RFC 9485): "), open);
        assertTrue(open.length() < 400, open);
    }

    @Test
    void aPatternIsWrittenAsItIs() throws Throwable {
        RegexAtom regex = regex(RegexType.UNCONSTRAINED);
        for (String pattern : List.of("[a-z]+", "[a-z")) {
            StringBuilder sink = new StringBuilder();
            regex.bindWriterTo(String.class).invokeExact(sink, pattern);
            assertEquals(pattern, sink.toString());
        }
        StringBuilder sink = new StringBuilder();
        regex.write(sink, regex.read("[a-z]+"));
        assertEquals("[a-z]+", sink.toString());
    }

    /** {@code regex_type} composes {@code atom.specification} as {@code uri_type} does, citing another RFC. */
    @Test
    void citesRfc9485NotUriTypesRfc3986() {
        assertEquals("https://www.rfc-editor.org/rfc/rfc9485", regex(RegexType.UNCONSTRAINED).definition().spec());
    }

    @Test
    void theFactsAreTheKernels() {
        RegexAtom atom = regex(RegexType.UNCONSTRAINED);
        assertSame(String.class, atom.naturalType());
        assertEquals(Set.of(String.class), atom.readTypes());
        assertEquals(Set.of(String.class), atom.writeTypes());
        assertEquals(AtomCarriage.STRING, atom.carriage());
    }

    @Test
    void membershipIsTheReadsJudgementOfAValueInTheForm() {
        RegexAtom atom = regex(faceted());
        assertTrue(atom.contains("[a-z]+"));
        assertFalse(atom.contains("[a-z"));
        assertFalse(atom.contains("[A-Z]"), "a value not in the form is no member");
        assertFalse(atom.contains("[0-9]+"));
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> atom.read("abcdefghij"));
        AtomValidationException value = assertThrows(AtomValidationException.class,
                () -> atom.validate("abcdefghij"));
        assertEquals(read.getMessage(), value.getMessage());
        assertEquals(read.expected(), value.expected());
        RegexAtom plain = regex(RegexType.UNCONSTRAINED);
        assertEquals(plain.identity("caf" + "e\u0301"), plain.identity("caf\u00e9"));
    }

    @Test
    void aPatternFacetNoIRegexIsAnInvariantBroken() {
        RegexType broken = new RegexType(RegexType.UNCONSTRAINED.spec(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of("[a-"), Optional.empty(), Normalization.NONE);
        assertThrows(IllegalStateException.class, () -> regex(broken));
    }

    @Test
    void aCallersClassIsBoundOnItsLibraryAndNotTheKernels() throws Throwable {
        TsonLibrary.Builder kernel = TsonKernel.builder();
        kernel.constructor(RegexTypeConstructor.class)
                .reads(Pattern.class, (atom, text, begin, end) -> new Pattern(atom.read(text.subSequence(begin, end))))
                .writes(Pattern.class, (atom, sink, pattern) -> atom.write(sink, pattern.source()));
        TsonLibrary patterns = kernel.build();

        RuntimeAtom<?, ?> atom = patterns.atoms().constructors().construct(RegexType.UNCONSTRAINED);
        assertEquals(new Pattern("a+"), (Pattern) TextReads.bind(atom, Pattern.class).invokeExact((CharSequence) "a+"));
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(Pattern.class).invokeExact(sink, new Pattern("b*"));
        assertEquals("b*", sink.toString());

        assertThrows(AtomBindException.class, () -> TextReads.bind(regex(RegexType.UNCONSTRAINED), Pattern.class));
    }
}
