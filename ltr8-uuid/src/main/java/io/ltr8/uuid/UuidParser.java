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
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads a UUID as {@link Uuids#parse} does and judges it against the options: from {@link Uuids#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A UUID is judged in the order {@link Constraint} declares: its variant must be one of {@code variants} where
 * that list is not empty, and, where {@code versions} is not empty, of the {@link UuidVariant#IETF} variant, the only
 * one in which a UUID has a version; then its version must be one of {@code versions}. So a {@code versions}
 * constraint refuses a UUID of any other variant whether or not {@code variants} is set, {@link Uuids#NIL} and
 * {@link Uuids#MAX} among them.
 *
 * <p>Text is read as {@link Uuids} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class UuidParser {

    /** The parser of every UUID: no option set. */
    public static final UuidParser ANY = Uuids.parser().build();

    private static final int VERSIONS = 16;

    private final List<UuidVariant> variants;
    private final List<Integer> versions;
    /** The admitted variants as bits by ordinal, and the admitted versions as bits by value; 0 admits every one. */
    private final int variantBits;
    private final int versionBits;

    private UuidParser(Builder builder) {
        this.variants = builder.variants;
        this.versions = builder.versions;
        this.versionBits = bits(versions.stream().mapToInt(Integer::intValue).toArray());
        this.variantBits = versionBits != 0 ? 1 << UuidVariant.IETF.ordinal()
                : bits(variants.stream().mapToInt(UuidVariant::ordinal).toArray());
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
        UUID uuid = Uuids.read(text, from, to, true);
        Constraint broken = judge(uuid);
        if (broken != null) {
            throw new UuidConstraintException(broken, uuid);
        }
        return uuid;
    }

    /** The UUID {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<UUID> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The UUID {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<UUID> tryParse(CharSequence text, int from, int to) {
        UUID uuid = Uuids.read(text, from, to, false);
        return uuid == null || judge(uuid) != null ? Optional.empty() : Optional.of(uuid);
    }

    /** Whether {@link #parse(CharSequence)} would return a UUID. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a UUID. */
    public boolean isValid(CharSequence text, int from, int to) {
        UUID uuid = Uuids.read(text, from, to, false);
        return uuid != null && judge(uuid) == null;
    }

    /** The first option {@code uuid} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(UUID uuid) {
        return Optional.ofNullable(judge(Objects.requireNonNull(uuid, "uuid")));
    }

    public List<UuidVariant> variants() {
        return variants;
    }

    public List<Integer> versions() {
        return versions;
    }

    private Constraint judge(UUID uuid) {
        if (variantBits != 0 && (variantBits & 1 << Uuids.variant(uuid).ordinal()) == 0) {
            return Constraint.VARIANT;
        }
        return versionBits != 0 && (versionBits & 1 << uuid.version()) == 0 ? Constraint.VERSION : null;
    }

    /** The options of a {@link UuidParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private List<UuidVariant> variants = List.of();
        private List<Integer> versions = List.of();

        Builder() {
        }

        /** The variants admitted; empty, the default, admits every variant. */
        public Builder variants(Collection<UuidVariant> variants) {
            this.variants = List.copyOf(variants);
            return this;
        }

        /** The variants admitted; none, the default, admits every variant. */
        public Builder variants(UuidVariant... variants) {
            return variants(Arrays.asList(variants));
        }

        /**
         * The versions admitted, each 0 to 15; empty, the default, admits every version. Set, it admits only the
         * {@link UuidVariant#IETF} variant, the only one in which a UUID has a version.
         */
        public Builder versions(Collection<Integer> versions) {
            this.versions = List.copyOf(versions);
            return this;
        }

        /** The versions admitted, as {@link #versions(Collection)} takes them. */
        public Builder versions(int... versions) {
            return versions(Arrays.stream(versions).boxed().toList());
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the option, where {@code versions} holds a value outside 0 to 15,
         *         or is set while {@code variants} is set without {@link UuidVariant#IETF}, which would admit nothing
         */
        public UuidParser build() {
            for (int version : versions) {
                if (version < 0 || version >= VERSIONS) {
                    throw new IllegalArgumentException("versions holds " + version
                            + ", outside 0-15, the versions a UUID can have");
                }
            }
            if (!versions.isEmpty() && !variants.isEmpty() && !variants.contains(UuidVariant.IETF)) {
                throw new IllegalArgumentException("versions is set and variants " + variants + " does not hold "
                        + "IETF, the only variant in which a UUID has a version, so the parser would admit nothing");
            }
            return new UuidParser(this);
        }
    }
}
