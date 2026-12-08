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
package io.ltr8.unicode.identifier;

/**
 * The values of Joining_Type ({@code ArabicShaping.txt}): how a character joins its neighbours in a cursive script.
 * {@link Unicode#joiningType} answers it for a code point.
 */
public enum JoiningType {

    /** U: joins on neither side, the value of a character of no cursive script. */
    NON_JOINING,

    /** C: joins nothing itself and makes its neighbours join, as U+0640 ARABIC TATWEEL and U+200D do. */
    JOIN_CAUSING,

    /** D: joins on both sides. */
    DUAL_JOINING,

    /** L: joins the character after it only. */
    LEFT_JOINING,

    /** R: joins the character before it only. */
    RIGHT_JOINING,

    /** T: a mark or format character that a join passes over. */
    TRANSPARENT
}
