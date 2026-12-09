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
package io.ltr8.bind;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.UndeclaredThrowableException;

/**
 * What every descriptor's plain methods share: a handle adapted once to the types the method declares, so the
 * call is an {@code invokeExact} that never adapts again, and the one rule for what that call throws.
 */
final class Calls {

	private Calls() {
	}

	/** {@code handle} at {@code type}, or {@code null} where there is no handle: a null in is a null out. */
	static MethodHandle adapt(MethodHandle handle, MethodType type) {
		return handle == null ? null : handle.asType(type);
	}

	/**
	 * What a handle threw, as an unchecked throwable to throw: itself where it is unchecked, and otherwise in an
	 * {@link UndeclaredThrowableException}, so no caller of a plain method writes {@code catch (Throwable)}.
	 */
	static RuntimeException unchecked(Throwable thrown) {
		if (thrown instanceof RuntimeException unchecked) {
			return unchecked;
		}
		if (thrown instanceof Error error) {
			throw error;
		}
		return new UndeclaredThrowableException(thrown);
	}
}
