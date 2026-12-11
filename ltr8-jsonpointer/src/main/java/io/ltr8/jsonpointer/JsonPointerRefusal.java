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
package io.ltr8.jsonpointer;

import io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason;

/**
 * Answers a parse's refusal, given as arguments and not as an exception: what a parse calls in place of throwing, so
 * that the caller decides what a refusal is. It returns the parse's result or throws: the caller's own exception, or
 * a value the caller reads as refused. What it returns is not judged again.
 *
 * <p>It receives the sequence and the range the parse was given, so that a function capturing nothing serves every
 * call and nothing is allocated for a refusal it handles. The sequence must not be retained past the call. Over
 * octets it is handed them as a {@link CharSequence} whose every character is the octet of its value.
 * {@link #throwing()} is the refusal {@code parse} uses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface JsonPointerRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a JSON Pointer in the form read.
     *
     * @param reason what was wrong, as {@link JsonPointerSyntaxException#reason()} says it
     * @param index where, as {@link JsonPointerSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * The refusal {@link JsonPointer#parse(CharSequence)} uses: it throws a {@link JsonPointerSyntaxException} with
     * the reason, index and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> JsonPointerRefusal<T> throwing() {
        return (JsonPointerRefusal<T>) ThrowingRefusal.INSTANCE;
    }
}
