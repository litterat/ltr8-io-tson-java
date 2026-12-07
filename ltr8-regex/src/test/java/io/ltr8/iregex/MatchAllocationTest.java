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
package io.ltr8.iregex;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A pattern of at most 64 stopping instructions is matched without allocating: a caller validating every value of a
 * field puts no garbage on the heap for it. {@link MatchPathTest} holds where that path ends.
 */
class MatchAllocationTest {

    private static final int CALLS = 1_000;
    private static final int ROUNDS = 5;

    @ParameterizedTest
    @CsvSource({
        "abc, abc",
        "'[a-z0-9_]{1,32}', order_id",
        "[0-9]{4}-[0-9]{2}-[0-9]{2}, 2026-12-07",
        "\\p{Lu}\\p{Ll}+, Regexp",
        "(GET|PUT|POST|HEAD), POST"
    })
    void aSmallPatternMatchesWithoutAllocating(String pattern, String input) {
        var threads = ManagementFactory.getThreadMXBean();
        assumeTrue(threads instanceof com.sun.management.ThreadMXBean);
        var allocation = (com.sun.management.ThreadMXBean) threads;
        assumeTrue(allocation.isThreadAllocatedMemorySupported() && allocation.isThreadAllocatedMemoryEnabled());
        IRegex regex = IRegex.parse(pattern);
        int matched = 0;
        // The least of several rounds: an allocation by the match shows in every round, and one by the JVM on this
        // thread while the code is being compiled shows in one.
        long least = Long.MAX_VALUE;
        for (int round = 0; round < ROUNDS; round++) {
            long before = allocation.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < CALLS; i++) {
                matched += regex.matches(input) ? 1 : 0;
            }
            least = Math.min(least, allocation.getCurrentThreadAllocatedBytes() - before);
        }
        assertEquals(ROUNDS * CALLS, matched, pattern);
        assertEquals(0, least, "bytes allocated by " + CALLS + " matches of " + pattern);
    }
}
