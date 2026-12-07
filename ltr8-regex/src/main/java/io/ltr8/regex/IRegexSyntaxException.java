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
 * Thrown when a string is not a valid I-Regexp (RFC 9485) -- either malformed, or using a construct outside
 * the interoperable subset (an anchor used as an assertion, {@code \d}/{@code \w}/{@code \s}, character-class
 * subtraction, a capture/back-reference, a Unicode block, lookaround, ...). Unchecked, like the rest of the
 * read/parse stack. {@link #position()} is the code-point index into the pattern where parsing failed.
 */
public final class IRegexSyntaxException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String pattern;
    private final int position;

    public IRegexSyntaxException(String message, String pattern, int position) {
        super(message + " (at position " + position + " in \"" + pattern + "\")");
        this.pattern = pattern;
        this.position = position;
    }

    /** The pattern that failed to parse. */
    public String pattern() {
        return pattern;
    }

    /** The code-point index into {@link #pattern()} where parsing failed. */
    public int position() {
        return position;
    }
}
