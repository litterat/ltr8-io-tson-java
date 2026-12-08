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
package io.ltr8.unicode.identifier.tables;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One file in the Unicode Character Database's format (UAX #44 §4.2), or UTS #39's, which shares it: fields
 * separated by {@code ;}, a comment from {@code #}, and a code point or a range {@code lo..hi} in the first field.
 * A property's default for unlisted code points is stated in an {@code @missing} comment, so it is never read here.
 */
public final class UcdFile {

    private final List<String[]> records;

    private UcdFile(List<String[]> records) {
        this.records = records;
    }

    public static UcdFile read(Path file) throws IOException {
        List<String[]> records = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            int hash = line.indexOf('#');
            String data = hash < 0 ? line : line.substring(0, hash);
            if (data.isBlank()) {
                continue;
            }
            // A limit of -1 keeps a trailing empty field: NFKC_CF's mapping to nothing is one.
            String[] fields = data.split(";", -1);
            for (int i = 0; i < fields.length; i++) {
                fields[i] = fields[i].trim();
            }
            records.add(fields);
        }
        return new UcdFile(records);
    }

    /** The code points whose field {@code field} is {@code value}. */
    public BitSet where(int field, String value) {
        BitSet set = new BitSet(Character.MAX_CODE_POINT + 1);
        for (String[] record : records) {
            if (record.length > field && record[field].equals(value)) {
                setRange(set, record[0]);
            }
        }
        return set;
    }

    /** Every code point the file lists. */
    public BitSet listed() {
        BitSet set = new BitSet(Character.MAX_CODE_POINT + 1);
        for (String[] record : records) {
            setRange(set, record[0]);
        }
        return set;
    }

    /**
     * Each code point listed with field {@code field} equal to {@code value}, mapped to the code point sequence
     * in field {@code target}; a {@code null} {@code value} takes every record.
     */
    public Map<Integer, String> mapping(int field, String value, int target) {
        Map<Integer, String> mapping = new TreeMap<>();
        for (String[] record : records) {
            if (value != null && !(record.length > field && record[field].equals(value))) {
                continue;
            }
            String sequence = sequence(record[target]);
            int[] range = range(record[0]);
            for (int cp = range[0]; cp <= range[1]; cp++) {
                mapping.put(cp, sequence);
            }
        }
        return mapping;
    }

    /** Each listed code point mapped to its field {@code field} as written. */
    public Map<Integer, String> values(int field) {
        Map<Integer, String> values = new TreeMap<>();
        for (String[] record : records) {
            int[] range = range(record[0]);
            for (int cp = range[0]; cp <= range[1]; cp++) {
                values.put(cp, record[field]);
            }
        }
        return values;
    }

    private static void setRange(BitSet set, String field) {
        int[] range = range(field);
        set.set(range[0], range[1] + 1);
    }

    private static int[] range(String field) {
        int dots = field.indexOf("..");
        if (dots < 0) {
            int cp = Integer.parseInt(field, 16);
            return new int[] {cp, cp};
        }
        return new int[] {Integer.parseInt(field.substring(0, dots), 16), Integer.parseInt(field.substring(dots + 2), 16)};
    }

    private static String sequence(String field) {
        StringBuilder out = new StringBuilder();
        if (!field.isEmpty()) {
            for (String cp : field.split("\\s+")) {
                out.appendCodePoint(Integer.parseInt(cp, 16));
            }
        }
        return out.toString();
    }
}
