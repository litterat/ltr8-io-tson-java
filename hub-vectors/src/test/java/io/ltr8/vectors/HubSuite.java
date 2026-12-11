package io.ltr8.vectors;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

/**
 * Reads an ltr8 hub's conformance suite, {@code conformance/cases/} of the hub's working tree, as the contract in its
 * {@code README.md} says, and judges every case with the module's own {@link Judge}. This holds what every hub's suite
 * shares; what a format reads, writes and refuses is the module's test's.
 *
 * <p>The hub is read from its working tree, not a pinned copy: until a library moves to its own repositories, its
 * hub's vectors and this module change together, and a pin would only lag them. A port reads a pinned copy once it is
 * the library's.
 *
 * <p>Each file of the suite is one test, which fails naming every case of it that failed and every fault of its shape,
 * and a last test gives the totals: a test a case would make thousands of tests and a report in which a failure is
 * hard to find.
 */
public final class HubSuite {

    /** Set, as a system property or in the environment, a hub that cannot be found fails rather than aborts. */
    public static final String REQUIRE = "LTR8_REQUIRE_HUB_VECTORS";

    /** The versions of the case format this reader reads. */
    public static final Set<Integer> READS = Set.of(2);

    private static final Pattern VERSION =
            Pattern.compile("^The cases are written to version ([0-9]+) of the case format\\.$", Pattern.MULTILINE);
    private static final String BEGIN = "<!-- common: begin -->";
    private static final Pattern NAME = Pattern.compile("[a-z0-9-]+(\\.[a-z0-9-]+)*");
    private static final Pattern OCTETS = Pattern.compile("([0-9a-f]{2})*");
    private static final BigInteger LARGEST = BigInteger.ONE.shiftLeft(53).subtract(BigInteger.ONE);
    private static final List<String> CASE_KEYS =
            List.of("id", "format", "options", "input", "octets", "value", "refused", "accepted", "written");

    private HubSuite() {
    }

    /**
     * What a hub's README lists for a format, which a case naming anything else breaches: each reason, read or
     * written, with whether it names an index where a text is read; and the constraints, those that are no option
     * being rules of the format's parser.
     */
    public record Format(Set<String> options, Map<String, Boolean> reasons, Set<String> constraints,
                         boolean whether) {

        public Format(Set<String> options, Map<String, Boolean> reasons, Set<String> constraints) {
            this(options, reasons, constraints, false);
        }

        /** A format that answers only whether a text is of it: {@code accepted} is a boolean, and only options refuse. */
        public static Format whether(Set<String> options) {
            return new Format(options, Map.of(), Set.of(), true);
        }
    }

    /** A refusal: exactly one of a reason, with an index or none, a constraint, and the options. */
    public record Refusal(String reason, Integer index, String constraint, boolean options) {
    }

    /**
     * A case, every key as the contract reads it. {@code input} is the text, {@code octets} the octets, {@code value}
     * and {@code accepted} the JSON as read, each null where the case does not hold it. A text within
     * {@code options}, {@code value} or {@code accepted} that the case writes as its code points is a {@code String}
     * here, a lone surrogate held as itself.
     */
    public record Case(String id, String format, Map<String, Object> options, String input, byte[] octets,
                       Object value, Refusal refused, Object accepted, String written) {

        /** The option's value, or null where the case does not set it. */
        public Object option(String name) {
            return options == null ? null : options.get(name);
        }

        /**
         * {@code index}, a UTF-16 index into {@code text}, as the code-point index a case states. An index outside the
         * text or inside a character raises, so that the case fails: it is never read as no index.
         */
        public static int codePoints(CharSequence text, int index) {
            if (index < 0 || index > text.length()) {
                throw new IllegalArgumentException("the index " + index + " is outside a text of " + text.length()
                        + " UTF-16 units");
            }
            if (index > 0 && index < text.length() && Character.isHighSurrogate(text.charAt(index - 1))
                    && Character.isLowSurrogate(text.charAt(index))) {
                throw new IllegalArgumentException("the index " + index + " is inside a character");
            }
            return Character.codePointCount(text, 0, index);
        }

        /** {@code index}, a code-point index into {@code text}, as the UTF-16 index Java reports. */
        public static int utf16(String text, int index) {
            return text.offsetByCodePoints(0, index);
        }

        /** {@code index}, a code-point index into {@code text}, as the index into its UTF-8 octets. */
        public static int utf8(String text, int index) {
            return text.substring(0, utf16(text, index)).getBytes(StandardCharsets.UTF_8).length;
        }
    }

    /** Judges one case against the module, answering what differed, empty where the case holds. */
    @FunctionalInterface
    public interface Judge {
        List<String> judge(Case c);
    }

    /**
     * Raised by a judge that cannot ask a case for want of {@code capability}. It is always a fault of the reader: a
     * case a declaration marks is skipped before it reaches the judge, so a skip the judge makes is one no declaration
     * covers.
     */
    public static final class Skip extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final String capability;

        public Skip(String capability) {
            super(capability, null, false, false);
            this.capability = capability;
        }

        public String capability() {
            return capability;
        }
    }

    private record Marked(Case c, List<String> marks) {
    }

    private record SuiteFile(String name, List<String> faults, List<Marked> cases) {
    }

    private static final class Totals {
        int files;
        int run;
        int passed;
        int failed;
        int faults;
        final Map<String, Integer> skipped = new TreeMap<>();
    }

    /**
     * The tests of every file of {@code hub}'s suite, each case judged by {@code judge} but those a capability in
     * {@code lacks} marks, which are skipped, and a last test of the totals. {@code lacks} is the port's declarations,
     * which the hub's {@code docs/differences.md} states. Aborts, through {@link Assumptions}, where the hub is not
     * found, unless {@link #REQUIRE} is set.
     */
    public static List<DynamicTest> tests(String hub, Map<String, Format> formats, Set<String> lacks, Judge judge) {
        return tests(hub, formats, c -> List.of(), lacks, judge);
    }

    /**
     * As {@link #tests(String, Map, Set, Judge)}, where {@code marks} answers the capabilities of the hub's own that a
     * case's content marks, as its README states them.
     */
    public static List<DynamicTest> tests(String hub, Map<String, Format> formats, Function<Case, List<String>> marks,
                                          Set<String> lacks, Judge judge) {
        long start = System.nanoTime();
        Path cases = casesDirectory(hub);
        String refused = version(cases);
        if (refused != null) {
            return List.of(dynamicTest(hub + "'s suite", () -> fail(refused)));
        }
        Map<String, String> ids = new HashMap<>();
        Totals totals = new Totals();
        List<DynamicTest> tests = new ArrayList<>();
        List<Path> files = suiteFiles(cases);
        List<String> faults = new ArrayList<>();
        int irregular = 0;
        Set<String> marked = new TreeSet<>();
        for (Path path : files) {
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                faults.add("fault of the suite: " + path.getFileName()
                        + " is named as a file of the suite and is no regular file");
                irregular++;
                continue;
            }
            SuiteFile file = read(path, formats, marks, ids);
            file.cases().forEach(m -> marked.addAll(m.marks()));
            tests.add(dynamicTest(file.name(), () -> run(file, lacks, judge, totals)));
        }
        for (String capability : new TreeSet<>(lacks)) {
            if (!marked.contains(capability)) {
                faults.add("fault of the reader: the port declares it lacks " + capability
                        + ", which marks no case of the suite");
            }
        }
        int expected = files.size() - irregular;
        tests.add(dynamicTest(hub + "'s suite", () -> {
            String report = hub + "'s suite at " + cases + ": " + totals.files + " files, "
                    + counts(totals.run, totals.passed, totals.skipped, totals.failed, totals.faults + faults.size())
                    + ", in " + String.format("%.2f", (System.nanoTime() - start) / 1e9) + " s";
            System.out.println(report);
            // A run that filtered out a file's test would otherwise total a part of the suite as the whole.
            if (totals.files != expected || totals.failed > 0 || totals.faults > 0 || !faults.isEmpty()
                    || totals.run == 0) {
                fail(report + (totals.files != expected ? " of the " + expected + " the suite holds" : "")
                        + (faults.isEmpty() ? "" : "\n  " + String.join("\n  ", faults))
                        + (totals.run == 0 ? "\n  fault of the suite: no case in any file" : ""));
            }
        }));
        return tests;
    }

    /**
     * The hub's {@code conformance/cases/}: where the system property {@code ltr8.hub.<name>} or the environment
     * variable {@code LTR8_HUB_<NAME>} names the hub, else in the directory {@code ltr8.hubs} or {@code LTR8_HUBS}
     * names, else beside the root of this repository.
     */
    static Path casesDirectory(String hub) {
        String name = hub.substring("ltr8-".length());
        String named = setting("ltr8.hub." + name, "LTR8_HUB_" + name.toUpperCase().replace('-', '_'));
        String parent = setting("ltr8.hubs", "LTR8_HUBS");
        Path root = repositoryRoot();
        Path where = named != null ? Path.of(named) : parent != null ? Path.of(parent).resolve(hub)
                : root == null ? null : root.toAbsolutePath().getParent().resolve(hub);
        Path cases = where == null ? null : where.resolve("conformance").resolve("cases");
        if (cases == null || !Files.isDirectory(cases)) {
            String missing = hub + "'s suite is not at " + cases + ": set ltr8.hub." + name + " or LTR8_HUB_"
                    + name.toUpperCase().replace('-', '_') + " to the hub's checkout, or LTR8_HUBS to the directory"
                    + " holding the hubs";
            if (setting(REQUIRE.toLowerCase().replace('_', '.'), REQUIRE) != null) {
                fail(missing + ", which " + REQUIRE + " requires");
            }
            Assumptions.abort(missing);
        }
        return cases;
    }

    /**
     * Why the suite is refused for the version of the case format its README states, or null where this reader reads
     * it. The line stands before the contract, so a version quoted within the contract is never read as the suite's.
     */
    static String version(Path cases) {
        String readme;
        try {
            readme = Files.readString(cases.resolve("README.md"), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "fault of the suite: " + cases + " holds no README.md stating the version of the case format;"
                    + " this reader reads version " + reads();
        }
        int begin = readme.indexOf(BEGIN);
        Matcher stated = VERSION.matcher(begin < 0 ? readme : readme.substring(0, begin));
        if (!stated.find()) {
            return "fault of the suite: its README states no version of the case format; this reader reads version "
                    + reads();
        }
        int found = Integer.parseInt(stated.group(1));
        return READS.contains(found) ? null : "fault of the suite: it is written to version " + found
                + " of the case format; this reader reads version " + reads();
    }

    private static String reads() {
        return String.join(", ", new TreeSet<>(READS).stream().map(String::valueOf).toList());
    }

    private static String setting(String property, String variable) {
        String value = System.getProperty(property);
        if (value == null || value.isEmpty()) {
            value = System.getenv(variable);
        }
        return value == null || value.isEmpty() ? null : value;
    }

    /** The nearest directory up from the working one that holds {@code settings.gradle.kts}. */
    private static Path repositoryRoot() {
        for (Path at = Path.of("").toAbsolutePath(); at != null; at = at.getParent()) {
            if (Files.isRegularFile(at.resolve("settings.gradle.kts"))) {
                return at;
            }
        }
        return null;
    }

    private static List<Path> suiteFiles(Path cases) {
        try (Stream<Path> listing = Files.list(cases)) {
            List<Path> files = listing.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList();
            if (files.isEmpty()) {
                fail("fault of the suite: " + cases + " holds no .json file");
            }
            return files;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void run(SuiteFile file, Set<String> lacks, Judge judge, Totals totals) {
        List<String> failures = new ArrayList<>();
        List<String> faults = new ArrayList<>();
        faults.addAll(file.faults().stream().map(fault -> "fault of the suite: " + fault).toList());
        Map<String, Integer> skipped = new TreeMap<>();
        int passed = 0;
        int run = 0;
        for (Marked m : file.cases()) {
            List<String> lacked = m.marks().stream().filter(lacks::contains).toList();
            if (!lacked.isEmpty()) {
                lacked.forEach(capability -> skipped.merge(capability, 1, Integer::sum));
                continue;
            }
            run++;
            List<String> differences;
            try {
                differences = judge.judge(m.c());
            } catch (Skip e) {
                faults.add("fault of the reader: " + m.c().id() + " skipped for want of " + e.capability()
                        + ", which no declaration of the port marks it for");
                continue;
            } catch (RuntimeException | StackOverflowError e) {
                differences = List.of("judging raised " + e);
            }
            if (differences.isEmpty()) {
                passed++;
            } else {
                failures.add(m.c().id() + ": " + String.join("; ", differences));
            }
        }
        totals.files++;
        totals.run += run;
        totals.passed += passed;
        totals.failed += failures.size();
        totals.faults += faults.size();
        skipped.forEach((capability, n) -> totals.skipped.merge(capability, n, Integer::sum));
        if (!faults.isEmpty() || !failures.isEmpty()) {
            StringBuilder report = new StringBuilder(file.name() + ": "
                    + counts(run, passed, skipped, failures.size(), faults.size()));
            for (String fault : faults) {
                report.append("\n  ").append(fault);
            }
            for (String failure : failures) {
                report.append("\n  ").append(failure);
            }
            fail(report.toString());
        }
    }

    private static String counts(int run, int passed, Map<String, Integer> skipped, int failed, int faults) {
        int skips = skipped.values().stream().mapToInt(Integer::intValue).sum();
        return run + " cases run, " + passed + " passed, " + skips + " skipped"
                + (skipped.isEmpty() ? "" : " " + skipped) + ", " + failed + " failed, " + faults + " faults";
    }

    // Reading the shape of a file

    private static SuiteFile read(Path path, Map<String, Format> formats, Function<Case, List<String>> marks,
                                  Map<String, String> ids) {
        String name = path.getFileName().toString();
        List<String> faults = new ArrayList<>();
        List<Marked> cases = new ArrayList<>();
        SuiteFile file = new SuiteFile(name, faults, cases);
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            faults.add("the file is not UTF-8");
            return file;
        }
        asciiAlone(bytes, faults);
        Object top;
        try {
            top = Json.parse(text);
        } catch (IllegalArgumentException e) {
            faults.add("the file is not JSON: " + e.getMessage());
            return file;
        }
        if (!(top instanceof Map<?, ?> object)) {
            faults.add("the file is " + kind(top) + ", not an object");
            return file;
        }
        keys(object, Set.of("family", "about", "cases"), Set.of(), "the file", faults);
        String family = name.substring(0, name.length() - ".json".length());
        if (object.containsKey("family") && !family.equals(object.get("family"))) {
            faults.add("its family is " + describe(object.get("family")) + ", not \"" + family + "\", its name");
        }
        if (object.containsKey("about") && !(object.get("about") instanceof String)) {
            faults.add("its about is " + kind(object.get("about")) + ", not a string");
        }
        if (!(object.get("cases") instanceof List<?> elements)) {
            faults.add("its cases is " + kind(object.get("cases")) + ", not an array");
            return file;
        }
        for (int i = 0; i < elements.size(); i++) {
            Marked c = readCase(elements.get(i), "cases[" + i + "]", family, name, formats, marks, ids, faults);
            if (c != null) {
                cases.add(c);
            }
        }
        return file;
    }

    private static void asciiAlone(byte[] bytes, List<String> faults) {
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] != '\n' && (bytes[i] < 0x20 || bytes[i] > 0x7E)) {
                faults.add(String.format("byte 0x%02X at offset %d is neither printable ASCII nor a line feed",
                        bytes[i] & 0xFF, i));
                return;
            }
        }
    }

    /** The case, or null when it has a fault, which is added to {@code faults} and leaves it unjudged. */
    private static Marked readCase(Object value, String where, String family, String file, Map<String, Format> formats,
                                   Function<Case, List<String>> hubMarks, Map<String, String> ids,
                                   List<String> faults) {
        if (!(value instanceof Map<?, ?> raw)) {
            faults.add(where + " is " + kind(value) + ", not an object");
            return null;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> object = (Map<String, Object>) raw;
        int before = faults.size();
        if (object.get("id") instanceof String id) {
            where = where + " (" + id + ")";
            if (!id.startsWith(family + ".") || !NAME.matcher(id.substring(family.length() + 1)).matches()) {
                faults.add(where + ": its id is not of the form " + family + ".NAME");
            }
            String first = ids.putIfAbsent(id, file);
            if (first != null) {
                faults.add(where + ": the id appears twice in the suite, the first time in " + first);
            }
        }
        keys(object, Set.of("id", "format"), Set.copyOf(CASE_KEYS), where, faults);
        noNull(object, where, faults);
        Format format = object.get("format") instanceof String f ? formats.get(f) : null;
        if (format == null) {
            faults.add(where + ": its format " + describe(object.get("format")) + " is not the hub's");
            return null;
        }
        boolean[] codePoints = {false};
        Map<String, Object> options = null;
        if (object.containsKey("options")) {
            if (texts(object.get("options"), where + ": its options", codePoints, faults) instanceof Map<?, ?> given
                    && !given.isEmpty()) {
                @SuppressWarnings("unchecked")
                Map<String, Object> named = (Map<String, Object>) given;
                options = named;
                for (String option : new TreeSet<>(options.keySet())) {
                    if (!format.options().contains(option)) {
                        faults.add(where + ": its format has no option \"" + option + "\"");
                    }
                }
            } else {
                faults.add(where + ": its options is no object of at least one option");
            }
        }
        List<String> subjects = Stream.of("input", "octets", "value").filter(object::containsKey).toList();
        List<String> answers = Stream.of("refused", "accepted", "written").filter(object::containsKey).toList();
        if (subjects.size() > 1) {
            faults.add(where + " holds " + subjects + ", of which at most one is allowed");
        } else if (subjects.isEmpty() ? !answers.equals(List.of("refused"))
                : subjects.contains("value") ? answers.size() != 1 || answers.contains("accepted")
                : !answers.equals(List.of("refused")) && !answers.equals(List.of("accepted"))
                        && !answers.equals(List.of("accepted", "written"))) {
            faults.add(where + " holds " + subjects + " with " + answers + ", which the contract does not admit");
        }
        String input = object.containsKey("input") ? text(object.get("input"), where + ": its input", faults) : null;
        byte[] octets = null;
        if (object.containsKey("octets")) {
            if (object.get("octets") instanceof String hex && OCTETS.matcher(hex).matches()) {
                octets = HexFormat.of().parseHex(hex);
            } else {
                faults.add(where + ": its octets is no lower-case base16");
            }
        }
        Refusal refused = object.containsKey("refused") ? refusal(object.get("refused"), format, options,
                object.containsKey("value"), where + ": its refused", faults) : null;
        if (refused != null && refused.options() != subjects.isEmpty()) {
            faults.add(where + ": options are refused exactly in a case of no input, octets or value");
        }
        String written = object.containsKey("written") ? text(object.get("written"), where + ": its written", faults)
                : null;
        Object subject = texts(object.get("value"), where + ": its value", codePoints, faults);
        Object accepted = texts(object.get("accepted"), where + ": its accepted", codePoints, faults);
        if (format.whether()) {
            if (refused != null && !refused.options()) {
                faults.add(where + ": its format answers whether, and refuses nothing but options");
            }
            if (object.containsKey("accepted") && !(accepted instanceof Boolean)) {
                faults.add(where + ": its format answers whether, and its accepted is no boolean");
            }
        }
        if (faults.size() > before) {
            return null;
        }
        Case c = new Case((String) object.get("id"), (String) object.get("format"), options, input, octets, subject,
                refused, accepted, written);
        List<String> marks = new ArrayList<>();
        if (octets != null) {
            marks.add("octets");
        }
        if (codePoints[0] || object.get("input") instanceof List<?> || object.get("written") instanceof List<?>) {
            marks.add("lone_surrogates");
        }
        if (object.containsKey("value") && refused != null && refused.reason() != null) {
            marks.add(refused.reason());
        }
        marks.addAll(hubMarks.apply(c));
        return new Marked(c, List.copyOf(marks));
    }

    /**
     * {@code value} with each text it holds written as code points read to a {@code String}, every string and every such
     * array held to the contract's text. An array of integers one of which is a surrogate is a text, which no shape a
     * hub gives a value holds otherwise; {@code codePoints[0]} is set where one is found.
     */
    private static Object texts(Object value, String where, boolean[] codePoints, List<String> faults) {
        if (value instanceof String) {
            return text(value, where, faults);
        }
        if (value instanceof List<?> list) {
            boolean surrogate = !list.isEmpty() && list.stream().allMatch(BigInteger.class::isInstance)
                    && list.stream().map(BigInteger.class::cast).anyMatch(n -> n.signum() >= 0
                            && n.compareTo(BigInteger.valueOf(0xD800)) >= 0
                            && n.compareTo(BigInteger.valueOf(0xDFFF)) <= 0);
            if (surrogate) {
                codePoints[0] = true;
                return text(value, where, faults);
            }
            List<Object> out = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                out.add(texts(list.get(i), where + "[" + i + "]", codePoints, faults));
            }
            return out;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put((String) k, texts(v, where + "." + k, codePoints, faults)));
            return out;
        }
        return value;
    }

    private static Refusal refusal(Object value, Format format, Map<String, Object> options, boolean written,
                                   String where, List<String> faults) {
        if (!(value instanceof Map<?, ?> object)) {
            faults.add(where + " is " + kind(value) + ", not an object");
            return null;
        }
        keys(object, Set.of(), Set.of("reason", "index", "constraint", "options"), where, faults);
        if (object.get("reason") instanceof String reason) {
            Boolean indexed = format.reasons().get(reason);
            if (indexed == null) {
                faults.add(where + ": its format has no reason \"" + reason + "\"");
                return null;
            }
            // A value has no position, so a writer's refusal names none whatever the reason names when read.
            indexed &= !written;
            Object index = object.get("index");
            if (indexed != (index != null) || object.size() != (indexed ? 2 : 1)) {
                faults.add(where + ": the reason " + reason + " names " + (indexed ? "an index" : "no index")
                        + ", and nothing else");
                return null;
            }
            if (index != null && !(index instanceof BigInteger n && n.signum() >= 0 && n.compareTo(LARGEST) <= 0)) {
                faults.add(where + ": its index is " + describe(index) + ", not an integer of zero or more");
                return null;
            }
            return new Refusal(reason, index == null ? null : ((BigInteger) index).intValueExact(), null, false);
        }
        if (object.get("constraint") instanceof String constraint && object.size() == 1) {
            // A constraint that is no option of the format is a rule its parser holds every value to.
            boolean option = format.options().contains(constraint);
            if (!format.constraints().contains(constraint)
                    || option && (options == null || !options.containsKey(constraint))) {
                faults.add(where + ": the constraint \"" + constraint + "\" is neither one of the case's options nor"
                        + " a rule of its format");
                return null;
            }
            return new Refusal(null, null, constraint, false);
        }
        if (Boolean.TRUE.equals(object.get("options")) && object.size() == 1) {
            return new Refusal(null, null, null, true);
        }
        faults.add(where + " holds none of a reason, a constraint and the options");
        return null;
    }

    /** A text value: a string with no lone surrogate, or, exactly when the text holds one, its code points. */
    private static String text(Object value, String where, List<String> faults) {
        if (value instanceof String s) {
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                    i++;
                } else if (Character.isSurrogate(c)) {
                    faults.add(String.format("%s is a string holding the lone surrogate U+%04X", where, (int) c));
                    return null;
                }
            }
            return s;
        }
        if (!(value instanceof List<?> list)) {
            faults.add(where + " is " + kind(value) + ", neither a string nor an array of code points");
            return null;
        }
        int[] codePoints = new int[list.size()];
        boolean lone = false;
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof BigInteger n) || n.signum() < 0 || n.compareTo(BigInteger.valueOf(0x10FFFF)) > 0) {
                faults.add(where + "[" + i + "] is " + describe(list.get(i)) + ", not a code point");
                return null;
            }
            codePoints[i] = n.intValue();
            if (i > 0 && Character.isHighSurrogate((char) codePoints[i - 1]) && codePoints[i - 1] <= 0xFFFF
                    && Character.isLowSurrogate((char) codePoints[i]) && codePoints[i] <= 0xFFFF) {
                faults.add(where + " holds a high surrogate followed by a low one");
                return null;
            }
            lone |= codePoints[i] >= 0xD800 && codePoints[i] <= 0xDFFF;
        }
        if (!lone) {
            faults.add(where + " is an array holding no lone surrogate, which is written as a string");
            return null;
        }
        return new String(codePoints, 0, codePoints.length);
    }

    private static void noNull(Object value, String where, List<String> faults) {
        if (value == Json.NULL) {
            faults.add(where + " is null, which the contract never holds");
        } else if (value instanceof Map<?, ?> map) {
            map.forEach((k, v) -> noNull(v, where + "." + k, faults));
        } else if (value instanceof List<?> list) {
            list.forEach(v -> noNull(v, where, faults));
        } else if (value instanceof BigInteger n && n.abs().compareTo(LARGEST) > 0) {
            faults.add(where + " holds an integer beyond 2^53 - 1");
        } else if (value instanceof Number && !(value instanceof BigInteger)) {
            faults.add(where + " holds a number that is no integer");
        }
    }

    private static void keys(Map<?, ?> object, Set<String> required, Set<String> optional, String where,
                             List<String> faults) {
        for (Object key : new TreeSet<>(object.keySet().stream().map(String.class::cast).toList())) {
            if (!required.contains(key) && !optional.contains(key)) {
                faults.add(where + " has the unknown key \"" + key + "\"");
            }
        }
        for (String key : new TreeSet<>(required)) {
            if (!object.containsKey(key)) {
                faults.add(where + " has no key \"" + key + "\"");
            }
        }
    }

    // Values, for a module's judge

    /** The JSON value as an int, which the judge's caller has read from a case the contract admits. */
    public static int integer(Object value) {
        return ((BigInteger) value).intValueExact();
    }

    /** The JSON value as a long. */
    public static long longValue(Object value) {
        return ((BigInteger) value).longValueExact();
    }

    /** A difference worded for a report: what was expected, and what the module answered. */
    public static String differs(String what, Object expected, Object actual) {
        return what + " " + describe(actual) + ", expected " + describe(expected);
    }

    /** The answer a refusing entry point should have given, worded for a report. */
    public static String expected(Refusal refused) {
        return refused.options() ? "the options refused" : refused.constraint() != null
                ? "the constraint " + refused.constraint() : "the reason " + refused.reason()
                + (refused.index() == null ? "" : " at " + refused.index());
    }

    // Showing values in the report

    private static String kind(Object value) {
        if (value instanceof Map<?, ?>) {
            return "an object";
        } else if (value instanceof List<?>) {
            return "an array";
        } else if (value instanceof String) {
            return "a string";
        } else if (value instanceof BigInteger) {
            return "an integer";
        } else if (value instanceof Number) {
            return "a number with a fraction or an exponent";
        } else if (value instanceof Boolean) {
            return "a boolean";
        }
        return value == Json.NULL ? "null" : "nothing";
    }

    /** {@code value} for a report: a string in double quotes, ASCII alone, anything else as it prints. */
    public static String describe(Object value) {
        if (value instanceof String s) {
            return show(s);
        }
        if (value instanceof byte[] octets) {
            return HexFormat.of().formatHex(octets);
        }
        return value == null ? "nothing" : String.valueOf(value);
    }

    /** {@code s} in double quotes, every character but printable ASCII as {@code \}{@code uXXXX}: a report is ASCII. */
    public static String show(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < s.length() && i < 200; i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') {
                out.append('\\').append(c);
            } else if (c >= 0x20 && c <= 0x7E) {
                out.append(c);
            } else {
                out.append(String.format("\\u%04X", (int) c));
            }
        }
        return out.append(s.length() > 200 ? "...\"" : "\"").toString();
    }
}
