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
import java.util.UUID;

/**
 * {@link UuidRefusal#throwing()}: the one place the library's exceptions are built, so that their constructors stay
 * out of the public surface and a caller wanting them passes this refusal.
 */
final class ThrowingRefusal implements UuidRefusal<Object> {

    static final ThrowingRefusal INSTANCE = new ThrowingRefusal();

    private ThrowingRefusal() {
    }

    @Override
    public Object syntax(CharSequence text, int from, int to, Reason reason, int index) {
        throw new UuidSyntaxException(reason, index, text, from, to);
    }

    @Override
    public Object constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
        throw new UuidConstraintException(constraint, new UUID(most, least));
    }
}
