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
import io.ltr8.uuid.UuidSyntaxException.Reason;

/**
 * Answers a parse's refusal, given as arguments and not as an exception: what a parse calls in place of throwing, so
 * that the caller decides what a refusal is. Each method returns the parse's result or throws: the caller's own
 * exception, the value the parse would have made, or a replacement. What it returns is not judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing
 * serves every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the
 * call. {@link #throwing()} is the refusal {@code parse} uses.
 *
 * <p>A parser with no option set refuses no UUID, so its refusal can be a lambda of {@link #syntax} alone,
 * {@link #constraint} keeping its default.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface UuidRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a UUID's 36-character form.
     *
     * @param reason what was wrong, as {@link UuidSyntaxException#reason()} says it
     * @param index where, as {@link UuidSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a UUID the parser's options refuse: the text over {@code [from, to)} of {@code text} is a UUID's form,
     * and the UUID it names, whose halves are {@code most} and {@code least} as {@link java.util.UUID#UUID(long, long)}
     * takes them, breaks {@code constraint}, the first option in judging order it breaks. Unless overridden, throws
     * the {@link UuidConstraintException} {@link #throwing()} throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
        return UuidRefusal.<T>throwing().constraint(text, from, to, constraint, most, least);
    }

    /**
     * The refusal {@link UuidParser#parse(CharSequence)} uses: it throws a {@link UuidSyntaxException} for text not of
     * the form and a {@link UuidConstraintException} for a UUID the options refuse, each with the reason, index,
     * constraint, UUID and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> UuidRefusal<T> throwing() {
        return (UuidRefusal<T>) ThrowingRefusal.INSTANCE;
    }
}
