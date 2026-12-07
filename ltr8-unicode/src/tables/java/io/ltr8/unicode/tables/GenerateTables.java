/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.unicode.tables;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Writes every table {@code io.ltr8.unicode} carries from the Unicode data files, one directory per version.
 *
 * <p>UTS #39's two files change between versions for characters that already existed, so each version's tables
 * are a generated holder class of their own, {@code Confusables<major>_<minor>} and {@code Allowed<major>_<minor>},
 * named for the oldest version that has them; a version whose table equals an older one's shares that holder, and
 * {@code Uts39Tables} maps each version to its holders. Every other table differs between versions only at newly
 * assigned code points, so it is written once, from the newest version, into the body of its array between the
 * declaration line and the closing {@code };}. Reads no property from the running JDK, so a table is the files'
 * whatever the JDK's Unicode version.
 *
 * <p>{@code VersionDetection} recognises the JDK's Unicode version by General_Category over every code point, so for
 * each version this writes the fingerprint of its {@code DerivedGeneralCategory.txt}, the hash
 * {@code VersionDetection.fingerprint} computes over {@link Character#getType(int)}, and the code points it assigns
 * that the version before it does not.
 *
 * <p>Arguments: the directory holding a directory of files per version, and the directory holding the package's
 * sources.
 */
public final class GenerateTables {

    /**
     * U+2E2F VERTICAL TILDE. {@link Character#isUnicodeIdentifierStart} and {@code Part} are documented as
     * {@code ID_Start} and {@code ID_Continue} plus this one character, kept for compatibility though it is
     * Pattern_Syntax, so {@code Xid}, which subtracts its two lists from the JDK's sets, must subtract it as well.
     */
    private static final int JDK_IDENTIFIER_EXTRA = 0x2E2F;

    /** A class-file string constant is at most 65,535 bytes; the table is ASCII, so a byte is a character. */
    private static final int CHUNK = 60_000;

    private static final int LINE = 125;

    private static final Pattern HOLDER = Pattern.compile("(Confusables|Allowed)\\d+_\\d+\\.java");

    private GenerateTables() {
    }

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args[0]);
        Path sources = Path.of(args[1]);
        List<String> versions;
        try (Stream<Path> dirs = Files.list(root)) {
            versions = dirs.filter(Files::isDirectory).map(dir -> dir.getFileName().toString())
                    .sorted(Comparator.comparing(GenerateTables::numeric, Arrays::compare)).toList();
        }
        Path ucd = root.resolve(versions.getLast());

        UcdFile core = UcdFile.read(ucd.resolve("DerivedCoreProperties.txt"));
        BitSet notXidStart = difference(core.where(1, "ID_Start"), core.where(1, "XID_Start"));
        notXidStart.set(JDK_IDENTIFIER_EXTRA);
        BitSet notXidContinue = difference(core.where(1, "ID_Continue"), core.where(1, "XID_Continue"));
        notXidContinue.set(JDK_IDENTIFIER_EXTRA);
        write(sources.resolve("Xid.java"),
                array("int[] NOT_XID_START", ints(notXidStart.stream().toArray())),
                array("int[] NOT_XID_CONTINUE", ints(notXidContinue.stream().toArray())));
        BitSet ignorable = core.where(1, "Default_Ignorable_Code_Point");
        write(sources.resolve("NfkcCasefold.java"), array("int[] DEFAULT_IGNORABLE", ints(ranges(ignorable))));

        UcdFile shaping = UcdFile.read(ucd.resolve("ArabicShaping.txt"));
        BitSet dual = shaping.where(2, "D");
        BitSet transparent = shaping.where(2, "T");
        BitSet otherwise = difference(shaping.listed(), transparent);
        UcdFile category = UcdFile.read(ucd.resolve("DerivedGeneralCategory.txt"));
        // ArabicShaping.txt's default for a code point it does not list: Mn, Me and Cf are Transparent.
        BitSet byDefault = union(category.where(1, "Mn"), category.where(1, "Me"), category.where(1, "Cf"));
        UcdFile combining = UcdFile.read(ucd.resolve("DerivedCombiningClass.txt"));
        BitSet nonzero = difference(combining.listed(), combining.where(1, "0"));
        BitSet vowelDependent = UcdFile.read(ucd.resolve("IndicSyllabicCategory.txt")).where(1, "Vowel_Dependent");
        write(sources.resolve("JoiningControls.java"),
                array("int[] LEFT_JOINING", ints(ranges(union(dual, shaping.where(2, "L"))))),
                array("int[] RIGHT_JOINING", ints(ranges(union(dual, shaping.where(2, "R"))))),
                array("int[] TRANSPARENT_ADDED", ints(ranges(difference(transparent, byDefault)))),
                array("int[] TRANSPARENT_REMOVED", ints(ranges(intersection(otherwise, byDefault)))),
                array("int[] VIRAMA", ints(ranges(combining.where(1, "9")))),
                array("int[] NONZERO_COMBINING", ints(ranges(nonzero))),
                array("int[] VOWEL_DEPENDENT", ints(ranges(vowelDependent))));

        Map<String, List<String>> confusables = new LinkedHashMap<>();
        Map<String, List<String>> allowed = new LinkedHashMap<>();
        List<Map<Integer, String>> mappings = new ArrayList<>();
        List<BitSet> sets = new ArrayList<>();
        for (String version : versions) {
            Path dir = root.resolve(version);
            Map<Integer, String> mapping = UcdFile.read(dir.resolve("confusables.txt")).mapping(0, null, 1);
            share(confusables, mappings, mapping, "Confusables", version);
            share(allowed, sets, UcdFile.read(dir.resolve("IdentifierStatus.txt")).where(1, "Allowed"), "Allowed",
                    version);
        }
        Set<String> holders = new HashSet<>();
        int i = 0;
        for (Map.Entry<String, List<String>> holder : confusables.entrySet()) {
            Map<Integer, String> mapping = mappings.get(i++);
            String about = "{@code confusables.txt} of Unicode " + versionList(holder.getValue()) + ": "
                    + String.format("%,d", mapping.size()) + " mappings.";
            List<String> body = new ArrayList<>();
            body.add("    static final Map<Integer, String> MAPPING = Uts39Tables.parseConfusables(");
            body.addAll(confusables(mapping));
            writeHolder(sources, holder.getKey(), about, List.of("java.util.Map"), body);
            holders.add(holder.getKey() + ".java");
        }
        i = 0;
        for (Map.Entry<String, List<String>> holder : allowed.entrySet()) {
            BitSet set = sets.get(i++);
            int[] ranges = ranges(set);
            String about = "{@code Identifier_Status=Allowed} in {@code IdentifierStatus.txt} of Unicode "
                    + versionList(holder.getValue()) + ": " + String.format("%,d", set.cardinality())
                    + " code points in " + String.format("%,d", ranges.length / 2) + " ranges.";
            List<String> body = new ArrayList<>();
            body.add("    /** Flattened inclusive ranges, ascending: {@code [lo0, hi0, lo1, hi1, ...]}. */");
            body.add("    static final int[] RANGES = {");
            body.addAll(ints(ranges));
            body.add("    };");
            writeHolder(sources, holder.getKey(), about, List.of(), body);
            holders.add(holder.getKey() + ".java");
        }
        try (Stream<Path> files = Files.list(sources)) {
            for (Path stale : files.filter(file -> HOLDER.matcher(file.getFileName().toString()).matches()
                    && !holders.contains(file.getFileName().toString())).toList()) {
                Files.delete(stale);
                System.out.println("deleted " + stale);
            }
        }
        write(sources.resolve("Uts39Tables.java"),
                new Table("Map<Integer, String> confusables(UnicodeVersion version) {",
                        selection(confusables, ".MAPPING")),
                new Table("int[] allowed(UnicodeVersion version) {", selection(allowed, ".RANGES")));

        List<String> fingerprints = new ArrayList<>();
        List<String> newlyAssigned = new ArrayList<>();
        BitSet previous = null;
        for (String version : versions) {
            byte[] types = generalCategory(UcdFile.read(root.resolve(version).resolve("DerivedGeneralCategory.txt")));
            fingerprints.add(String.format("        0x%016XL, // %s", fingerprint(types), version));
            BitSet assigned = new BitSet(types.length);
            for (int cp = 0; cp < types.length; cp++) {
                if (types[cp] != Character.UNASSIGNED) {
                    assigned.set(cp);
                }
            }
            if (previous != null) {
                newlyAssigned.add("        // " + version);
                newlyAssigned.add("        {");
                newlyAssigned.addAll(ints(ranges(difference(assigned, previous)), "            "));
                newlyAssigned.add("        },");
            }
            previous = assigned;
        }
        write(sources.resolve("VersionDetection.java"), array("long[] FINGERPRINTS", fingerprints),
                array("int[][] NEWLY_ASSIGNED", newlyAssigned));
    }

    /** General_Category's 30 values, as {@link Character#getType(int)} reports each. */
    private static final Map<String, Byte> CATEGORIES = Map.ofEntries(
            Map.entry("Cn", Character.UNASSIGNED), Map.entry("Lu", Character.UPPERCASE_LETTER),
            Map.entry("Ll", Character.LOWERCASE_LETTER), Map.entry("Lt", Character.TITLECASE_LETTER),
            Map.entry("Lm", Character.MODIFIER_LETTER), Map.entry("Lo", Character.OTHER_LETTER),
            Map.entry("Mn", Character.NON_SPACING_MARK), Map.entry("Me", Character.ENCLOSING_MARK),
            Map.entry("Mc", Character.COMBINING_SPACING_MARK), Map.entry("Nd", Character.DECIMAL_DIGIT_NUMBER),
            Map.entry("Nl", Character.LETTER_NUMBER), Map.entry("No", Character.OTHER_NUMBER),
            Map.entry("Zs", Character.SPACE_SEPARATOR), Map.entry("Zl", Character.LINE_SEPARATOR),
            Map.entry("Zp", Character.PARAGRAPH_SEPARATOR), Map.entry("Cc", Character.CONTROL),
            Map.entry("Cf", Character.FORMAT), Map.entry("Co", Character.PRIVATE_USE),
            Map.entry("Cs", Character.SURROGATE), Map.entry("Pd", Character.DASH_PUNCTUATION),
            Map.entry("Ps", Character.START_PUNCTUATION), Map.entry("Pe", Character.END_PUNCTUATION),
            Map.entry("Pc", Character.CONNECTOR_PUNCTUATION), Map.entry("Po", Character.OTHER_PUNCTUATION),
            Map.entry("Sm", Character.MATH_SYMBOL), Map.entry("Sc", Character.CURRENCY_SYMBOL),
            Map.entry("Sk", Character.MODIFIER_SYMBOL), Map.entry("So", Character.OTHER_SYMBOL),
            Map.entry("Pi", Character.INITIAL_QUOTE_PUNCTUATION), Map.entry("Pf", Character.FINAL_QUOTE_PUNCTUATION));

    /** Each code point's General_Category as {@link Character#getType(int)} would report it; Cn where unlisted. */
    private static byte[] generalCategory(UcdFile file) {
        byte[] types = new byte[Character.MAX_CODE_POINT + 1];
        BitSet known = new BitSet(types.length);
        for (Map.Entry<String, Byte> category : CATEGORIES.entrySet()) {
            BitSet set = file.where(1, category.getKey());
            set.stream().forEach(cp -> types[cp] = category.getValue());
            known.or(set);
        }
        if (!known.equals(file.listed())) {
            throw new IllegalStateException("DerivedGeneralCategory.txt lists a value that is none of the 30");
        }
        return types;
    }

    /** FNV-1a over one byte per code point, as {@code VersionDetection.fingerprint} hashes. */
    private static long fingerprint(byte[] types) {
        long hash = 0xCBF29CE484222325L;
        for (byte type : types) {
            hash = (hash ^ type) * 0x100000001B3L;
        }
        return hash;
    }

    /**
     * Files {@code table} under the holder of the oldest version with an equal one, or a new holder named for
     * {@code version}.
     */
    private static <T> void share(Map<String, List<String>> holders, List<T> tables, T table, String kind,
            String version) {
        int index = tables.indexOf(table);
        if (index < 0) {
            tables.add(table);
            holders.put(kind + version.substring(0, version.lastIndexOf('.')).replace('.', '_'),
                    new ArrayList<>(List.of(version)));
        } else {
            new ArrayList<>(holders.values()).get(index).add(version);
        }
    }

    private static String versionList(List<String> versions) {
        if (versions.size() == 1) {
            return versions.getFirst();
        }
        return String.join(", ", versions.subList(0, versions.size() - 1)) + " and " + versions.getLast()
                + ", which are the same";
    }

    /** The {@code return switch} that maps each version to its holder's table. */
    private static List<String> selection(Map<String, List<String>> holders, String field) {
        List<String> lines = new ArrayList<>();
        lines.add("        return switch (version) {");
        for (Map.Entry<String, List<String>> holder : holders.entrySet()) {
            lines.add("            case " + String.join(", ", holder.getValue().stream().map(GenerateTables::constant)
                    .toList()) + " -> " + holder.getKey() + field + ";");
        }
        return lines;
    }

    /** The {@code UnicodeVersion} constant naming {@code version}: {@code V16_0} for {@code 16.0.0}. */
    private static String constant(String version) {
        return "V" + version.substring(0, version.lastIndexOf('.')).replace('.', '_');
    }

    private static void writeHolder(Path sources, String name, String about, List<String> imports, List<String> body)
            throws IOException {
        List<String> lines = new ArrayList<>(LICENSE.lines().toList());
        lines.add("package io.ltr8.unicode;");
        lines.add("");
        for (String type : imports) {
            lines.add("import " + type + ";");
        }
        if (!imports.isEmpty()) {
            lines.add("");
        }
        lines.add("/**");
        lines.addAll(wrap(" * ", "Generated by {@code io.ltr8.unicode.tables.GenerateTables} from " + about
                + " Regenerate it rather than edit it."));
        lines.add(" */");
        lines.add("final class " + name + " {");
        lines.add("");
        lines.add("    private " + name + "() {");
        lines.add("    }");
        lines.add("");
        lines.addAll(body);
        lines.add("}");
        Path file = sources.resolve(name + ".java");
        String content = String.join("\n", lines) + "\n";
        if (!Files.exists(file) || !Files.readString(file, StandardCharsets.UTF_8).equals(content)) {
            Files.writeString(file, content, StandardCharsets.UTF_8);
            System.out.println("wrote " + file);
        }
    }

    /**
     * {@code text} in lines of at most {@link #LINE} characters, each starting with {@code prefix}, and never
     * broken inside a <code>{&#64;code ...}</code>.
     */
    private static List<String> wrap(String prefix, String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder(prefix);
        for (String word : text.replace("{@code ", "{@code\u0000").split(" ")) {
            word = word.replace('\u0000', ' ');
            if (line.length() > prefix.length() && line.length() + 1 + word.length() > LINE) {
                lines.add(line.toString());
                line.setLength(prefix.length());
            }
            if (line.length() > prefix.length()) {
                line.append(' ');
            }
            line.append(word);
        }
        lines.add(line.toString());
        return lines;
    }

    private static int[] numeric(String version) {
        return Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }

    private static final String LICENSE = """
            /*
             * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
             *
             * Licensed under the Apache License, Version 2.0 (the "License");
             * you may not use this file except in compliance with the License.
             * You may obtain a copy of the License at
             *
             * http://www.apache.org/licenses/LICENSE-2.0
             *
             * Unless required by applicable law or agreed to in writing, software
             * distributed under the License is distributed on an "AS IS" BASIS,
             * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
             * See the License for the specific language governing permissions and
             * limitations under the License.
             */
            """;

    /** The line a table's body follows, and the lines of the body up to its closing {@code };}. */
    private record Table(String opening, List<String> body) {
    }

    private static Table array(String declaration, List<String> body) {
        return new Table("static final " + declaration + " = {", body);
    }

    private static void write(Path file, Table... tables) throws IOException {
        String original = Files.readString(file, StandardCharsets.UTF_8);
        List<String> lines = new ArrayList<>(original.lines().toList());
        for (Table table : tables) {
            int open = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).trim().endsWith(table.opening())) {
                    if (open >= 0) {
                        throw new IllegalStateException(file + " has '" + table.opening() + "' twice");
                    }
                    open = i;
                }
            }
            if (open < 0) {
                throw new IllegalStateException(file + " has no line '" + table.opening() + "'");
            }
            int close = open + 1;
            while (close < lines.size() && !lines.get(close).trim().equals("};")) {
                close++;
            }
            if (close == lines.size()) {
                throw new IllegalStateException(file + ": '" + table.opening() + "' has no closing '};'");
            }
            lines.subList(open + 1, close).clear();
            lines.addAll(open + 1, table.body());
        }
        String rewritten = String.join("\n", lines) + "\n";
        if (!rewritten.equals(original)) {
            Files.writeString(file, rewritten, StandardCharsets.UTF_8);
            System.out.println("wrote " + file);
        }
    }

    /** Twelve to a line, each line ending in a comma. */
    private static List<String> ints(int[] values) {
        return ints(values, "        ");
    }

    private static List<String> ints(int[] values, String indent) {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < values.length; i += 12) {
            StringBuilder line = new StringBuilder(indent.substring(1));
            for (int j = i; j < Math.min(i + 12, values.length); j++) {
                line.append(String.format(" 0x%04X,", values[j]));
            }
            if (line.length() > LINE) {
                throw new IllegalStateException("a row of twelve is over " + LINE + " characters: " + line);
            }
            lines.add(line.toString());
        }
        return lines;
    }

    /**
     * The arguments of {@code Uts39Tables.parseConfusables}: {@code src>t1 t2} in lowercase hex, separated by commas
     * and line breaks, in text blocks of at most {@link #CHUNK} characters, each a single string constant.
     */
    private static List<String> confusables(Map<Integer, String> mapping) {
        String indent = "            ";
        List<String> lines = new ArrayList<>();
        List<String> chunk = new ArrayList<>();
        int chunkLength = 0;
        StringBuilder line = new StringBuilder();
        for (Map.Entry<Integer, String> entry : mapping.entrySet()) {
            StringBuilder item = new StringBuilder(Integer.toHexString(entry.getKey())).append('>');
            entry.getValue().codePoints().forEach(cp -> item.append(Integer.toHexString(cp)).append(' '));
            item.setLength(item.length() - 1);
            if (!line.isEmpty() && indent.length() + line.length() + 1 + item.length() > LINE) {
                chunk.add(line.toString());
                chunkLength += line.length() + 1;
                line.setLength(0);
                if (chunkLength + LINE > CHUNK) {
                    textBlock(lines, indent, chunk, false);
                    chunk.clear();
                    chunkLength = 0;
                }
            }
            if (!line.isEmpty()) {
                line.append(',');
            }
            line.append(item);
        }
        chunk.add(line.toString());
        textBlock(lines, indent, chunk, true);
        return lines;
    }

    private static void textBlock(List<String> lines, String indent, List<String> chunk, boolean last) {
        lines.add(indent + "\"\"\"");
        for (String line : chunk) {
            lines.add(indent + line);
        }
        lines.add(indent + "\"\"\"" + (last ? ");" : ","));
    }

    /** Flattened inclusive ranges, ascending: {@code [lo0, hi0, lo1, hi1, ...]}. */
    private static int[] ranges(BitSet set) {
        List<Integer> out = new ArrayList<>();
        for (int lo = set.nextSetBit(0); lo >= 0; lo = set.nextSetBit(lo)) {
            int end = set.nextClearBit(lo);
            out.add(lo);
            out.add(end - 1);
            lo = end;
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    private static BitSet union(BitSet... sets) {
        BitSet out = new BitSet();
        for (BitSet set : sets) {
            out.or(set);
        }
        return out;
    }

    private static BitSet intersection(BitSet a, BitSet b) {
        BitSet out = (BitSet) a.clone();
        out.and(b);
        return out;
    }

    private static BitSet difference(BitSet a, BitSet b) {
        BitSet out = (BitSet) a.clone();
        out.andNot(b);
        return out;
    }
}
