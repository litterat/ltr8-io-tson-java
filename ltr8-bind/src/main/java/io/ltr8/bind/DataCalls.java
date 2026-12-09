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
 * The one rule for what a call through a descriptor throws, for a descriptor's own plain methods and for a caller
 * invoking its handles: an unchecked throwable passes through as itself, and a checked one arrives in an
 * {@link UndeclaredThrowableException}.
 *
 * <pre>{@code
 * try {
 *     return record.constructor().invoke(values);
 * } catch (Throwable e) {
 *     throw DataCalls.unchecked(e);
 * }
 * }</pre>
 */
public final class DataCalls {

	private DataCalls() {
	}

	/**
	 * What a handle threw, as the unchecked throwable to throw in its place.
	 *
	 * @param thrown what the call threw, not {@code null}
	 * @return {@code thrown} itself where it is a {@code RuntimeException}, and otherwise an
	 *         {@link UndeclaredThrowableException} whose cause it is
	 * @throws Error {@code thrown} itself where it is one, which is thrown from here and never returned
	 */
	public static RuntimeException unchecked(Throwable thrown) {
		if (thrown instanceof RuntimeException unchecked) {
			return unchecked;
		}
		if (thrown instanceof Error error) {
			throw error;
		}
		return new UndeclaredThrowableException(thrown);
	}

	/** {@code handle} at {@code type}, or {@code null} where there is no handle: a null in is a null out. */
	static MethodHandle adapt(MethodHandle handle, MethodType type) {
		return handle == null ? null : handle.asType(type);
	}
}
