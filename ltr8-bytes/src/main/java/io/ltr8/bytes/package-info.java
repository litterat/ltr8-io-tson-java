/**
 * The base encodings of RFC 4648: base64 (§4), base64url (§5), base32 (§6) and base16 (§8), each read from text to
 * octets and written back. {@link io.ltr8.bytes.BytesEncoding} names the four and reads and writes them;
 * {@link io.ltr8.bytes.BytesParser} also judges the number of octets against a length, a minimum and a maximum.
 *
 * <h2>Conformance to RFC 4648</h2>
 *
 * <p><b>The text is the RFC's alphabet, padded, and nothing else.</b> Every character outside the encoding's alphabet
 * is refused, as §3.3 requires where nothing says otherwise: a space, a line break, the other base64 alphabet's two
 * characters, and every character beyond ASCII. Base64, base64url and base32 require the padding §3.2 describes, so
 * the length of every text is a whole number of quanta: 4 characters for base64 and base64url, 8 for base32, 2 for
 * base16, which has no padding.
 *
 * <p><b>Case is the alphabet's.</b> Base64 and base64url are case-sensitive by their alphabets. Base32 is read in
 * upper case only, the case of §6's table. Base16 is read in either case, mixed included, and written in lower case.
 *
 * <p><b>Non-canonical trailing bits are accepted</b> (§3.5, where a decoder MAY refuse them): the bits of a final
 * character beyond the last whole octet are ignored, so {@code TR==} reads as the octet {@code TQ==} names. Base16 has
 * no such bits.
 *
 * <p><b>The octets are the caller's.</b> Every array returned is new and every array given is not kept, so neither
 * side changes the other's later; an array given to be written into is written from the offset given and no further
 * than the octets or text written.
 */
package io.ltr8.bytes;
