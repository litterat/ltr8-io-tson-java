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

import io.ltr8.uuid.UuidConstraintException.Constraint;
import io.ltr8.uuid.UuidOptionRefusal.Option;
import io.ltr8.uuid.UuidOptionRefusal.Violation;
import io.ltr8.uuid.UuidSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads a UUID as {@link Uuids#parse} does and judges it against the options: from {@link Uuids#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A UUID is judged in the order {@link Constraint} declares: its variant must be one of {@code variants} where
 * that list is set, and, where {@code versions} is set, of the {@link UuidVariant#IETF} variant, the only one in which
 * a UUID has a version; then its version must be one of {@code versions}. So a {@code versions}
 * constraint refuses a UUID of any other variant whether or not {@code variants} is set, {@link Uuids#NIL} and
 * {@link Uuids#MAX} among them.
 *
 * <p>The caller decides what a parse builds: {@link #parse(CharSequence, UuidValue, UuidRefusal)} takes the function
 * that makes the value and the one that answers a refusal, and {@link #reader} binds the two once.
 * {@link #parse(CharSequence)} is that form with {@code UUID::new} and {@link UuidRefusal#throwing()}.
 * {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what the options
 * admit.
 *
 * <p>Text is read as {@link Uuids} reads it: by index, copied only by {@link UuidRefusal#throwing()} for its message,
 * and taken whole or as a range {@code [from, to)}, or a range of octets in a {@code byte[]}. It must not change
 * during a call, and nothing retains it after the call returns.
 */
public final class UuidParser {

    /** The parser of every UUID: no option set. */
    public static final UuidParser ANY = Uuids.parser().build();

    private static final int VERSIONS = 16;
    private static final int LENGTH = 36;
    /** The value of each hexadecimal digit of ASCII, by its code; -1 for every other character. */
    private static final byte[] NIBBLES = new byte[128];

    static {
        Arrays.fill(NIBBLES, (byte) -1);
        for (int digit = 0; digit < 16; digit++) {
            NIBBLES[Character.forDigit(digit, 16)] = (byte) digit;
            NIBBLES[Character.toUpperCase(Character.forDigit(digit, 16))] = (byte) digit;
        }
    }

    private static final UuidValue<UUID> NEW_UUID = UUID::new;
    private static final UuidValue<Optional<UUID>> PRESENT = (most, least) -> Optional.of(new UUID(most, least));
    private static final UuidRefusal<Optional<UUID>> EMPTY = new Answer<>(Optional.empty());
    private static final UuidValue<Boolean> ADMITTED = (most, least) -> Boolean.TRUE;
    private static final UuidRefusal<Boolean> REFUSED = new Answer<>(Boolean.FALSE);

    private final List<UuidVariant> variants;
    private final List<Integer> versions;
    /** The admitted variants as bits by ordinal, and the admitted versions as bits by value; 0 admits every one. */
    private final int variantBits;
    private final int versionBits;

    /** From a builder {@link Builder#validate} has found nothing wrong with, so every version fits an {@code int}. */
    private UuidParser(Builder builder) {
        this.variants = builder.variants == null ? List.of() : builder.variants;
        this.versions = builder.versions == null ? List.of()
                : builder.versions.stream().map(Math::toIntExact).toList();
        this.versionBits = bits(versions.stream().mapToInt(Integer::intValue).toArray());
        this.variantBits = bits(variants.stream().mapToInt(UuidVariant::ordinal).toArray());
    }

    private static int bits(int[] values) {
        int bits = 0;
        for (int value : values) {
            bits |= 1 << value;
        }
        return bits;
    }

    /**
     * The UUID {@code text} names, if the options admit it.
     *
     * @throws UuidSyntaxException if the text is not a UUID's 36-character form
     * @throws UuidConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public UUID parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The UUID {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws UuidSyntaxException if the text is not a UUID's 36-character form
     * @throws UuidConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public UUID parse(CharSequence text, int from, int to) {
        return read(text, from, to, NEW_UUID, UuidRefusal.throwing());
    }

    /**
     * What {@code value} makes of the UUID {@code text} names, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, so a refused UUID is never made, and whatever either function returns
     * or throws is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, UuidValue<T> value, UuidRefusal<T> refusal) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length(), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, UuidValue, UuidRefusal)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, UuidValue<T> value, UuidRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /**
     * This parser with {@code value} and {@code refusal} bound to it, for a caller that reads many texts with the
     * same two functions.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> UuidReader<T> reader(UuidValue<T> value, UuidRefusal<T> refusal) {
        return new UuidReader<>(this, value, refusal);
    }

    /** The UUID {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<UUID> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The UUID {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<UUID> tryParse(CharSequence text, int from, int to) {
        return read(text, from, to, PRESENT, EMPTY);
    }

    /** Whether {@link #parse(CharSequence)} would return a UUID. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a UUID. */
    public boolean isValid(CharSequence text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /**
     * The UUID the octets of {@code text} over {@code [from, to)} name, as ASCII or UTF-8, if the options admit it:
     * {@link #parse(CharSequence, int, int)} of the text they hold, read in place. A refusal's index counts octets
     * into {@code text}; every octet before it is an ASCII character, so it counts characters too.
     *
     * @throws UuidSyntaxException if the text is not a UUID's 36-character form
     * @throws UuidConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public UUID parse(byte[] text, int from, int to) {
        return read(text, from, to, NEW_UUID, UuidRefusal.throwing());
    }

    /**
     * {@link #parse(CharSequence, int, int, UuidValue, UuidRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them. A refusal function is handed the octets
     * as a {@link CharSequence} whose every character is the octet of its value.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, UuidValue<T> value, UuidRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /** The UUID the octets over {@code [from, to)} name, or empty where they are not one or it is refused. */
    public Optional<UUID> tryParse(byte[] text, int from, int to) {
        return read(text, from, to, PRESENT, EMPTY);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a UUID. */
    public boolean isValid(byte[] text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /** The first option {@code uuid} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(UUID uuid) {
        Objects.requireNonNull(uuid, "uuid");
        return Optional.ofNullable(judge(uuid.getMostSignificantBits(), uuid.getLeastSignificantBits()));
    }

    /** The variants admitted, as given; empty where every variant is, no parser holding an empty list. */
    public List<UuidVariant> variants() {
        return variants;
    }

    /** The versions admitted, as given; empty where every version is, no parser holding an empty list. */
    public List<Integer> versions() {
        return versions;
    }

    /**
     * The read behind every form. {@code tryParse} and {@code isValid} pass functions of the library's own that build
     * no refusal, so that they catch nothing.
     *
     * <p>The exact form is read first, and only admits: anything it does not take goes to {@link #scan}, which alone
     * says why, so a refusal's reason and index are the scan's. A refusal of the library's own answers the same
     * whatever the reason, so the text is not scanned for one.
     */
    <T> T read(CharSequence text, int from, int to, UuidValue<T> value, UuidRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        if (to - from == LENGTH && text.charAt(from + 8) == '-' && text.charAt(from + 13) == '-'
                && text.charAt(from + 18) == '-' && text.charAt(from + 23) == '-') {
            long first = digits(text, from, 8);
            long second = digits(text, from + 9, 4);
            long third = digits(text, from + 14, 4);
            long fourth = digits(text, from + 19, 4);
            long fifth = digits(text, from + 24, 12);
            if ((first | second | third | fourth | fifth) >= 0) {
                long most = first << 32 | second << 16 | third;
                long least = fourth << 48 | fifth;
                Constraint broken = judge(most, least);
                return broken == null ? value.of(most, least)
                        : refusal.constraint(text, from, to, broken, most, least);
            }
        }
        return refusal instanceof Answer<T> answer ? answer.answer() : scan(text, from, to, value, refusal);
    }

    /**
     * {@link #read(CharSequence, int, int, UuidValue, UuidRefusal)} of octets, each the character of its value. A
     * caller's refusal is handed the octets as a {@link CharSequence}, made only for it.
     */
    <T> T read(byte[] text, int from, int to, UuidValue<T> value, UuidRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        if (to - from == LENGTH && text[from + 8] == '-' && text[from + 13] == '-' && text[from + 18] == '-'
                && text[from + 23] == '-') {
            long first = digits(text, from, 8);
            long second = digits(text, from + 9, 4);
            long third = digits(text, from + 14, 4);
            long fourth = digits(text, from + 19, 4);
            long fifth = digits(text, from + 24, 12);
            if ((first | second | third | fourth | fifth) >= 0) {
                long most = first << 32 | second << 16 | third;
                long least = fourth << 48 | fifth;
                Constraint broken = judge(most, least);
                if (broken == null) {
                    return value.of(most, least);
                }
                return refusal instanceof Answer<T> answer ? answer.answer()
                        : refusal.constraint(new Octets(text), from, to, broken, most, least);
            }
        }
        return refusal instanceof Answer<T> answer ? answer.answer() : scan(new Octets(text), from, to, value, refusal);
    }

    /**
     * The value of the {@code count} hexadecimal digits from {@code at}, or a negative number where one is not a
     * digit: a -1 shifted left at most 44 places keeps its sign.
     */
    private static long digits(CharSequence text, int at, int count) {
        long digits = 0;
        for (int i = at, end = at + count; i < end; i++) {
            digits = digits << 4 | nibble(text.charAt(i));
        }
        return digits;
    }

    private static long digits(byte[] text, int at, int count) {
        long digits = 0;
        for (int i = at, end = at + count; i < end; i++) {
            digits = digits << 4 | nibble(text[i] & 0xFF);
        }
        return digits;
    }

    /** The digit's value, or -1: past U+007F, {@code 0x7F - c} is negative and its sign fills every bit. */
    private static int nibble(int c) {
        return NIBBLES[c & 0x7F] | (0x7F - c) >> 31;
    }

    /**
     * Reads one character at a time, stopping at the first out of place: the one judge of why a text is refused, and
     * the reading {@link #read} is proved against.
     */
    <T> T scan(CharSequence text, int from, int to, UuidValue<T> value, UuidRefusal<T> refusal) {
        int end = to - from > LENGTH ? from + LENGTH : to;
        long most = 0;
        long least = 0;
        // Each character is judged before the length, so that the refusal names the same index in every port, whose
        // strings count a character outside ASCII in units of their own.
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            int at = i - from;
            if (at == 8 || at == 13 || at == 18 || at == 23) {
                if (c != '-') {
                    return refusal.syntax(text, from, to, Reason.SEPARATOR, i);
                }
                continue;
            }
            int digit = hexDigit(c);
            if (digit < 0) {
                return refusal.syntax(text, from, to, Reason.DIGIT, i);
            }
            if (at < 18) {
                most = most << 4 | digit;
            } else {
                least = least << 4 | digit;
            }
        }
        if (to - from != LENGTH) {
            return refusal.syntax(text, from, to, Reason.LENGTH, end);
        }
        Constraint broken = judge(most, least);
        return broken == null ? value.of(most, least) : refusal.constraint(text, from, to, broken, most, least);
    }

    /** {@link Character#digit} is not used: it takes the digits of every script, a fullwidth one among them. */
    private static int hexDigit(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    /** Judged on the two halves, so that a UUID the options refuse is never made to be judged. */
    private Constraint judge(long most, long least) {
        UuidVariant variant = Uuids.variant(least);
        if (variantBits != 0 && (variantBits & 1 << variant.ordinal()) == 0) {
            return Constraint.VARIANTS;
        }
        if (versionBits == 0) {
            return null;
        }
        // A UUID of another variant has no version, so versions refuses it whatever its version bits hold.
        return variant == UuidVariant.IETF && (versionBits & 1 << (int) (most >>> 12 & 0xF)) != 0
                ? null : Constraint.VERSIONS;
    }

    /** The answer of {@code tryParse} and {@code isValid} to every refusal, a constant, so that none allocates. */
    private record Answer<T>(T answer) implements UuidRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
            return answer;
        }
    }

    /**
     * Octets read as text, each the character of its value, so that an index into it is an index into the array. A
     * view, made for a caller's refusal: what it returns from {@code toString} and {@code subSequence} is a copy.
     */
    private static final class Octets implements CharSequence {

        private final byte[] octets;

        Octets(byte[] octets) {
            this.octets = octets;
        }

        @Override
        public int length() {
            return octets.length;
        }

        @Override
        public char charAt(int index) {
            return (char) (octets[index] & 0xFF);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            Objects.checkFromToIndex(start, end, octets.length);
            return new String(octets, start, end - start, StandardCharsets.ISO_8859_1);
        }

        @Override
        public String toString() {
            return new String(octets, StandardCharsets.ISO_8859_1);
        }
    }

    /**
     * The options of a {@link UuidParser}, each unset until given; an option given twice is the second. A list is
     * the set it holds, so an empty one admits no UUID and is refused, where an unset one admits every UUID.
     */
    public static final class Builder {

        /** Each null where unset. */
        private List<UuidVariant> variants;
        private List<Long> versions;

        Builder() {
        }

        /** The variants admitted; unset, every variant is. */
        public Builder variants(Collection<UuidVariant> variants) {
            this.variants = List.copyOf(variants);
            return this;
        }

        /** The variants admitted, as {@link #variants(Collection)} takes them. */
        public Builder variants(UuidVariant... variants) {
            return variants(Arrays.asList(variants));
        }

        /**
         * The versions admitted, each 0 to 15; unset, every version is. Set, it admits only the
         * {@link UuidVariant#IETF} variant, the only one in which a UUID has a version.
         */
        public Builder versions(Collection<Integer> versions) {
            this.versions = versions.stream().map(Integer::longValue).toList();
            return this;
        }

        /**
         * The versions admitted, as {@link #versions(Collection)} takes them. A {@code long}, so that a value of any
         * width is judged as given, never narrowed into the range on its way in.
         */
        public Builder versions(long... versions) {
            this.versions = Arrays.stream(versions).boxed().toList();
            return this;
        }

        /**
         * Judges the options set so far and calls {@code refusal} once for each violation, in this order:
         * {@code variants}, then {@code versions}, set to an empty list, as {@code EMPTY}; each value of
         * {@code versions} outside 0 to 15, in the order given, as {@code VERSIONS} {@code OUT_OF_RANGE} with that
         * value; then {@code versions} set while {@code variants} is set without {@link UuidVariant#IETF}, as
         * {@code VERSIONS} {@code CONFLICT} with {@code VARIANTS}. Options a parser can be built with call it not at
         * all. It builds nothing and throws nothing of its own: what {@code refusal} throws ends it.
         *
         * @throws NullPointerException if {@code refusal} is null
         */
        public void validate(UuidOptionRefusal refusal) {
            Objects.requireNonNull(refusal, "refusal");
            if (variants != null && variants.isEmpty()) {
                refusal.refuse(Option.VARIANTS, Violation.EMPTY, null, 0);
            }
            if (versions == null) {
                return;
            }
            if (versions.isEmpty()) {
                refusal.refuse(Option.VERSIONS, Violation.EMPTY, null, 0);
            }
            for (long version : versions) {
                if (version < 0 || version >= VERSIONS) {
                    refusal.refuse(Option.VERSIONS, Violation.OUT_OF_RANGE, null, version);
                }
            }
            if (!versions.isEmpty() && variants != null && !variants.isEmpty()
                    && !variants.contains(UuidVariant.IETF)) {
                refusal.refuse(Option.VERSIONS, Violation.CONFLICT, Option.VARIANTS, 0);
            }
        }

        /**
         * The parser of these options: {@link #validate} with a refusal that throws at the first violation.
         *
         * @throws IllegalArgumentException naming the option, where {@code variants} or {@code versions} is empty,
         *         {@code versions} holds a value outside 0 to 15, or is set while {@code variants} is set without
         *         {@link UuidVariant#IETF}: each would admit nothing
         */
        public UuidParser build() {
            validate(this::refuse);
            return new UuidParser(this);
        }

        private void refuse(Option option, Violation violation, Option other, long value) {
            throw new IllegalArgumentException(switch (violation) {
                case EMPTY -> option.name().toLowerCase(Locale.ROOT) + " is empty, so the parser would admit nothing";
                case OUT_OF_RANGE -> "versions holds " + value + ", outside 0-15, the versions a UUID can have";
                case CONFLICT -> "versions is set and variants " + variants + " does not hold IETF, the only "
                        + "variant in which a UUID has a version, so the parser would admit nothing";
            });
        }
    }
}
