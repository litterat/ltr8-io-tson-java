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
 * {@link JsonPointerRefusal#throwing()}: a caller wanting the library's exception passes this refusal, so that the
 * exception's constructor stays out of the public surface.
 */
final class ThrowingRefusal implements JsonPointerRefusal<Object> {

    static final ThrowingRefusal INSTANCE = new ThrowingRefusal();

    private ThrowingRefusal() {
    }

    @Override
    public Object syntax(CharSequence text, int from, int to, Reason reason, int index) {
        throw new JsonPointerSyntaxException(reason, index, text, from, to);
    }
}
