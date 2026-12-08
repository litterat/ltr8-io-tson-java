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

import io.ltr8.unicode.identifier.data.CoreProperties;

/**
 * UAX #31's {@code XID_Start} and {@code XID_Continue}, exactly, over the running JDK's character data. A
 * profile built on them adds and removes its own characters; what is here is the property, not any profile.
 *
 * <p><b>The JDK's own identifier predicates are not these properties</b>, which is the reason this class
 * exists rather than a pair of one-line calls. {@link Character#isUnicodeIdentifierStart}/{@code Part} are
 * {@code ID_Start}/{@code ID_Continue}, and the {@code Part} half is additionally unioned with everything
 * {@link Character#isIdentifierIgnorable} covers -- all of {@code Cf} plus the non-whitespace C0/C1
 * controls, none of which is in {@code XID_Continue}. Standing them in unmodified put a byte-order mark, a
 * soft hyphen, a raw control and every bidi override inside identifiers, and every ASCII test still passed.
 *
 * <p>Subtracting the ignorable set and the two NFKC-exclusion tables ({@link CoreProperties}) leaves the
 * properties exactly, which {@code UcdTablesTest} holds against {@code DerivedCoreProperties.txt} over every code
 * point.
 */
final class Xid {

    private Xid() {
    }

    /**
     * {@code XID_Start}, exactly. {@link Character#isUnicodeIdentifierStart} is {@code ID_Start}, which
     * differs only by the characters XID drops for not being closed under NFKC --
     * {@link CoreProperties#NOT_XID_START} -- and nothing in the other direction.
     */
    static boolean isStart(int cp) {
        return Character.isUnicodeIdentifierStart(cp) && !CoreProperties.NOT_XID_START.contains(cp);
    }

    /**
     * {@code XID_Continue}, exactly, save that <b>U+200C and U+200D are members on every JDK</b>. The property
     * holds them from Unicode 15.1, when UAX #31 folded them into the default and removed requirement R1a, under
     * which a profile admitted them in context; a JDK of Unicode 15.0 answers as 15.1 does, so that a joiner is
     * judged alike on every Java. Whether a given profile then admits them is that profile's decision, not this
     * one's -- UTS #39's contextual rule ({@link JoiningControls}) is the usual way to admit them safely.
     */
    static boolean isContinue(int cp) {
        // The ignorable subtraction takes the joiners with it, so they are added back.
        return (Character.isUnicodeIdentifierPart(cp) && !Character.isIdentifierIgnorable(cp)
                && !CoreProperties.NOT_XID_CONTINUE.contains(cp))
                || cp == Unicode.ZWNJ || cp == Unicode.ZWJ;
    }

    /**
     * {@code ID_Start}, exactly: {@link Character#isUnicodeIdentifierStart} is the property itself, and
     * {@link #isStart} is it minus {@link CoreProperties#NOT_XID_START}.
     */
    static boolean isIdStart(int cp) {
        return Character.isUnicodeIdentifierStart(cp);
    }

    /**
     * {@code ID_Continue}, exactly -- {@link #isContinue} without the {@link CoreProperties#NOT_XID_CONTINUE}
     * subtraction, the joiners included on the same terms.
     */
    static boolean isIdContinue(int cp) {
        return (Character.isUnicodeIdentifierPart(cp) && !Character.isIdentifierIgnorable(cp))
                || cp == Unicode.ZWNJ || cp == Unicode.ZWJ;
    }
}
