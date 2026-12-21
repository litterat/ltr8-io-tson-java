package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.internet.MacAddress;
import io.ltr8.internet.MacAddressParser;
import java.util.Optional;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.net.MacType;
import io.ltr8.unicode.units.Quote;

/**
 * Parses and validates against net.tn's {@code net.mac_type} constructor (§5.5's {@code mac} atom, EUI-48 per
 * RFC 9542). A pure format check (§5.2: "the remaining atoms are pure format checks") -- {@link MacType}
 * carries only its RFC pin, so there are no facets to apply and {@code mac => !net.mac_type {}} in net.tn is
 * fully unconstrained.
 *
 * <p><b>Host type is {@link String}</b>, not a byte array. Java has no MAC-address type to map onto, and
 * {@code byte[]} is already spoken for: {@code VocabularyAtoms} maps it to {@code binary}/{@code !base64},
 * so a six-byte MAC would write back as base64 and stop round-tripping. Plain {@code String} also binds
 * generically with no {@code DataBridge}, the same reasoning {@link RegexParser} records for its own host
 * type.
 *
 * <p><b>The authored form is preserved, not canonicalised.</b> net.tn admits both separators -- "six hex
 * octets, colon- or hyphen-separated... The colon form must be quoted; the hyphen form may be written
 * unquoted" -- and neither it nor RFC 9542 nominates one as canonical, so rewriting {@code AA-BB-CC-DD-EE-FF}
 * to colons on a read/write round trip would be this implementation inventing a rule. Validate, then hand
 * back the text as written; {@link #write} is the identity.
 *
 * <p>The grammar is {@link MacAddress}'s ({@code ltr8-internet}): mixing separators ({@code AA-BB:CC-DD:EE-FF}) is
 * rejected, the two forms being alternatives rather than a character class.
 */
public record MacParser(MacType constraints) implements AtomTypeParser<String> {

    /** §5.5's built-in annotation name -- {@code !mac}. */
    public static final String TYPENAME = "mac";

    /** {@code mac => !net.mac_type {}} -- the unconstrained MAC address, §5.5's {@code !mac}. */
    public static final MacParser UNCONSTRAINED = new MacParser(MacType.UNCONSTRAINED);

    /** The address's number is not kept: the value is the text as written. */
    private static final MacAddressParser<Boolean> PARSER = MacAddress.eui48Parser().reading(address -> Boolean.TRUE,
            (text, from, to, bits, reason, index) -> {
                throw new AtomParseException(Quote.of(text, from, to) + " is not a valid MAC address -- expected "
                        + "RFC 9542's EUI-48 form, six hex octets separated consistently by ':' or by '-' (§5.5)",
                        "an EUI-48 MAC address");
            }).build();

    @Override
    public String read(String text) {
        PARSER.parse(text);
        return text;
    }

    @Override
    public String write(String value) {
        return value;
    }

    /** This family already reads to text, so a string target is its own value and nothing else is. */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return natural(String.class, target);
    }

}
