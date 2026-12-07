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

import org.junit.jupiter.api.Test;

import java.util.Map;

import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every category RFC 9485's {@code IsCategory} admits, judged against one code point of each two-letter category.
 * Each code point's category is the same in every Unicode version a supported Java carries, so the expectations
 * hold on all of them.
 */
class GeneralCategoryTest {

    private static final Map<String, Integer> SAMPLES = Map.ofEntries(
            entry("Lu", 0x0041), entry("Ll", 0x0061), entry("Lt", 0x01C5), entry("Lm", 0x02B0), entry("Lo", 0x05D0),
            entry("Mn", 0x0300), entry("Mc", 0x0903), entry("Me", 0x20DD),
            entry("Nd", 0x0030), entry("Nl", 0x2160), entry("No", 0x00B2),
            entry("Pc", 0x005F), entry("Pd", 0x002D), entry("Ps", 0x0028), entry("Pe", 0x0029), entry("Pi", 0x00AB),
            entry("Pf", 0x00BB), entry("Po", 0x0021),
            entry("Zs", 0x0020), entry("Zl", 0x2028), entry("Zp", 0x2029),
            entry("Sm", 0x002B), entry("Sc", 0x0024), entry("Sk", 0x005E), entry("So", 0x00A9),
            entry("Cc", 0x0007), entry("Cf", 0x00AD), entry("Cn", 0xFFFF), entry("Co", 0xE000));

    @Test
    void eachCategoryMatchesExactlyItsOwnCodePoints() {
        assertEquals(RegexCategory.values().length, SAMPLES.size() + 7);
        for (RegexCategory category : RegexCategory.values()) {
            IRegex within = IRegex.parse("\\p{" + category + "}");
            IRegex outside = IRegex.parse("\\P{" + category + "}");
            SAMPLES.forEach((name, codePoint) -> {
                boolean member = name.startsWith(category.name());
                String input = Character.toString(codePoint);
                assertEquals(member, within.matches(input), () -> category + " against " + name);
                assertEquals(!member, outside.matches(input), () -> category + " against " + name);
            });
        }
    }
}
