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
package io.ltr8.uuid;

import io.ltr8.uuid.UuidOptionRefusal.Option;
import io.ltr8.uuid.UuidOptionRefusal.Violation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link UuidParser.Builder#validate}: every violation of the options, in the order it documents, with the option, the
 * code, the other option and the value; and {@code build()} refusing exactly where it reports one, with the first.
 */
class OptionRefusalTest {

    private static final long PAST_INT = 2_147_483_648L;

    private record Refused(Option option, Violation violation, Option other, long value) {
    }

    private static Refused range(long version) {
        return new Refused(Option.VERSIONS, Violation.OUT_OF_RANGE, null, version);
    }

    private static final Refused CONFLICT = new Refused(Option.VERSIONS, Violation.CONFLICT, Option.VARIANTS, 0);
    private static final Refused NO_VARIANTS = new Refused(Option.VARIANTS, Violation.EMPTY, null, 0);
    private static final Refused NO_VERSIONS = new Refused(Option.VERSIONS, Violation.EMPTY, null, 0);
    private static final List<UuidVariant> UNSET_VARIANTS = null;
    private static final long[] UNSET_VERSIONS = null;

    private static List<UuidVariant> variants(UuidVariant... variants) {
        return List.of(variants);
    }

    private static long[] versions(long... versions) {
        return versions;
    }

    static Stream<Arguments> optionSets() {
        return Stream.of(
                arguments("none", UNSET_VARIANTS, UNSET_VERSIONS, List.of()),
                arguments("variants empty", variants(), UNSET_VERSIONS, List.of(NO_VARIANTS)),
                arguments("versions empty", UNSET_VARIANTS, versions(), List.of(NO_VERSIONS)),
                arguments("both empty", variants(), versions(), List.of(NO_VARIANTS, NO_VERSIONS)),
                arguments("variants empty, versions outside the field", variants(), versions(16),
                        List.of(NO_VARIANTS, range(16))),
                arguments("variants alone", variants(UuidVariant.NCS_COMPATIBLE), UNSET_VERSIONS, List.of()),
                arguments("versions alone, each of the field", UNSET_VARIANTS, versions(0, 4, 15), List.of()),
                arguments("versions alone, outside the field", UNSET_VARIANTS,
                        versions(-1, 4, 16, PAST_INT, Long.MAX_VALUE, Long.MIN_VALUE),
                        List.of(range(-1), range(16), range(PAST_INT), range(Long.MAX_VALUE), range(Long.MIN_VALUE))),
                arguments("versions alone, one outside the field twice", UNSET_VARIANTS, versions(99, 99),
                        List.of(range(99), range(99))),
                arguments("both, with IETF", variants(UuidVariant.NCS_COMPATIBLE, UuidVariant.IETF), versions(7),
                        List.of()),
                arguments("both, without IETF", variants(UuidVariant.NCS_COMPATIBLE, UuidVariant.RESERVED_FUTURE),
                        versions(4), List.of(CONFLICT)),
                arguments("both, without IETF and outside the field", variants(UuidVariant.MICROSOFT_COMPATIBLE),
                        versions(16, 4, -3), List.of(range(16), range(-3), CONFLICT)));
    }

    /** Each option set where it is not null, so that an unset option and an empty one are told apart. */
    private static UuidParser.Builder builder(List<UuidVariant> variants, long[] versions) {
        UuidParser.Builder builder = Uuids.parser();
        if (variants != null) {
            builder.variants(variants);
        }
        return versions == null ? builder : builder.versions(versions);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("optionSets")
    void validateReportsEveryViolationInOrder(String name, List<UuidVariant> variants, long[] versions,
            List<Refused> expected) {
        List<Refused> reported = new ArrayList<>();
        builder(variants, versions).validate((option, violation, other, value) ->
                reported.add(new Refused(option, violation, other, value)));
        assertEquals(expected, reported);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("optionSets")
    void buildRefusesExactlyWhereValidateReportsWithTheFirst(String name, List<UuidVariant> variants, long[] versions,
            List<Refused> expected) {
        UuidParser.Builder builder = builder(variants, versions);
        if (expected.isEmpty()) {
            builder.build();
            return;
        }
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, builder::build);
        Refused first = expected.getFirst();
        assertEquals(switch (first.violation()) {
            case EMPTY -> first.option().name().toLowerCase(java.util.Locale.ROOT)
                    + " is empty, so the parser would admit nothing";
            case OUT_OF_RANGE -> "versions holds " + first.value() + ", outside 0-15, the versions a UUID can have";
            case CONFLICT -> "versions is set and variants " + variants + " does not hold IETF, the only variant in "
                    + "which a UUID has a version, so the parser would admit nothing";
        }, e.getMessage());
    }

    @Test
    void aNullRefusalIsRefused() {
        assertEquals("refusal", assertThrows(NullPointerException.class, () -> Uuids.parser().validate(null))
                .getMessage());
    }
}
