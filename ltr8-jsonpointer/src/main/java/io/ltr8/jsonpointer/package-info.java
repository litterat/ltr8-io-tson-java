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
 * JSON Pointer, RFC 6901: a sequence of reference tokens, written as text in which each token follows a {@code /}
 * and {@code ~} and {@code /} within a token are written {@code ~0} and {@code ~1}. {@link
 * io.ltr8.jsonpointer.JsonPointer} is the value and holds the functions over it: its text read to its tokens and
 * written back, in the pointer's own form (§3) and as a URI fragment identifier (§6), and §4's rule for a token that
 * indexes an array.
 *
 * <h2>Conformance to RFC 6901</h2>
 *
 * <p><b>The pointer is text and tokens.</b> Nothing here evaluates a pointer against a document, holds a document or
 * adapts to one: a caller evaluating a pointer takes its tokens and {@link io.ltr8.jsonpointer.JsonPointer#arrayIndex}
 * to its own tree. Relative JSON Pointer, an Internet-Draft, and JSON Patch, RFC 6902, are not implemented.
 *
 * <p><b>A pointer is a sequence of Unicode code points.</b> Text that is not one, a lone surrogate in a
 * {@link java.lang.CharSequence} or octets that are not well-formed UTF-8, is refused, never passed through.
 *
 * <p><b>The fragment is RFC 3986's {@code fragment}, without the {@code #}</b> that separates it from the rest of a
 * URI: the text a URI parser hands back as the fragment. A character that production does not admit is refused, the
 * {@code #} among them, and its percent-encoded octets must be UTF-8. §5's JSON string representation is a JSON
 * string's own escaping and is the JSON parser's, not this package's.
 */
package io.ltr8.jsonpointer;
