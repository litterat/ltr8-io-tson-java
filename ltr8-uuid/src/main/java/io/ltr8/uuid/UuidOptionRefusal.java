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

/**
 * Answers an option of a {@link UuidParser.Builder} that no parser can be built with, given as arguments and not as
 * an exception: what {@link UuidParser.Builder#validate} calls once for each violation, so that the caller, who holds
 * the values it set, words its own refusal. {@link UuidParser.Builder#build()} is its caller with a refusal that
 * throws.
 */
@FunctionalInterface
public interface UuidOptionRefusal {

    /** An option of {@link UuidParser.Builder}. */
    enum Option {

        /** {@link UuidParser.Builder#variants(java.util.Collection)}. */
        VARIANTS,

        /** {@link UuidParser.Builder#versions(java.util.Collection)}. */
        VERSIONS
    }

    /** What is wrong with an option. */
    enum Violation {

        /** The option is set to an empty list, which admits no UUID. */
        EMPTY,

        /** A value the option holds is not one a UUID can have: a version outside 0 to 15. */
        OUT_OF_RANGE,

        /**
         * The option and the other admit no UUID between them: {@code versions} is set while {@code variants} is set
         * without {@link UuidVariant#IETF}, the only variant in which a UUID has a version.
         */
        CONFLICT
    }

    /**
     * Answers one violation. Whatever it throws ends the judgement and is the caller's.
     *
     * @param option the option that is wrong
     * @param violation what is wrong with it
     * @param other the option it conflicts with where {@code violation} is {@link Violation#CONFLICT}, and null
     *        otherwise
     * @param value the value refused where {@code violation} is {@link Violation#OUT_OF_RANGE}, as given, and 0
     *        otherwise
     */
    void refuse(Option option, Violation violation, Option other, long value);
}
