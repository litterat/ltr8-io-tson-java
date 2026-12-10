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

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Functions over {@link java.util.UUID}, which is the value: it is immutable, equal by its 128 bits, and holds any
 * 128 bits, so this library defines no type of its own. What {@code UUID} answers correctly is left to it:
 * {@link UUID#toString()} writes the text in lower case, and {@link UUID#getMostSignificantBits()},
 * {@link UUID#getLeastSignificantBits()} and {@link UUID#UUID(long, long)} are the two 64-bit halves. What it lacks
 * or answers otherwise is here: text read strictly ({@link #parse}, {@link #tryParse}, {@link #isValid},
 * {@link #parse(CharSequence, UuidValue, UuidRefusal)} where the caller decides what is built, and {@link #parser()}
 * for a parser that admits only some variants or versions), the text written into the caller's buffer
 * ({@link #writeText}), the variant as a family
 * ({@link #variant}), the version where the variant gives it one ({@link #version}), the time of every time-based
 * version ({@link #unixMillis}, {@link #timestampField}, {@link #timestampInstant}), the 16 octets
 * ({@link #toBytes}, {@link #ofBytes}) and their order ({@link #OCTET_ORDER}). {@link UUID#version()} is the raw
 * four bits of the version field whatever the variant.
 *
 * <p>Nothing here makes a UUID of any version: there is no clock, no randomness and no hashing. Every function
 * refuses a null argument with a {@link NullPointerException} naming it.
 *
 * <p>Text is any {@link CharSequence}, read in place by index: a parse copies none of it, a {@code String} included,
 * unless it throws a refusal, and every form also takes a range {@code [from, to)} of a larger buffer. Text held as
 * ASCII or UTF-8 octets is read in place from a range of a {@code byte[]}. The sequence or array must not change
 * during a call, and nothing retains it after the call returns.
 */
public final class Uuids {

    /** The UUID whose 128 bits are all 0, {@code 00000000-0000-0000-0000-000000000000}, which says "no UUID here". */
    public static final UUID NIL = new UUID(0L, 0L);

    /**
     * The UUID whose 128 bits are all 1, {@code ffffffff-ffff-ffff-ffff-ffffffffffff}, the greatest in
     * {@link #OCTET_ORDER}: a marker such as the end of a list. In {@link UUID#compareTo} it is not the greatest.
     */
    public static final UUID MAX = new UUID(-1L, -1L);

    /**
     * Orders by the 16 octets as unsigned numbers, the first most significant: the order of the text in lower case,
     * and the order RFC 9562 designs versions 6 and 7 to sort in by time. {@link UUID#compareTo}, the natural order,
     * compares each 64-bit half as a signed number instead, and cannot be changed: it puts
     * {@code 80000000-0000-0000-0000-000000000000} before {@code 7fffffff-ffff-ffff-ffff-ffffffffffff}, and this puts
     * it after. So a sort, a {@link java.util.TreeMap} or a {@code sorted()} that should follow the octets is given
     * this comparator. It is consistent with {@link UUID#equals}, and refuses a null UUID.
     */
    public static final Comparator<UUID> OCTET_ORDER = Uuids::compareOctets;

    /** The seconds from 1582-10-15T00:00:00Z, where the time of versions 1 and 6 counts from, to 1970-01-01. */
    private static final long GREGORIAN_TO_UNIX_SECONDS = 12_219_292_800L;
    private static final long GREGORIAN_TO_UNIX_MILLIS = GREGORIAN_TO_UNIX_SECONDS * 1_000L;
    private static final long INTERVALS_PER_SECOND = 10_000_000L;
    private static final long INTERVALS_PER_MILLI = 10_000L;
    private static final long NANOS_PER_INTERVAL = 100L;

    private static final int TEXT_LENGTH = 36;
    private static final int OCTETS = 16;
    private static final byte[] DIGITS = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

    private Uuids() {
    }

    /**
     * Reads a UUID from its text: exactly 36 characters, groups of 8, 4, 4, 4 and 12 hexadecimal digits separated by
     * single hyphens. A digit is {@code 0} to {@code 9}, {@code a} to {@code f} or {@code A} to {@code F}, and the
     * cases may be mixed. Nothing else is accepted: no braces, no {@code urn:uuid:} prefix, no form without hyphens,
     * no space before or after, no group shorter or longer than its place, and no digit of another script.
     * {@link UUID#fromString} accepts some of those, {@code 1-2-3-4-5} among them.
     *
     * @param text the text to read; not null
     * @return the UUID the text names
     * @throws UuidSyntaxException if the text is not in that form, naming the first character that is out of place,
     *         or the length where every character up to the 36th is as the form requires
     * @throws NullPointerException if {@code text} is null
     */
    public static UUID parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Reads a UUID from the text {@code text} holds over {@code [from, to)}, as {@link #parse(CharSequence)} reads a
     * whole text. A refusal's {@link UuidSyntaxException#index()} is into {@code text}, not into the range.
     *
     * @param text the sequence holding the text; not null
     * @param from the index of the text's first character
     * @param to the index after the text's last character
     * @return the UUID the text names
     * @throws UuidSyntaxException if the text is not in that form
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static UUID parse(CharSequence text, int from, int to) {
        return UuidParser.ANY.parse(text, from, to);
    }

    /**
     * What {@code value} makes of the UUID {@code text} names, and otherwise what {@code refusal} answers:
     * {@link UuidParser#parse(CharSequence, UuidValue, UuidRefusal)} of {@link UuidParser#ANY}, which refuses only
     * text not of the form.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, UuidValue<T> value, UuidRefusal<T> refusal) {
        return UuidParser.ANY.parse(text, value, refusal);
    }

    /**
     * {@link #parse(CharSequence, UuidValue, UuidRefusal)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, int from, int to, UuidValue<T> value, UuidRefusal<T> refusal) {
        return UuidParser.ANY.parse(text, from, to, value, refusal);
    }

    /** The UUID {@code text} names, or empty where {@link #parse(CharSequence)} would refuse it. */
    public static Optional<UUID> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The UUID {@code text} names over {@code [from, to)}, or empty where {@link #parse(CharSequence, int, int)} would
     * refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<UUID> tryParse(CharSequence text, int from, int to) {
        return UuidParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@link #parse(CharSequence)} would return a UUID. */
    public static boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return a UUID.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        return UuidParser.ANY.isValid(text, from, to);
    }

    /**
     * Reads a UUID from the octets of {@code text} over {@code [from, to)}, as ASCII or UTF-8:
     * {@link UuidParser#parse(byte[], int, int)} of {@link UuidParser#ANY}.
     *
     * @throws UuidSyntaxException if the text is not a UUID's 36-character form
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static UUID parse(byte[] text, int from, int to) {
        return UuidParser.ANY.parse(text, from, to);
    }

    /**
     * {@link UuidParser#parse(byte[], int, int, UuidValue, UuidRefusal)} of {@link UuidParser#ANY}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(byte[] text, int from, int to, UuidValue<T> value, UuidRefusal<T> refusal) {
        return UuidParser.ANY.parse(text, from, to, value, refusal);
    }

    /** The UUID the octets over {@code [from, to)} name, or empty where {@link #parse(byte[], int, int)} refuses. */
    public static Optional<UUID> tryParse(byte[] text, int from, int to) {
        return UuidParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a UUID. */
    public static boolean isValid(byte[] text, int from, int to) {
        return UuidParser.ANY.isValid(text, from, to);
    }

    /**
     * Writes the text of the UUID whose halves are {@code most} and {@code least}, as {@link UUID#UUID(long, long)}
     * takes them, into {@code destination} from {@code offset}: 36 ASCII octets, RFC 9562's form in lower case, the
     * same as {@link UUID#toString()}.
     *
     * @return the index after the last octet written, {@code offset + 36}
     * @throws IndexOutOfBoundsException if {@code destination} holds fewer than 36 octets from {@code offset}, before
     *         anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeText(long most, long least, byte[] destination, int offset) {
        Objects.checkFromIndexSize(offset, TEXT_LENGTH, Objects.requireNonNull(destination, "destination").length);
        int at = writeDigits(most >>> 32, 8, destination, offset);
        destination[at] = '-';
        at = writeDigits(most >>> 16, 4, destination, at + 1);
        destination[at] = '-';
        at = writeDigits(most, 4, destination, at + 1);
        destination[at] = '-';
        at = writeDigits(least >>> 48, 4, destination, at + 1);
        destination[at] = '-';
        return writeDigits(least, 12, destination, at + 1);
    }

    /**
     * Appends the text of the UUID whose halves are {@code most} and {@code least} to {@code destination}, as
     * {@link #writeText(long, long, byte[], int)} writes it. The builder grows as it does for any append.
     *
     * @throws NullPointerException if {@code destination} is null
     */
    public static void writeText(long most, long least, StringBuilder destination) {
        int at = Objects.requireNonNull(destination, "destination").length();
        // Set in place rather than appended one at a time: each append checks the capacity again.
        destination.setLength(at + TEXT_LENGTH);
        at = setDigits(most >>> 32, 8, destination, at);
        destination.setCharAt(at, '-');
        at = setDigits(most >>> 16, 4, destination, at + 1);
        destination.setCharAt(at, '-');
        at = setDigits(most, 4, destination, at + 1);
        destination.setCharAt(at, '-');
        at = setDigits(least >>> 48, 4, destination, at + 1);
        destination.setCharAt(at, '-');
        setDigits(least, 12, destination, at + 1);
    }

    /** The last {@code count} digits of {@code value}, the most significant first; the index after them. */
    private static int writeDigits(long value, int count, byte[] destination, int at) {
        for (int i = at + count - 1; i >= at; i--) {
            destination[i] = DIGITS[(int) value & 0xF];
            value >>>= 4;
        }
        return at + count;
    }

    private static int setDigits(long value, int count, StringBuilder destination, int at) {
        for (int i = at + count - 1; i >= at; i--) {
            destination.setCharAt(i, (char) DIGITS[(int) value & 0xF]);
            value >>>= 4;
        }
        return at + count;
    }

    /**
     * Makes a {@link UuidParser} that admits only the variants and versions given. Each option is unset until given,
     * and a parser with none set admits every UUID, as {@link UuidParser#ANY} does.
     */
    public static UuidParser.Builder parser() {
        return new UuidParser.Builder();
    }

    /**
     * Makes a UUID from its 16 octets, the first the most significant: the first octet is the first two digits of
     * the text. The array is read and not kept, so changing it later changes nothing.
     *
     * @param octets exactly 16 octets; not null
     * @return the UUID of those octets
     * @throws IllegalArgumentException if {@code octets} does not hold exactly 16
     * @throws NullPointerException if {@code octets} is null
     */
    public static UUID ofBytes(byte[] octets) {
        Objects.requireNonNull(octets, "octets");
        if (octets.length != OCTETS) {
            throw new IllegalArgumentException("expected 16 octets, found " + octets.length);
        }
        return ofBytes(octets, 0);
    }

    /**
     * Makes a UUID from the 16 octets of {@code octets} from {@code offset}, read in place as
     * {@link #ofBytes(byte[])} reads a whole array.
     *
     * @throws IndexOutOfBoundsException if {@code octets} holds fewer than 16 from {@code offset}
     * @throws NullPointerException if {@code octets} is null
     */
    public static UUID ofBytes(byte[] octets, int offset) {
        Objects.checkFromIndexSize(offset, OCTETS, Objects.requireNonNull(octets, "octets").length);
        long most = 0;
        long least = 0;
        for (int i = offset; i < offset + 8; i++) {
            most = most << 8 | (octets[i] & 0xFF);
            least = least << 8 | (octets[i + 8] & 0xFF);
        }
        return new UUID(most, least);
    }

    /**
     * The 16 octets of {@code uuid}, the first the most significant, in a new array on each call that the caller may
     * change.
     *
     * @throws NullPointerException if {@code uuid} is null
     */
    public static byte[] toBytes(UUID uuid) {
        byte[] octets = new byte[OCTETS];
        toBytes(uuid, octets, 0);
        return octets;
    }

    /**
     * Writes the 16 octets of {@code uuid} into {@code destination} from {@code offset}, in the order
     * {@link #toBytes(UUID)} gives them.
     *
     * @return the index after the last octet written, {@code offset + 16}
     * @throws IndexOutOfBoundsException if {@code destination} holds fewer than 16 octets from {@code offset}, before
     *         anything is written
     * @throws NullPointerException if an argument is null
     */
    public static int toBytes(UUID uuid, byte[] destination, int offset) {
        Objects.requireNonNull(uuid, "uuid");
        Objects.checkFromIndexSize(offset, OCTETS, Objects.requireNonNull(destination, "destination").length);
        long most = uuid.getMostSignificantBits();
        long least = uuid.getLeastSignificantBits();
        for (int i = 0; i < 8; i++) {
            destination[offset + i] = (byte) (most >>> (56 - 8 * i));
            destination[offset + i + 8] = (byte) (least >>> (56 - 8 * i));
        }
        return offset + OCTETS;
    }

    /**
     * The family whose layout {@code uuid} follows, read from the leading bits of its ninth octet: the first
     * hexadecimal digit of the fourth group of its text. {@link UUID#variant()} answers the same bits as a number.
     *
     * @throws NullPointerException if {@code uuid} is null
     */
    public static UuidVariant variant(UUID uuid) {
        return variant(Objects.requireNonNull(uuid, "uuid").getLeastSignificantBits());
    }

    static UuidVariant variant(long least) {
        int top = (int) (least >>> 60);
        if (top < 0x8) {
            return UuidVariant.NCS_COMPATIBLE;
        }
        if (top < 0xC) {
            return UuidVariant.IETF;
        }
        if (top < 0xE) {
            return UuidVariant.MICROSOFT_COMPATIBLE;
        }
        return UuidVariant.RESERVED_FUTURE;
    }

    /**
     * The version of {@code uuid}, saying how it was made: the version field, 0 to 15 as it is, present only where
     * the variant is {@link UuidVariant#IETF}, and empty for every other variant, {@link #NIL} and {@link #MAX}
     * among them. A version says how a UUID was made only within the IETF variant; in another family the same four
     * bits are part of a layout RFC 9562 does not define, so {@link UUID#version()}, which answers them whatever the
     * variant, can report a version the UUID does not have. Within the IETF variant the field is answered even
     * where RFC 9562 gives the value no meaning: 0, and 9 to 15. Of the rest, 1 and 6 count time from 1582, 7 counts
     * time from 1970, 3 and 5 are made from a name by hashing, 4 is random, 8 is for a layout of the maker's own, and
     * 2 is kept for DCE security.
     *
     * @throws NullPointerException if {@code uuid} is null
     */
    public static OptionalInt version(UUID uuid) {
        if (variant(uuid) != UuidVariant.IETF) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(uuid.version());
    }

    /**
     * The timestamp field of {@code uuid} exactly as RFC 9562 lays it out, present only where its {@link #version} is
     * 1, 6 or 7, so only in the variant {@link UuidVariant#IETF}. Its unit depends on that version, which
     * {@link #version} says:
     *
     * <ul>
     *   <li>Versions 1 and 6: a count of 100-nanosecond intervals since 1582-10-15T00:00:00Z, the start of the
     *       Gregorian calendar, in 60 bits, so from 0 to 2<sup>60</sup> - 1. Version 1 holds its lowest 32 bits
     *       first, then the next 16, then the highest 12 after the version; version 6 holds the highest 48 first,
     *       then the lowest 12 after the version. The latest time either can hold is in the year 5236.</li>
     *   <li>Version 7: a count of milliseconds since 1970-01-01T00:00:00Z, leap seconds not counted, in its first 48
     *       bits, so from 0 to 2<sup>48</sup> - 1. The latest time it can hold is in the year 10889. Whatever finer
     *       fraction of a millisecond its maker may have put in the bits that follow the version is not read.</li>
     * </ul>
     *
     * <p>The time is read as UTC. RFC 9562 lets a maker of version 1 that has no UTC use its local time instead, so such
     * a UUID's time is off by its maker's offset, which nothing in the UUID records. Empty for every other version,
     * version 2 among them, whose time RFC 9562 does not lay out, and for every other variant.
     * {@link UUID#timestamp()} differs: it answers the same count for version 1 alone, and throws for every other.
     *
     * @throws NullPointerException if {@code uuid} is null
     */
    public static OptionalLong timestampField(UUID uuid) {
        long field = field(uuid);
        return field < 0 ? OptionalLong.empty() : OptionalLong.of(field);
    }

    /**
     * The time {@code uuid} carries as milliseconds since 1970-01-01T00:00:00Z, leap seconds not counted, present
     * where {@link #timestampField} is. Exact for version 7. For versions 1 and 6 it is the millisecond the time falls
     * in, rounded toward the past, so a time before 1970 is negative and never rounded up to the millisecond after it.
     * Every value is from -12,219,292,800,000, the start of 1582-10-15, to 2<sup>48</sup> - 1.
     *
     * @throws NullPointerException if {@code uuid} is null
     */
    public static OptionalLong unixMillis(UUID uuid) {
        long field = field(uuid);
        if (field < 0) {
            return OptionalLong.empty();
        }
        // The count is divided while it is not negative, before the epoch moves, so that the division floors.
        return OptionalLong.of(uuid.version() == 7 ? field : field / INTERVALS_PER_MILLI - GREGORIAN_TO_UNIX_MILLIS);
    }

    /**
     * The time {@code uuid} carries as an {@link Instant}, present where {@link #timestampField} is, and exact: to
     * the 100 nanoseconds for versions 1 and 6, to the millisecond for version 7. Its {@link Instant#toEpochMilli()}
     * is {@link #unixMillis}.
     *
     * @throws NullPointerException if {@code uuid} is null
     */
    public static Optional<Instant> timestampInstant(UUID uuid) {
        long field = field(uuid);
        if (field < 0) {
            return Optional.empty();
        }
        if (uuid.version() == 7) {
            return Optional.of(Instant.ofEpochMilli(field));
        }
        return Optional.of(Instant.ofEpochSecond(field / INTERVALS_PER_SECOND - GREGORIAN_TO_UNIX_SECONDS,
                field % INTERVALS_PER_SECOND * NANOS_PER_INTERVAL));
    }

    /** The timestamp field, or -1 where there is none: no field is negative, so no caller unwraps an optional. */
    private static long field(UUID uuid) {
        int version = version(uuid).orElse(-1);
        long most = uuid.getMostSignificantBits();
        return switch (version) {
            case 1 -> (most & 0x0FFFL) << 48 | ((most >>> 16) & 0xFFFFL) << 32 | most >>> 32;
            case 6 -> (most >>> 16) << 12 | (most & 0x0FFFL);
            case 7 -> most >>> 16;
            default -> -1;
        };
    }

    private static int compareOctets(UUID o1, UUID o2) {
        Objects.requireNonNull(o1, "o1");
        Objects.requireNonNull(o2, "o2");
        int first = Long.compareUnsigned(o1.getMostSignificantBits(), o2.getMostSignificantBits());
        return first != 0 ? first : Long.compareUnsigned(o1.getLeastSignificantBits(), o2.getLeastSignificantBits());
    }
}
