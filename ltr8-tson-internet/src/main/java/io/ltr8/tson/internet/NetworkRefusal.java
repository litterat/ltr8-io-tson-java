package io.ltr8.tson.internet;

import io.ltr8.internet.CidrConstraintException;
import io.ltr8.internet.CidrSyntaxException;
import io.ltr8.internet.InternetAddressConstraintException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.unicode.units.Quote;
import java.util.function.Supplier;

/**
 * The four network families' facets mapped onto {@code ltr8-internet}'s format options, and its refusals onto this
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
     * The format {@code format} builds from the facets. {@code tson-schema} refuses an empty {@code within} and an
     * incoherent bound before a format is built ({@code AtomCoherence}), so a refusal here is an invariant broken.
     */
    static <F> F build(Supplier<F> format) {
        try {
            return format.get();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a network option reached a reader without its coherence check", e);
        }
    }

    /** @param within how many networks {@code within} permits */
    static AtomValidationException address(CharSequence text, int from, int to,
            InternetAddressConstraintException.Constraint broken, int within) {
        String quoted = Quote.of(text, from, to);
        return switch (broken) {
            case WITHIN -> new AtomValidationException(quoted + " lies inside none of this type's permitted "
                    + "networks", "an address within one of " + within + " permitted network"
                    + (within == 1 ? "" : "s"));
            case EXCLUDING -> new AtomValidationException(quoted + " lies inside a network this type excludes",
                    "an address outside every excluded network");
        };
    }

    /** A prefix length well-formed and longer than the family's address, which starts at {@code index}. */
    static AtomValidationException prefixAboveWidth(String text, int index, int familyBits) {
        return new AtomValidationException(Quote.of(text) + " has prefix length " + text.substring(index)
                + ", outside the family range 0-" + familyBits, ">= 0 and <= " + familyBits);
    }

    /** @param within how many networks {@code within} permits */
    static AtomValidationException network(CharSequence text, int from, int to,
            CidrConstraintException.Constraint broken, int within) {
        String quoted = Quote.of(text, from, to);
        return switch (broken) {
            case WITHIN -> new AtomValidationException(quoted + " is a subnet of none of this type's permitted "
                    + "networks", "a subnet of one of " + within + " permitted network" + (within == 1 ? "" : "s"));
            case EXCLUDING -> new AtomValidationException(quoted + " overlaps a network this type excludes",
                    "a network overlapping none of the excluded ones");
            case ZERO_HOST_BITS, MIN_PREFIX, MAX_PREFIX -> throw new IllegalStateException(broken + " reached a "
                    + "network's constraint refusal, which the library answers through hostBits or bound");
        };
    }

    static AtomValidationException hostBits(CharSequence text, int from, int to, long prefixLength) {
        return new AtomValidationException(Quote.of(text, from, to) + " has nonzero host bits under prefix length "
                + prefixLength + " -- the value is a network, so every bit beyond the prefix must be zero",
                "zero host bits beyond the prefix");
    }

    /** {@code [from, to)} of {@code text}, a network whose {@code prefixLength} breaks {@code bound}. */
    static AtomValidationException prefix(CharSequence text, int from, int to,
            CidrConstraintException.Constraint broken, long prefixLength, long bound) {
        String quoted = Quote.of(text, from, to);
        return broken == CidrConstraintException.Constraint.MIN_PREFIX
                ? new AtomValidationException(quoted + " has prefix length " + prefixLength + ", less than the minimum "
                        + bound, ">= " + bound)
                : new AtomValidationException(quoted + " has prefix length " + prefixLength + ", more than the maximum "
                        + bound, "<= " + bound);
    }
}
