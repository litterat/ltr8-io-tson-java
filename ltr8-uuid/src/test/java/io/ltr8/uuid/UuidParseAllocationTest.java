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

import static io.ltr8.uuid.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a UUID allocates: on success, beyond the {@link UUID} it returns; on a refusal, by the throwing form
 * and by the forms that do not throw. The README's table states these figures, and this test holds each.
 *
 * <p>The text is read in place, so a {@code String}, another {@link CharSequence} and a range of a larger buffer cost
 * the same, and each is measured.
 */
class UuidParseAllocationTest {

    private static final String V4 = "919108f7-52d1-4320-9bac-f847db4148a8";
    private static final long MOST = 0x919108f752d14320L;
    private static final long LEAST = 0x9bacf847db4148a8L;
    private static final String IN_BUFFER = "id=919108f7-52d1-4320-9bac-f847db4148a8;";
    private static final int FROM = IN_BUFFER.indexOf('=') + 1;
    private static final int TO = IN_BUFFER.indexOf(';');
    private static final StringBuilder BUILDER = new StringBuilder(V4);
    private static final String REFUSED = "919108f7-52d1-4320-9bac-f847db4148ag";
    private static final UuidParser V4_OR_V7 = Uuids.parser().versions(4, 7).build();
    private static final String V1 = "c232ab00-9414-11ec-b3c8-9f6bdeced846";

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @Test
    void uuid() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("UUID");
        Runnable value = () -> sink = new UUID(MOST, LEAST);
        ledger.noneBeyond("Uuids.parse \"" + V4 + "\"", () -> sink = Uuids.parse(V4), value);
        ledger.noneBeyond("Uuids.parse ranged", () -> sink = Uuids.parse(IN_BUFFER, FROM, TO), value);
        ledger.noneBeyond("Uuids.parse StringBuilder", () -> sink = Uuids.parse(BUILDER), value);
        ledger.beyondAtMost("Uuids.tryParse", () -> sink = Uuids.tryParse(V4), value, 24);
        ledger.beyondAtMost("Uuids.tryParse ranged", () -> sink = Uuids.tryParse(IN_BUFFER, FROM, TO), value, 24);
        ledger.atMost("Uuids.isValid", () -> sink = Uuids.isValid(V4), 40);
        ledger.atMost("Uuids.isValid ranged", () -> sink = Uuids.isValid(IN_BUFFER, FROM, TO), 40);
        ledger.throwsAtMost("Uuids.parse refused \"" + REFUSED + "\"", UuidSyntaxException.class,
                () -> sink = Uuids.parse(REFUSED), 3976);
        ledger.none("Uuids.tryParse refused", () -> sink = Uuids.tryParse(REFUSED));
        ledger.none("Uuids.isValid refused", () -> sink = Uuids.isValid(REFUSED));

        ledger.noneBeyond("UuidParser.ANY.parse", () -> sink = UuidParser.ANY.parse(V4), value);
        ledger.noneBeyond("UuidParser.ANY.parse ranged", () -> sink = UuidParser.ANY.parse(IN_BUFFER, FROM, TO),
                value);
        ledger.beyondAtMost("UuidParser.ANY.tryParse", () -> sink = UuidParser.ANY.tryParse(V4), value, 24);
        ledger.atMost("UuidParser.ANY.isValid", () -> sink = UuidParser.ANY.isValid(V4), 40);
        ledger.throwsAtMost("UuidParser.ANY.parse refused", UuidSyntaxException.class,
                () -> sink = UuidParser.ANY.parse(REFUSED), 3976);
        ledger.none("UuidParser.ANY.tryParse refused", () -> sink = UuidParser.ANY.tryParse(REFUSED));
        ledger.none("UuidParser.ANY.isValid refused", () -> sink = UuidParser.ANY.isValid(REFUSED));

        ledger.noneBeyond("versions(4, 7) parser .parse", () -> sink = V4_OR_V7.parse(V4), value);
        ledger.noneBeyond("versions(4, 7) parser .parse ranged", () -> sink = V4_OR_V7.parse(IN_BUFFER, FROM, TO),
                value);
        ledger.beyondAtMost("versions(4, 7) parser .tryParse", () -> sink = V4_OR_V7.tryParse(V4), value, 24);
        ledger.atMost("versions(4, 7) parser .isValid", () -> sink = V4_OR_V7.isValid(V4), 40);
        ledger.throwsAtMost("versions(4, 7) parser .parse refused \"" + V1 + "\"", UuidConstraintException.class,
                () -> sink = V4_OR_V7.parse(V1), 3880);
        ledger.atMost("versions(4, 7) parser .tryParse refused", () -> sink = V4_OR_V7.tryParse(V1), 40);
        ledger.atMost("versions(4, 7) parser .isValid refused", () -> sink = V4_OR_V7.isValid(V1), 40);
    }
}
