package io.ltr8.tson.atom.parser;

import io.ltr8.internet.CidrConstraintException;
import io.ltr8.internet.CidrNetwork;
import io.ltr8.internet.CidrNetworkParser;
import io.ltr8.internet.CidrSyntaxException;
import io.ltr8.internet.InternetAddressConstraintException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.unicode.units.Quote;
import java.util.List;
import java.util.Optional;

/**
 * The four network families' facets mapped onto {@code ltr8-internet}'s parser options, and its refusals onto this
 * vocabulary's diagnostics, worded here because the library's messages are never shown.
 *
 * <p>[TSON-DATA] §5.5 sorts them: "A token that does not match the named format is a parse error; a CIDR prefix
 * length outside the address family's range is a validation error, as is an address whose host bits are nonzero
 * under the stated prefix length." So {@link CidrSyntaxException.Reason#PREFIX_ABOVE_WIDTH} is an
 * {@link AtomValidationException} though the library files it with the text's syntax, where the text before the
 * slash is an address of the family: the library judges the prefix length first, and over-long on what is no address
 * ({@code 999.0.0.0/33}) the token matches no network and is a parse error.
 */
final class NetworkRefusal {

    private NetworkRefusal() {
    }

    /**
     * The parser {@code builder} makes, its {@code within} and prefix bounds set from the facets. {@code tson-schema}
     * refuses an empty {@code within} and an incoherent bound before a parser is built ({@code AtomCoherence}), so a
     * refusal here is an invariant broken.
     */
    static <N extends CidrNetwork> CidrNetworkParser<N, N> build(CidrNetworkParser.Builder<N, N> builder,
            Optional<List<N>> within, Optional<Long> minPrefix, Optional<Long> maxPrefix) {
        try {
            within.ifPresent(builder::within);
            minPrefix.ifPresent(min -> builder.minPrefix(Math.toIntExact(min)));
            maxPrefix.ifPresent(max -> builder.maxPrefix(Math.toIntExact(max)));
            return builder.build();
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalStateException("a network option reached a reader without its coherence check", e);
        }
    }

    static AtomValidationException address(String text, InternetAddressConstraintException.Constraint broken,
            List<?> within) {
        return switch (broken) {
            case WITHIN -> new AtomValidationException(Quote.of(text) + " lies inside none of this type's permitted "
                    + "networks", "an address within one of " + within.size() + " permitted network"
                    + (within.size() == 1 ? "" : "s"));
            case EXCLUDING -> new AtomValidationException(Quote.of(text) + " lies inside a network this type excludes",
                    "an address outside every excluded network");
        };
    }

    /** A prefix length well-formed and longer than the family's address, which starts at {@code index}. */
    static AtomValidationException prefixAboveWidth(String text, int index, int familyBits) {
        return new AtomValidationException(Quote.of(text) + " has prefix length " + text.substring(index)
                + ", outside the family range 0-" + familyBits, ">= 0 and <= " + familyBits);
    }

    static AtomValidationException network(String text, int prefixLength, CidrConstraintException.Constraint broken,
            Optional<Long> minPrefix, Optional<Long> maxPrefix, Optional<? extends List<?>> within) {
        return switch (broken) {
            case ZERO_HOST_BITS -> new AtomValidationException(Quote.of(text)
                    + " has nonzero host bits under prefix length " + prefixLength
                    + " -- the value is a network, so every bit beyond the prefix must be zero",
                    "zero host bits beyond the prefix");
            case MIN_PREFIX -> new AtomValidationException(Quote.of(text) + " has prefix length " + prefixLength
                    + ", less than the minimum " + minPrefix.orElseThrow(), ">= " + minPrefix.orElseThrow());
            case MAX_PREFIX -> new AtomValidationException(Quote.of(text) + " has prefix length " + prefixLength
                    + ", more than the maximum " + maxPrefix.orElseThrow(), "<= " + maxPrefix.orElseThrow());
            case WITHIN -> new AtomValidationException(Quote.of(text) + " is a subnet of none of this type's permitted "
                    + "networks", "a subnet of one of " + within.orElseThrow().size() + " permitted network"
                    + (within.orElseThrow().size() == 1 ? "" : "s"));
            case EXCLUDING -> new AtomValidationException(Quote.of(text) + " overlaps a network this type excludes",
                    "a network overlapping none of the excluded ones");
        };
    }
}
