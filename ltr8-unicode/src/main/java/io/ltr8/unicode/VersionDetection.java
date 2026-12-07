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
package io.ltr8.unicode;

import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

/**
 * Which carried Unicode version a JDK's character data is, judged by General_Category over every code point.
 *
 * <p>The fingerprint is over the whole property because nothing smaller proves a version: an update release may
 * carry a single character of a later one, as the updates of Java 8 and 11 took U+32FF from Unicode 12.1. The
 * generator writes {@link #FINGERPRINTS} from each version's {@code DerivedGeneralCategory.txt} with the hash
 * {@link #fingerprint} computes, so the two agree only while both hash the same way, which the detection tests hold.
 */
final class VersionDetection {

    private VersionDetection() {
    }

    private static final long FNV_OFFSET = 0xCBF29CE484222325L;

    private static final long FNV_PRIME = 0x100000001B3L;

    /**
     * The version {@code generalCategory} -- {@link Character#getType(int)} or a substitute for it -- is, warning
     * through {@code warning}, once, when it is not exactly any carried version.
     */
    static UnicodeVersion detect(IntUnaryOperator generalCategory, Consumer<String> warning) {
        UnicodeVersion[] versions = UnicodeVersion.values();
        long fingerprint = fingerprint(generalCategory);
        for (int i = 0; i < versions.length; i++) {
            if (FINGERPRINTS[i] == fingerprint) {
                return versions[i];
            }
        }
        UnicodeVersion nearest = versions[0];
        for (int i = versions.length - 1; i > 0; i--) {
            if (assignsAll(generalCategory, NEWLY_ASSIGNED[i - 1])) {
                nearest = versions[i];
                break;
            }
        }
        warning.accept("This JDK's character data matches no Unicode version this library carries tables for "
                + Arrays.toString(versions) + ", so UTS #39's tables answer from the nearest, Unicode " + nearest
                + "; Unicode.ofVersion(UnicodeVersion) forces another");
        return nearest;
    }

    /** FNV-1a over General_Category at every code point, one byte each. */
    static long fingerprint(IntUnaryOperator generalCategory) {
        long hash = FNV_OFFSET;
        for (int cp = 0; cp <= Character.MAX_CODE_POINT; cp++) {
            hash = (hash ^ generalCategory.applyAsInt(cp)) * FNV_PRIME;
        }
        return hash;
    }

    private static boolean assignsAll(IntUnaryOperator generalCategory, int[] ranges) {
        for (int i = 0; i < ranges.length; i += 2) {
            for (int cp = ranges[i]; cp <= ranges[i + 1]; cp++) {
                if (generalCategory.applyAsInt(cp) == Character.UNASSIGNED) {
                    return false;
                }
            }
        }
        return true;
    }

    /** {@link #fingerprint} of each carried version's General_Category, in {@link UnicodeVersion} order. */
    static final long[] FINGERPRINTS = {
        0x74FB42BE4A0CD737L, // 15.0.0
        0x8E557616267BF635L, // 15.1.0
        0xAB8B59DA0AF359A5L, // 16.0.0
        0x31670B46AC8B3CC2L, // 17.0.0
        0x7F3631277E3A0246L, // 18.0.0
    };

    /**
     * For each carried version after the oldest, in order, the code points it assigns that the version before it
     * leaves unassigned, as flattened inclusive ranges: {@code [lo0, hi0, lo1, hi1, ...]}.
     */
    static final int[][] NEWLY_ASSIGNED = {
        // 15.1.0
        {
            0x2FFC, 0x2FFF, 0x31EF, 0x31EF, 0x2EBF0, 0x2EE5D,
        },
        // 16.0.0
        {
            0x0897, 0x0897, 0x1B4E, 0x1B4F, 0x1B7F, 0x1B7F, 0x1C89, 0x1C8A, 0x2427, 0x2429, 0x31E4, 0x31E5,
            0xA7CB, 0xA7CD, 0xA7DA, 0xA7DC, 0x105C0, 0x105F3, 0x10D40, 0x10D65, 0x10D69, 0x10D85, 0x10D8E, 0x10D8F,
            0x10EC2, 0x10EC4, 0x10EFC, 0x10EFC, 0x11380, 0x11389, 0x1138B, 0x1138B, 0x1138E, 0x1138E, 0x11390, 0x113B5,
            0x113B7, 0x113C0, 0x113C2, 0x113C2, 0x113C5, 0x113C5, 0x113C7, 0x113CA, 0x113CC, 0x113D5, 0x113D7, 0x113D8,
            0x113E1, 0x113E2, 0x116D0, 0x116E3, 0x11BC0, 0x11BE1, 0x11BF0, 0x11BF9, 0x11F5A, 0x11F5A, 0x13460, 0x143FA,
            0x16100, 0x16139, 0x16D40, 0x16D79, 0x18CFF, 0x18CFF, 0x1CC00, 0x1CCF9, 0x1CD00, 0x1CEB3, 0x1E5D0, 0x1E5FA,
            0x1E5FF, 0x1E5FF, 0x1F8B2, 0x1F8BB, 0x1F8C0, 0x1F8C1, 0x1FA89, 0x1FA89, 0x1FA8F, 0x1FA8F, 0x1FABE, 0x1FABE,
            0x1FAC6, 0x1FAC6, 0x1FADC, 0x1FADC, 0x1FADF, 0x1FADF, 0x1FAE9, 0x1FAE9, 0x1FBCB, 0x1FBEF,
        },
        // 17.0.0
        {
            0x088F, 0x088F, 0x0C5C, 0x0C5C, 0x0CDC, 0x0CDC, 0x1ACF, 0x1ADD, 0x1AE0, 0x1AEB, 0x20C1, 0x20C1,
            0x2B96, 0x2B96, 0xA7CE, 0xA7CF, 0xA7D2, 0xA7D2, 0xA7D4, 0xA7D4, 0xA7F1, 0xA7F1, 0xFBC3, 0xFBD2,
            0xFD90, 0xFD91, 0xFDC8, 0xFDCE, 0x10940, 0x10959, 0x10EC5, 0x10EC7, 0x10ED0, 0x10ED8, 0x10EFA, 0x10EFB,
            0x11B60, 0x11B67, 0x11DB0, 0x11DDB, 0x11DE0, 0x11DE9, 0x16EA0, 0x16EB8, 0x16EBB, 0x16ED3, 0x16FF2, 0x16FF6,
            0x187F8, 0x187FF, 0x18D09, 0x18D1E, 0x18D80, 0x18DF2, 0x1CCFA, 0x1CCFC, 0x1CEBA, 0x1CED0, 0x1CEE0, 0x1CEF0,
            0x1E6C0, 0x1E6DE, 0x1E6E0, 0x1E6F5, 0x1E6FE, 0x1E6FF, 0x1F6D8, 0x1F6D8, 0x1F777, 0x1F77A, 0x1F8D0, 0x1F8D8,
            0x1FA54, 0x1FA57, 0x1FA8A, 0x1FA8A, 0x1FA8E, 0x1FA8E, 0x1FAC8, 0x1FAC8, 0x1FACD, 0x1FACD, 0x1FAEA, 0x1FAEA,
            0x1FAEF, 0x1FAEF, 0x1FBFA, 0x1FBFA, 0x2B73A, 0x2B73F, 0x2CEA2, 0x2CEAD, 0x323B0, 0x33479,
        },
        // 18.0.0
        {
            0x0558, 0x0558, 0x058B, 0x058C, 0x05C8, 0x05C9, 0x0B53, 0x0B54, 0x1ADE, 0x1ADF, 0x1AEC, 0x1AF0,
            0x208F, 0x208F, 0x209D, 0x209F, 0x20C2, 0x20C4, 0x2E60, 0x2E63, 0xA7DD, 0xA7DD, 0xA7E2, 0xA7E2,
            0xAB6C, 0xAB6D, 0x107BB, 0x107BF, 0x10EC9, 0x10ECF, 0x10ED9, 0x10EEE, 0x10EF0, 0x10EF9, 0x11B0A, 0x11B0A,
            0x11DF0, 0x11DF1, 0x1246F, 0x1246F, 0x12475, 0x1247F, 0x12550, 0x12686, 0x18CD6, 0x18CDA, 0x18D1F, 0x18D20,
            0x18E00, 0x19191, 0x191A0, 0x191D2, 0x1B123, 0x1B128, 0x1B168, 0x1B168, 0x1CED2, 0x1CED4, 0x1CEDD, 0x1CEDF,
            0x1CEF1, 0x1CEFD, 0x1D127, 0x1D128, 0x1D1EB, 0x1D1FF, 0x1D250, 0x1D281, 0x1D6A6, 0x1D6A6, 0x1DB00, 0x1DB1C,
            0x1DF1F, 0x1DF24, 0x1DF2B, 0x1DF81, 0x1DF90, 0x1DF96, 0x1DFCD, 0x1DFFF, 0x1F1AE, 0x1F1AE, 0x1F6D9, 0x1F6D9,
            0x1F7DA, 0x1F7DB, 0x1F7F1, 0x1F7FF, 0x1FA8B, 0x1FA8D, 0x1FACC, 0x1FACC, 0x1FADD, 0x1FADD, 0x1FAEB, 0x1FAEB,
            0x1FAF9, 0x1FAFA, 0x2B81E, 0x2B81E, 0x3D000, 0x3FC3F,
        },
    };
}
