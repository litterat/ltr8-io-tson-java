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
package io.ltr8.unicode.identifier;

import io.ltr8.unicode.identifier.data.GeneralCategories;
import io.ltr8.unicode.identifier.data.RangeTable;

import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

/**
 * Which carried Unicode version a JDK's character data is, judged by General_Category over every code point.
 *
 * <p>The fingerprint is over the whole property because nothing smaller proves a version: an update release may
 * carry a single character of a later one, as the updates of Java 8 and 11 took U+32FF from Unicode 12.1. The
 * generator writes each version's {@link GeneralCategories#fingerprint} from its {@code DerivedGeneralCategory.txt}
 * with the hash {@link #fingerprint} computes, so the two agree only while both hash the same way, which the
 * detection tests hold.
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
        for (UnicodeVersion version : versions) {
            if (GeneralCategories.fingerprint(version) == fingerprint) {
                return version;
            }
        }
        UnicodeVersion nearest = versions[0];
        for (int i = versions.length - 1; i > 0; i--) {
            if (assignsAll(generalCategory, GeneralCategories.newlyAssigned(versions[i]))) {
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

    private static boolean assignsAll(IntUnaryOperator generalCategory, RangeTable table) {
        for (int range = 0; range < table.rangeCount(); range++) {
            for (int cp = table.low(range); cp <= table.high(range); cp++) {
                if (generalCategory.applyAsInt(cp) == Character.UNASSIGNED) {
                    return false;
                }
            }
        }
        return true;
    }
}
