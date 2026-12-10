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
 * The family a UUID's layout belongs to, which the leading bits of its ninth octet say: the first hexadecimal digit
 * of the fourth group of its text. RFC 9562 defines the layouts of one family, {@link #IETF}, and sets aside the
 * others; every 128-bit value belongs to exactly one of the four. {@link Uuids#variant} answers it.
 */
public enum UuidVariant {

    /**
     * The ninth octet's top bit is 0, so the digit is {@code 0} to {@code 7}: the layout of the Network Computing
     * System, which predates RFC 9562 and is kept apart for compatibility with it. {@link Uuids#NIL} is one.
     */
    NCS_COMPATIBLE,

    /**
     * The ninth octet's top two bits are 1 and 0, so the digit is {@code 8}, {@code 9}, {@code a} or {@code b}: the
     * family whose layouts the IETF defines in RFC 9562, and the only one in which a UUID has a
     * {@link Uuids#version}.
     */
    IETF,

    /**
     * The ninth octet's top three bits are 1, 1 and 0, so the digit is {@code c} or {@code d}: kept apart for
     * compatibility with UUIDs that Microsoft Corporation made before RFC 9562.
     */
    MICROSOFT_COMPATIBLE,

    /**
     * The ninth octet's top three bits are all 1, so the digit is {@code e} or {@code f}: kept for a family not yet
     * defined. {@link Uuids#MAX} is one.
     */
    RESERVED_FUTURE
}
