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

import java.util.Objects;

/**
 * A reader of JSON Pointers in one form with a value function and a refusal function bound to it once, from
 * {@link JsonPointer#reader} or {@link JsonPointer#fragmentReader}: each read is {@link JsonPointer}'s {@code parse}
 * or {@code parseFragment} with those two functions. Immutable, and safe to share between threads where the two
 * functions are.
 *
 * @param <T> the value a read returns
 */
public final class JsonPointerReader<T> {

    private final boolean fragment;
    private final JsonPointerValue<T> value;
    private final JsonPointerRefusal<T> refusal;

    JsonPointerReader(boolean fragment, JsonPointerValue<T> value, JsonPointerRefusal<T> refusal) {
        this.fragment = fragment;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the tokens of the pointer {@code text} holds, from {@code start}, and otherwise
     * what the refusal function answers.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text, T start) {
        return read(text, 0, Objects.requireNonNull(text, "text").length(), start);
    }

    /**
     * {@link #read(CharSequence, Object)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text, int from, int to, T start) {
        return JsonPointer.read(text, from, to, fragment, start, value, refusal);
    }

    /**
     * {@link #read(CharSequence, Object)} of the octets of {@code text} over {@code [from, to)}, read as
     * {@link JsonPointer#parse(byte[], int, int)} or {@link JsonPointer#parseFragment(byte[], int, int)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to, T start) {
        return JsonPointer.read(text, from, to, fragment, start, value, refusal);
    }
}
