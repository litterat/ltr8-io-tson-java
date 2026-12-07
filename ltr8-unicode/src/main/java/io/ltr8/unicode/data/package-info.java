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
 * The Unicode tables {@code io.ltr8.unicode} reads, generated from the Unicode data files by
 * {@code io.ltr8.unicode.tables.GenerateTables}, and the two hand-written types that hold them,
 * {@link io.ltr8.unicode.data.RangeTable} and {@link io.ltr8.unicode.data.ConfusableTable}. Not API, and not
 * exported: what is public here is public only to reach {@code io.ltr8.unicode}.
 *
 * <p>On the class path a non-exported package is reachable, so no public member here returns or exposes an array
 * or a collection: every table is private to the type that holds it, and what crosses is a lookup answering a
 * primitive or a {@code String}.
 */
package io.ltr8.unicode.data;
