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

import java.text.Normalizer;
import java.util.Objects;

/**
 * A text form a string is put into before it is judged or compared: the four normalization forms of UAX #15, the
 * {@code NFKC_Casefold} mapping, ASCII case folding, or none. {@link #apply} puts text into the form and
 * {@link #isNormalized} tests whether it already is; {@code apply} returns the input itself when it is, so the
 * common case allocates nothing.
 */
public enum Normalization {
    /** The value is the text as written. */
    NONE,
    /** NFC: canonical composition, so a precomposed and a decomposed spelling are one text. */
    NFC,
    /** NFD: canonical decomposition, each precomposed character as its base and combining marks. */
    NFD,
    /** NFKC: compatibility variants fold to their ordinary forms -- {@code ﬁ} to {@code fi}, full-width to ASCII. */
    NFKC,
    /** NFKD: compatibility decomposition, NFKC's folds with every character left decomposed. */
    NFKD,
    /**
     * {@code toNFKC_Casefold}, UAX #31 §5's form for names compared without case: NFKC, a full case fold, and the
     * default ignorables removed. Over ASCII it is lowercasing.
     */
    NFKC_CASEFOLD,
    /**
     * The text as written with U+0041..005A mapped to U+0061..007A and nothing else: the comparison the
     * case-insensitive ASCII naming systems state -- RFC 9110 field names, RFC 3986 §3.1 schemes, RFC 4343 DNS
     * names. A compatibility character is left as it is, so a profile of ASCII letters still refuses a full-width
     * or Kelvin-sign spelling that {@link #NFKC_CASEFOLD} would fold into it. No Unicode normalization runs
     * on the value, which still compares in NFC, as every text value does.
     */
    ASCII_CASEFOLD;

    /** {@code text} in this form, returning it unchanged when it already is. */
    public String apply(String text) {
        Objects.requireNonNull(text, "text");
        return switch (this) {
            case NONE -> text;
            case NFC -> Unicode.nfc(text);
            case NFD -> jdk(text, Normalizer.Form.NFD);
            case NFKC -> jdk(text, Normalizer.Form.NFKC);
            case NFKD -> jdk(text, Normalizer.Form.NFKD);
            case NFKC_CASEFOLD -> Unicode.nfkcCasefold(text);
            case ASCII_CASEFOLD -> asciiLowercase(text);
        };
    }

    /** Whether {@code text} is already in this form. */
    public boolean isNormalized(String text) {
        Objects.requireNonNull(text, "text");
        return switch (this) {
            case NONE -> true;
            case NFC -> Normalizer.isNormalized(text, Normalizer.Form.NFC);
            case NFD -> Normalizer.isNormalized(text, Normalizer.Form.NFD);
            case NFKC -> Normalizer.isNormalized(text, Normalizer.Form.NFKC);
            case NFKD -> Normalizer.isNormalized(text, Normalizer.Form.NFKD);
            case NFKC_CASEFOLD -> NfkcCasefold.isFolded(text);
            case ASCII_CASEFOLD -> asciiLowercase(text) == text;
        };
    }

    private static String jdk(String text, Normalizer.Form form) {
        return Normalizer.isNormalized(text, form) ? text : Normalizer.normalize(text, form);
    }

    /** {@code text} with A..Z lowercased, the same instance when it has none. */
    private static String asciiLowercase(String text) {
        int n = text.length();
        int i = 0;
        while (i < n && (text.charAt(i) < 'A' || text.charAt(i) > 'Z')) {
            i++;
        }
        if (i == n) {
            return text;
        }
        char[] chars = text.toCharArray();
        for (; i < n; i++) {
            if (chars[i] >= 'A' && chars[i] <= 'Z') {
                chars[i] += 'a' - 'A';
            }
        }
        return new String(chars);
    }
}
