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
import java.util.BitSet;
import java.util.List;
import java.util.Map;

/**
 * Writes every table {@code io.ltr8.unicode} carries from one Unicode version's data files: the body of each array
 * between its declaration line and its closing {@code };}, and nothing else of the class. Reads no property from
 * the running JDK, so a table is the files' whatever the JDK's Unicode version.
 *
 * <p>Arguments: the directory holding the version's files, and the directory holding the package's sources.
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

    private GenerateTables() {
    }

    public static void main(String[] args) throws IOException {
        Path ucd = Path.of(args[0]);
        Path sources = Path.of(args[1]);

        UcdFile core = UcdFile.read(ucd.resolve("DerivedCoreProperties.txt"));
        BitSet notXidStart = difference(core.where(1, "ID_Start"), core.where(1, "XID_Start"));
        notXidStart.set(JDK_IDENTIFIER_EXTRA);
        BitSet notXidContinue = difference(core.where(1, "ID_Continue"), core.where(1, "XID_Continue"));
        notXidContinue.set(JDK_IDENTIFIER_EXTRA);
        write(sources.resolve("Xid.java"),
                new Table("int[] NOT_XID_START", ints(notXidStart.stream().toArray())),
                new Table("int[] NOT_XID_CONTINUE", ints(notXidContinue.stream().toArray())));
        BitSet ignorable = core.where(1, "Default_Ignorable_Code_Point");
        write(sources.resolve("NfkcCasefold.java"), new Table("int[] DEFAULT_IGNORABLE", ints(ranges(ignorable))));

        BitSet allowed = UcdFile.read(ucd.resolve("IdentifierStatus.txt")).where(1, "Allowed");
        write(sources.resolve("IdentifierStatus.java"), new Table("int[] ALLOWED", ints(ranges(allowed))));

        Map<Integer, String> confusables = UcdFile.read(ucd.resolve("confusables.txt")).mapping(0, null, 1);
        write(sources.resolve("Confusables.java"), new Table("String[] TABLE", confusables(confusables)));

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
                new Table("int[] LEFT_JOINING", ints(ranges(union(dual, shaping.where(2, "L"))))),
                new Table("int[] RIGHT_JOINING", ints(ranges(union(dual, shaping.where(2, "R"))))),
                new Table("int[] TRANSPARENT_ADDED", ints(ranges(difference(transparent, byDefault)))),
                new Table("int[] TRANSPARENT_REMOVED", ints(ranges(intersection(otherwise, byDefault)))),
                new Table("int[] VIRAMA", ints(ranges(combining.where(1, "9")))),
                new Table("int[] NONZERO_COMBINING", ints(ranges(nonzero))),
                new Table("int[] VOWEL_DEPENDENT", ints(ranges(vowelDependent))));
    }

    /** One array: its declaration up to the {@code =}, and the lines of its body. */
    private record Table(String declaration, List<String> body) {
    }

    private static void write(Path file, Table... tables) throws IOException {
        String original = Files.readString(file, StandardCharsets.UTF_8);
        List<String> lines = new ArrayList<>(original.lines().toList());
        for (Table table : tables) {
            String declaration = "static final " + table.declaration() + " = {";
            int open = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).trim().endsWith(declaration)) {
                    if (open >= 0) {
                        throw new IllegalStateException(file + " declares " + table.declaration() + " twice");
                    }
                    open = i;
                }
            }
            if (open < 0) {
                throw new IllegalStateException(file + " has no line '" + declaration + "'");
            }
            int close = open + 1;
            while (close < lines.size() && !lines.get(close).trim().equals("};")) {
                close++;
            }
            if (close == lines.size()) {
                throw new IllegalStateException(file + ": " + table.declaration() + " has no closing '};'");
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
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < values.length; i += 12) {
            StringBuilder line = new StringBuilder("       ");
            for (int j = i; j < Math.min(i + 12, values.length); j++) {
                line.append(String.format(" 0x%04X,", values[j]));
            }
            lines.add(line.toString());
        }
        return lines;
    }

    /** {@code src>t1 t2} in lowercase hex, comma-separated, in as few string constants as {@link #CHUNK} allows. */
    private static List<String> confusables(Map<Integer, String> mapping) {
        List<String> lines = new ArrayList<>();
        StringBuilder chunk = new StringBuilder();
        for (Map.Entry<Integer, String> entry : mapping.entrySet()) {
            StringBuilder item = new StringBuilder(Integer.toHexString(entry.getKey())).append('>');
            entry.getValue().codePoints().forEach(cp -> item.append(Integer.toHexString(cp)).append(' '));
            item.setLength(item.length() - 1);
            if (!chunk.isEmpty() && chunk.length() + 1 + item.length() > CHUNK) {
                lines.add("            \"" + chunk + "\",");
                chunk.setLength(0);
            }
            if (!chunk.isEmpty()) {
                chunk.append(',');
            }
            chunk.append(item);
        }
        lines.add("            \"" + chunk + "\",");
        return lines;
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
