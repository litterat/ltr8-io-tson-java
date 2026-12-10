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

import java.nio.charset.StandardCharsets;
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
    private static final String REFUSED_IN_BUFFER = "id=" + REFUSED + ";";
    private static final StringBuilder REFUSED_BUILDER = new StringBuilder(REFUSED);
    private static final String V1_IN_BUFFER = "id=" + V1 + ";";
    private static final StringBuilder V1_BUILDER = new StringBuilder(V1);
    private static final byte[] IN_OCTETS = IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] REFUSED_OCTETS = REFUSED_IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] V1_OCTETS = V1_IN_BUFFER.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] WRITTEN = new byte[40];
    private static final StringBuilder WRITTEN_BUILDER = new StringBuilder(40);

    private static final UUID V4_HELD = new UUID(MOST, LEAST);
    /** A value function that returns the instance it holds for the one UUID it knows. */
    private static final UuidValue<UUID> HELD = (most, least) -> most == MOST && least == LEAST ? V4_HELD
            : new UUID(most, least);
    /** A refusal function that answers every refusal with a sentinel it holds. */
    private static final UuidRefusal<UUID> SENTINEL = new UuidRefusal<>() {
        @Override
        public UUID syntax(CharSequence text, int from, int to, UuidSyntaxException.Reason reason, int index) {
            return Uuids.NIL;
        }

        @Override
        public UUID constraint(CharSequence text, int from, int to, UuidConstraintException.Constraint constraint,
                long most, long least) {
            return Uuids.NIL;
        }
    };
    private static final UuidReader<UUID> THROWING_READER = V4_OR_V7.reader(UUID::new, UuidRefusal.throwing());
    private static final UuidReader<UUID> HELD_READER = V4_OR_V7.reader(HELD, SENTINEL);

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
        ledger.none("Uuids.isValid", () -> sink = Uuids.isValid(V4));
        ledger.none("Uuids.isValid ranged", () -> sink = Uuids.isValid(IN_BUFFER, FROM, TO));
        ledger.throwsAtMost("Uuids.parse refused \"" + REFUSED + "\"", UuidSyntaxException.class,
                () -> sink = Uuids.parse(REFUSED), 3976);
        ledger.none("Uuids.tryParse refused", () -> sink = Uuids.tryParse(REFUSED));
        ledger.none("Uuids.isValid refused", () -> sink = Uuids.isValid(REFUSED));

        ledger.noneBeyond("UuidParser.ANY.parse", () -> sink = UuidParser.ANY.parse(V4), value);
        ledger.noneBeyond("UuidParser.ANY.parse ranged", () -> sink = UuidParser.ANY.parse(IN_BUFFER, FROM, TO),
                value);
        ledger.beyondAtMost("UuidParser.ANY.tryParse", () -> sink = UuidParser.ANY.tryParse(V4), value, 24);
        ledger.none("UuidParser.ANY.isValid", () -> sink = UuidParser.ANY.isValid(V4));
        ledger.throwsAtMost("UuidParser.ANY.parse refused", UuidSyntaxException.class,
                () -> sink = UuidParser.ANY.parse(REFUSED), 3976);
        ledger.none("UuidParser.ANY.tryParse refused", () -> sink = UuidParser.ANY.tryParse(REFUSED));
        ledger.none("UuidParser.ANY.isValid refused", () -> sink = UuidParser.ANY.isValid(REFUSED));

        ledger.noneBeyond("versions(4, 7) parser .parse", () -> sink = V4_OR_V7.parse(V4), value);
        ledger.noneBeyond("versions(4, 7) parser .parse ranged", () -> sink = V4_OR_V7.parse(IN_BUFFER, FROM, TO),
                value);
        ledger.beyondAtMost("versions(4, 7) parser .tryParse", () -> sink = V4_OR_V7.tryParse(V4), value, 24);
        ledger.none("versions(4, 7) parser .isValid", () -> sink = V4_OR_V7.isValid(V4));
        ledger.throwsAtMost("versions(4, 7) parser .parse refused \"" + V1 + "\"", UuidConstraintException.class,
                () -> sink = V4_OR_V7.parse(V1), 3880);
        ledger.none("versions(4, 7) parser .tryParse refused", () -> sink = V4_OR_V7.tryParse(V1));
        ledger.none("versions(4, 7) parser .isValid refused", () -> sink = V4_OR_V7.isValid(V1));
    }

    /** Octets are read in place as a {@link CharSequence} is; a thrown refusal is handed them as one. */
    @Test
    void octets() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("UUID, octets");
        Runnable value = () -> sink = new UUID(MOST, LEAST);
        ledger.noneBeyond("Uuids.parse byte[]", () -> sink = Uuids.parse(IN_OCTETS, FROM, TO), value);
        ledger.beyondAtMost("Uuids.tryParse byte[]", () -> sink = Uuids.tryParse(IN_OCTETS, FROM, TO), value, 24);
        ledger.none("Uuids.isValid byte[]", () -> sink = Uuids.isValid(IN_OCTETS, FROM, TO));
        ledger.throwsAtMost("Uuids.parse byte[] refused", UuidSyntaxException.class,
                () -> sink = Uuids.parse(REFUSED_OCTETS, FROM, TO), 3990);
        ledger.none("Uuids.tryParse byte[] refused", () -> sink = Uuids.tryParse(REFUSED_OCTETS, FROM, TO));
        ledger.none("Uuids.isValid byte[] refused", () -> sink = Uuids.isValid(REFUSED_OCTETS, FROM, TO));

        ledger.noneBeyond("versions(4, 7) parser .parse byte[]", () -> sink = V4_OR_V7.parse(IN_OCTETS, FROM, TO),
                value);
        ledger.beyondAtMost("versions(4, 7) parser .tryParse byte[]",
                () -> sink = V4_OR_V7.tryParse(IN_OCTETS, FROM, TO), value, 24);
        ledger.none("versions(4, 7) parser .isValid byte[]", () -> sink = V4_OR_V7.isValid(IN_OCTETS, FROM, TO));
        ledger.throwsAtMost("versions(4, 7) parser .parse byte[] constraint refused", UuidConstraintException.class,
                () -> sink = V4_OR_V7.parse(V1_OCTETS, FROM, TO), 3900);
        ledger.none("versions(4, 7) parser .tryParse byte[] constraint refused",
                () -> sink = V4_OR_V7.tryParse(V1_OCTETS, FROM, TO));
        ledger.none("versions(4, 7) parser .isValid byte[] constraint refused",
                () -> sink = V4_OR_V7.isValid(V1_OCTETS, FROM, TO));

        ledger.noneBeyond("Uuids.parse byte[], UUID::new",
                () -> sink = Uuids.parse(IN_OCTETS, FROM, TO, UUID::new, UuidRefusal.throwing()), value);
        ledger.noneBeyond("bound reader .read byte[], UUID::new",
                () -> sink = THROWING_READER.read(IN_OCTETS, FROM, TO), value);
        ledger.none("Uuids.parse byte[], a held value", () -> sink = Uuids.parse(IN_OCTETS, FROM, TO, HELD, SENTINEL));
        ledger.none("bound reader .read byte[], a held value", () -> sink = HELD_READER.read(IN_OCTETS, FROM, TO));
        ledger.atMost("Uuids.parse byte[] refused, a held sentinel",
                () -> sink = Uuids.parse(REFUSED_OCTETS, FROM, TO, HELD, SENTINEL), 20);
        ledger.atMost("bound reader .read byte[] refused, a held sentinel",
                () -> sink = HELD_READER.read(REFUSED_OCTETS, FROM, TO), 20);
        ledger.atMost("bound reader .read byte[] constraint refused, a held sentinel",
                () -> sink = HELD_READER.read(V1_OCTETS, FROM, TO), 20);
        ledger.throwsAtMost("bound reader .read byte[] refused, throwing()", UuidSyntaxException.class,
                () -> sink = THROWING_READER.read(REFUSED_OCTETS, FROM, TO), 3990);
        ledger.throwsAtMost("bound reader .read byte[] constraint refused, throwing()", UuidConstraintException.class,
                () -> sink = THROWING_READER.read(V1_OCTETS, FROM, TO), 3900);
    }

    /** The text and the octets written into the caller's buffer, and the octets read from it, allocate nothing. */
    @Test
    void writersAndOctetsAtAnOffset() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("UUID, written");
        ledger.none("Uuids.writeText byte[]", () -> sink = Uuids.writeText(MOST, LEAST, WRITTEN, 2));
        ledger.none("Uuids.writeText StringBuilder with room", () -> {
            WRITTEN_BUILDER.setLength(0);
            Uuids.writeText(MOST, LEAST, WRITTEN_BUILDER);
        });
        ledger.none("Uuids.toBytes into an array", () -> sink = Uuids.toBytes(V4_HELD, WRITTEN, 3));
        ledger.noneBeyond("Uuids.ofBytes at an offset", () -> sink = Uuids.ofBytes(WRITTEN, 3),
                () -> sink = new UUID(MOST, LEAST));
    }

    /**
     * The forms given the caller's functions, per call and bound once: with {@code UUID::new}, the {@code UUID} and
     * nothing else; with functions that return an instance they hold, nothing on success and nothing on either
     * refusal; with {@link UuidRefusal#throwing()}, what {@code parse} costs.
     */
    @Test
    void callerFunctions() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("UUID, the caller's functions");
        Runnable value = () -> sink = new UUID(MOST, LEAST);

        ledger.noneBeyond("Uuids.parse(text, UUID::new, throwing())",
                () -> sink = Uuids.parse(V4, UUID::new, UuidRefusal.throwing()), value);
        ledger.noneBeyond("Uuids.parse ranged, UUID::new",
                () -> sink = Uuids.parse(IN_BUFFER, FROM, TO, UUID::new, UuidRefusal.throwing()), value);
        ledger.noneBeyond("Uuids.parse StringBuilder, UUID::new",
                () -> sink = Uuids.parse(BUILDER, UUID::new, UuidRefusal.throwing()), value);
        ledger.noneBeyond("versions(4, 7) parser .parse, UUID::new",
                () -> sink = V4_OR_V7.parse(V4, UUID::new, UuidRefusal.throwing()), value);
        ledger.noneBeyond("versions(4, 7) parser .parse ranged, UUID::new",
                () -> sink = V4_OR_V7.parse(IN_BUFFER, FROM, TO, UUID::new, UuidRefusal.throwing()), value);
        ledger.noneBeyond("versions(4, 7) parser .parse StringBuilder, UUID::new",
                () -> sink = V4_OR_V7.parse(BUILDER, UUID::new, UuidRefusal.throwing()), value);
        ledger.noneBeyond("bound reader .read, UUID::new", () -> sink = THROWING_READER.read(V4), value);
        ledger.noneBeyond("bound reader .read ranged, UUID::new",
                () -> sink = THROWING_READER.read(IN_BUFFER, FROM, TO), value);
        ledger.noneBeyond("bound reader .read StringBuilder, UUID::new",
                () -> sink = THROWING_READER.read(BUILDER), value);

        ledger.none("Uuids.parse, a held value", () -> sink = Uuids.parse(V4, HELD, SENTINEL));
        ledger.none("Uuids.parse ranged, a held value", () -> sink = Uuids.parse(IN_BUFFER, FROM, TO, HELD, SENTINEL));
        ledger.none("Uuids.parse StringBuilder, a held value", () -> sink = Uuids.parse(BUILDER, HELD, SENTINEL));
        ledger.none("versions(4, 7) parser .parse, a held value", () -> sink = V4_OR_V7.parse(V4, HELD, SENTINEL));
        ledger.none("versions(4, 7) parser .parse ranged, a held value",
                () -> sink = V4_OR_V7.parse(IN_BUFFER, FROM, TO, HELD, SENTINEL));
        ledger.none("versions(4, 7) parser .parse StringBuilder, a held value",
                () -> sink = V4_OR_V7.parse(BUILDER, HELD, SENTINEL));
        ledger.none("bound reader .read, a held value", () -> sink = HELD_READER.read(V4));
        ledger.none("bound reader .read ranged, a held value", () -> sink = HELD_READER.read(IN_BUFFER, FROM, TO));
        ledger.none("bound reader .read StringBuilder, a held value", () -> sink = HELD_READER.read(BUILDER));

        ledger.none("Uuids.parse refused, a held sentinel", () -> sink = Uuids.parse(REFUSED, HELD, SENTINEL));
        ledger.none("Uuids.parse ranged refused, a held sentinel",
                () -> sink = Uuids.parse(REFUSED_IN_BUFFER, FROM, TO, HELD, SENTINEL));
        ledger.none("Uuids.parse StringBuilder refused, a held sentinel",
                () -> sink = Uuids.parse(REFUSED_BUILDER, HELD, SENTINEL));
        ledger.none("versions(4, 7) parser .parse refused, a held sentinel",
                () -> sink = V4_OR_V7.parse(REFUSED, HELD, SENTINEL));
        ledger.none("bound reader .read refused, a held sentinel", () -> sink = HELD_READER.read(REFUSED));
        ledger.none("bound reader .read ranged refused, a held sentinel",
                () -> sink = HELD_READER.read(REFUSED_IN_BUFFER, FROM, TO));
        ledger.none("bound reader .read StringBuilder refused, a held sentinel",
                () -> sink = HELD_READER.read(REFUSED_BUILDER));

        ledger.none("versions(4, 7) parser .parse constraint refused, a held sentinel",
                () -> sink = V4_OR_V7.parse(V1, HELD, SENTINEL));
        ledger.none("versions(4, 7) parser .parse ranged constraint refused, a held sentinel",
                () -> sink = V4_OR_V7.parse(V1_IN_BUFFER, FROM, TO, HELD, SENTINEL));
        ledger.none("versions(4, 7) parser .parse StringBuilder constraint refused, a held sentinel",
                () -> sink = V4_OR_V7.parse(V1_BUILDER, HELD, SENTINEL));
        ledger.none("bound reader .read constraint refused, a held sentinel", () -> sink = HELD_READER.read(V1));
        ledger.none("bound reader .read ranged constraint refused, a held sentinel",
                () -> sink = HELD_READER.read(V1_IN_BUFFER, FROM, TO));
        ledger.none("bound reader .read StringBuilder constraint refused, a held sentinel",
                () -> sink = HELD_READER.read(V1_BUILDER));

        ledger.throwsAtMost("Uuids.parse refused, throwing()", UuidSyntaxException.class,
                () -> sink = Uuids.parse(REFUSED, UUID::new, UuidRefusal.throwing()), 3976);
        ledger.throwsAtMost("versions(4, 7) parser .parse refused, throwing()", UuidSyntaxException.class,
                () -> sink = V4_OR_V7.parse(REFUSED, UUID::new, UuidRefusal.throwing()), 3976);
        ledger.throwsAtMost("versions(4, 7) parser .parse constraint refused, throwing()",
                UuidConstraintException.class, () -> sink = V4_OR_V7.parse(V1, UUID::new, UuidRefusal.throwing()),
                3880);
        ledger.throwsAtMost("bound reader .read refused, throwing()", UuidSyntaxException.class,
                () -> sink = THROWING_READER.read(REFUSED), 3976);
        ledger.throwsAtMost("bound reader .read constraint refused, throwing()", UuidConstraintException.class,
                () -> sink = THROWING_READER.read(V1), 3880);
    }
}
