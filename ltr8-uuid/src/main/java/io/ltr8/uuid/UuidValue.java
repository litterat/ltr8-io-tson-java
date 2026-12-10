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
 * Makes the value of a UUID a parse admits, from its two 64-bit halves: given to a parse in place of
 * {@link java.util.UUID}'s constructor, so that the caller decides what is built. {@code UUID::new} is one.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and returns an instance it holds, such as
 * {@link Uuids#NIL} where both halves are 0, makes a parse that allocates nothing.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface UuidValue<T> {

    /**
     * The value of the UUID whose most significant 64 bits are {@code most} and least significant {@code least}, as
     * {@link java.util.UUID#UUID(long, long)} takes them. What it returns, null included, is the parse's result.
     */
    T of(long most, long least);
}
