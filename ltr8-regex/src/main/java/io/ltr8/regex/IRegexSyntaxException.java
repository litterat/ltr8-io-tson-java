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
package io.ltr8.regex;

/**
 * Thrown by {@link IRegex#parse} when a pattern is not an I-Regexp: outside RFC 9485 §3's grammar, or within it and
 * expanding past the limit RFC 9485 §8 permits an implementation to set on range quantifiers (see {@link IRegex}).
 * {@link IRegex#matches} never throws it.
 * <p>{@link #getMessage()} is {@link #description()} followed by the position and the pattern.
 */
public final class IRegexSyntaxException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String description;
    private final String pattern;
    private final int position;

    IRegexSyntaxException(String description, String pattern, int position) {
        super(description + " (at position " + position + " in \"" + pattern + "\")");
        this.description = description;
        this.pattern = pattern;
        this.position = position;
    }

    /** Why the pattern was refused, without its position or the pattern, for a caller that words its own message. */
    public String description() {
        return description;
    }

    /** The pattern refused, as passed to {@link IRegex#parse}. */
    public String pattern() {
        return pattern;
    }

    /**
     * The index, counted in code points from 0, of the first code point of the construct refused: the {@code \} of
     * an escape, the {@code [} of a class, the {@code (} of a group, the first character of a class range, the
     * quantifier of a piece, or the character the grammar admits nowhere. A construct cut short by the end of the
     * pattern is reported at its start, never at the end.
     */
    public int position() {
        return position;
    }
}
