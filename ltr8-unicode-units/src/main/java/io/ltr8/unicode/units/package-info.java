/**
 * Text measured, indexed, decoded and quoted, over UTF-16 and UTF-8 alike.
 *
 * <ul>
 *   <li>{@link io.ltr8.unicode.units.CodePoints} -- a text's length in code points, or that of the text UTF-8 octets
 *       decode to, whether it is longer or shorter than a bound, the code point at an index, and the code-point
 *       index of a UTF-16 or octet index, one inside a character answering that character's.</li>
 *   <li>{@link io.ltr8.unicode.units.Utf8} -- a text's length in UTF-8 octets and whether it is longer or shorter than
 *       a bound, and the octet index of a code-point index into octets; and RFC 3629's UTF-8 judged and decoded,
 *       never substituting: {@link io.ltr8.unicode.units.Utf8SyntaxException} names why and where, or a
 *       {@link io.ltr8.unicode.units.Utf8Refusal} is handed them.</li>
 *   <li>{@link io.ltr8.unicode.units.Utf16} -- the UTF-16 units UTF-8 octets decode to, a text's first lone
 *       surrogate, and the UTF-16 index of a code-point index.</li>
 *   <li>{@link io.ltr8.unicode.units.Quote} -- the quotation a message gives text it refused.</li>
 * </ul>
 */
package io.ltr8.unicode.units;
