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

import java.util.UUID;

/**
 * Thrown by {@link UuidParser#parse}, and by {@link UuidRefusal#throwing()} in any parse given it, when the text is
 * a UUID and the parser's options refuse it: a different type from
 * {@link UuidSyntaxException} so that text not of the form and a UUID outside the options are told apart.
 * {@link #constraint()} names the option and {@link #uuid()} is the UUID refused; the message is for reading, and may
 * change.
 */
public final class UuidConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the UUID, in the order a parser judges them. */
    public enum Constraint {

        /**
         * The UUID's {@link Uuids#variant} is not one {@code variants} admits, or {@code versions} is set and the
         * variant is not {@link UuidVariant#IETF}, the only one in which a UUID has a version.
         */
        VARIANT,

        /** The UUID is of the {@link UuidVariant#IETF} variant, and its {@link Uuids#version} is not one admitted. */
        VERSION
    }

    private final Constraint constraint;
    private final UUID uuid;

    UuidConstraintException(Constraint constraint, UUID uuid) {
        super(uuid + switch (constraint) {
            case VARIANT -> " is of the variant " + Uuids.variant(uuid) + ", which is not admitted";
            case VERSION -> " is version " + uuid.version() + ", which is not admitted";
        });
        this.constraint = constraint;
        this.uuid = uuid;
    }

    /** The option that refused the UUID. */
    public Constraint constraint() {
        return constraint;
    }

    public UUID uuid() {
        return uuid;
    }
}
