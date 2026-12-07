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

/**
 * UTS #39 §3.1's {@code Identifier_Status}: the General Security Profile's Allowed/Restricted partition,
 * carried as the Allowed set for Unicode {@link Xid#UNICODE_VERSION}.
 *
 * <p>It narrows an identifier beyond {@code XID_Continue} by removing what UTS #39 calls Obsolete, Technical,
 * Limited_Use and Exclusion characters: historic scripts, musical and technical notation, and letters no
 * modern orthography uses. Those have no business in a name, and dropping them costs an author nothing --
 * unlike a restriction level, this is per-character with no cross-script judgement in it, so it does not
 * reject a mixed-script name such as {@code id_}<i>пользователя</i>.
 *
 * <p>It covers the joining controls without a special case: both are Restricted here, so a profile built on
 * this needs no hand-picked rule for them, and what admits them where they do shaping work is UTS #39
 * §3.1.1.1's contextual rule ({@link JoiningControls}) rather than the status.
 */
public final class IdentifierStatus {

    private IdentifierStatus() {
    }

    /** Whether {@code cp} is {@code Identifier_Status=Allowed}. */
    public static boolean isAllowed(int cp) {
        int i = Arrays.binarySearch(ALLOWED, cp);
        // An exact hit is a range boundary -- a start at an even index, an end at an odd one -- and both are
        // inside. Otherwise the insertion point counts the entries below cp: inside a range it has passed
        // that range's start but not its end, so the count is odd; between ranges it is even.
        return i >= 0 || ((-(i + 1)) % 2 == 1);
    }

    private static final int[] ALLOWED = Uts39Tables.allowed(Uts39Tables.VERSION);
}
