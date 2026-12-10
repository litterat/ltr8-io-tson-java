package io.ltr8.tson.atom.parser;

import io.ltr8.internet.CidrConstraintException;
import io.ltr8.internet.CidrNetwork;
import io.ltr8.internet.CidrNetworkParser;
import io.ltr8.internet.CidrSyntaxException;
import io.ltr8.internet.InternetAddressConstraintException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomTypeException;
import io.ltr8.tson.atom.AtomValidationException;
import java.util.List;
import java.util.Optional;

/**
 * The four network families' facets mapped onto {@code ltr8-internet}'s parser options, and its refusals onto this
 * vocabulary's diagnostics, worded here because the library's messages are never shown.
 *
 * <p>[TSON-DATA] §5.5 sorts them: "A token that does not match the named format is a parse error; a CIDR prefix
 * length outside the address family's range is a validation error, as is an address whose host bits are nonzero
 * under the stated prefix length." So {@link CidrSyntaxException.Reason#PREFIX_ABOVE_WIDTH} is an
 * {@link AtomValidationException} though the library files it with the text's syntax.
 */
final class NetworkRefusal {

    private NetworkRefusal() {
    }

    /**
     * The parser {@code builder} makes, its prefix bounds set from the facets. {@code tson-schema} refuses an
     * incoherent bound before a parser is built ({@code AtomCoherence}), so a refusal here is an invariant broken.
     */
    static <N extends CidrNetwork> CidrNetworkParser<N> build(CidrNetworkParser.Builder<N> builder,
            Optional<Long> minPrefix, Optional<Long> maxPrefix) {
        try {
            minPrefix.ifPresent(min -> builder.minPrefix(Math.toIntExact(min)));
            maxPrefix.ifPresent(max -> builder.maxPrefix(Math.toIntExact(max)));
            return builder.build();
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalStateException("a prefix bound reached a reader without its coherence check", e);
        }
    }

    static AtomValidationException address(String text, InternetAddressConstraintException.Constraint broken,
            List<?> within) {
        return switch (broken) {
            case WITHIN -> new AtomValidationException("'" + text + "' lies inside none of this type's permitted "
                    + "networks", "an address within one of " + within.size() + " permitted network"
                    + (within.size() == 1 ? "" : "s"));
            case EXCLUDING -> new AtomValidationException("'" + text + "' lies inside a network this type excludes",
                    "an address outside every excluded network");
        };
    }

    /** {@code malformed} unless the prefix length is well-formed and longer than the family's address. */
    static AtomTypeException syntax(String text, CidrSyntaxException refused, int familyBits,
            AtomParseException malformed) {
        if (refused.reason() != CidrSyntaxException.Reason.PREFIX_ABOVE_WIDTH) {
            return malformed;
        }
        return new AtomValidationException("'" + text + "' has prefix length " + text.substring(refused.index())
                + ", outside the family range 0-" + familyBits, ">= 0 and <= " + familyBits);
    }

    static AtomValidationException network(String text, CidrNetwork value, CidrConstraintException.Constraint broken,
            CidrNetworkParser<?> parser) {
        int prefixLength = value.prefixLength();
        return switch (broken) {
            case HOST_BITS -> new AtomValidationException("'" + text + "' has nonzero host bits under prefix length "
                    + prefixLength + " -- the value is a network, so every bit beyond the prefix must be zero",
                    "zero host bits beyond the prefix");
            case MIN_PREFIX -> new AtomValidationException("'" + text + "' has prefix length " + prefixLength
                    + ", less than the minimum " + parser.minPrefix().getAsInt(),
                    ">= " + parser.minPrefix().getAsInt());
            case MAX_PREFIX -> new AtomValidationException("'" + text + "' has prefix length " + prefixLength
                    + ", more than the maximum " + parser.maxPrefix().getAsInt(),
                    "<= " + parser.maxPrefix().getAsInt());
            case WITHIN -> new AtomValidationException("'" + text + "' is a subnet of none of this type's permitted "
                    + "networks", "a subnet of one of " + parser.within().size() + " permitted network"
                    + (parser.within().size() == 1 ? "" : "s"));
            case EXCLUDING -> new AtomValidationException("'" + text + "' overlaps a network this type excludes",
                    "a network overlapping none of the excluded ones");
        };
    }
}
