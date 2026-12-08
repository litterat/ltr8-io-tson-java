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
package io.ltr8.unicode.identifier;

import java.util.Arrays;
import java.util.Objects;

/**
 * A Unicode version this library carries UTS #39's tables and Script_Extensions for, oldest first.
 * {@link Unicode#ofVersion} answers from one of them: its tables, and its rules for a restriction level.
 */
public enum UnicodeVersion {

    /** Unicode 15.0, which Java 21 ships. */
    V15_0,

    /** Unicode 15.1, which Java 22 and 23 ship. */
    V15_1,

    /** Unicode 16.0, which Java 24 and 25 ship. */
    V16_0,

    /** Unicode 17.0, which Java 26 ships. */
    V17_0,

    /** Unicode 18.0, which Java 28's early-access builds ship. */
    V18_0;

    private final String text = name().substring(1).replace('_', '.');

    /**
     * The version {@code text} names, written as {@link #toString} writes it ({@code "16.0"}).
     *
     * @throws IllegalArgumentException if no carried version is written {@code text}
     */
    public static UnicodeVersion of(String text) {
        Objects.requireNonNull(text, "text");
        for (UnicodeVersion version : values()) {
            if (version.text.equals(text)) {
                return version;
            }
        }
        throw new IllegalArgumentException("'" + text + "' is not a Unicode version this library carries; it carries "
                + Arrays.toString(values()));
    }

    /** The version as major and minor, {@code "16.0"}. */
    @Override
    public String toString() {
        return text;
    }
}
