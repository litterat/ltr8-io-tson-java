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

/**
 * Typed reads and writes of one source, as a format offers them, bound to the exact type a target needs. A format
 * offers its reads and writes to a {@link ScalarOffer}, and a caller holding a field of some type asks it for a
 * {@code java.lang.invoke.MethodHandle} of exactly that type, unboxed on a primitive path.
 *
 * <p>Knows nothing of any data format: the source is whatever the format reads from and writes to. It uses the JDK
 * alone and no other package of this module, and none of them uses it, so it can become a module of its own.
 */
package io.ltr8.bind.scalar;
