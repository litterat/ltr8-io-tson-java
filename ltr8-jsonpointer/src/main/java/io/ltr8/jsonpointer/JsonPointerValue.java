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

/**
 * Makes the value of a pointer a parse admits one reference token at a time, from the value the tokens before it
 * made: given to a parse in place of building a {@link JsonPointer}, so that the caller decides what is built. A
 * parse given a start value calls it once for each token, in order, and returns what the last call returns, or the
 * start value for the empty pointer. It is a fold: the value can be a node of the caller's document that each token
 * steps into, so that a pointer is evaluated as it is read.
 *
 * <p>The whole text is judged before the first call, so a refused text is never handed a token. A function that
 * captures nothing serves every call, and where it allocates nothing, neither does the parse over a
 * {@link CharSequence} of tokens that need no decoding.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface JsonPointerValue<T> {

    /**
     * The value after {@code token}'s characters over {@code [from, to)}, given {@code value}, the value of the tokens
     * before it. The characters are the reference token decoded: its {@code ~0} and {@code ~1} read, and in the
     * fragment form its percent-encodings too. Where the token is written as it reads, {@code token} is the caller's
     * own text and the range is where the token is in it; otherwise it is a {@code String} made for the token, the
     * range the whole of it. Over octets, a token written as it reads in ASCII is handed as a view of the caller's
     * array, each character the octet of its value. {@code token} must not be retained past the call. What it
     * returns, null included, is the value the next token is given.
     */
    T token(T value, CharSequence token, int from, int to);
}
