package io.ltr8.tson.internet.schema;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.internet.EuiFormat;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;
import java.util.List;

/**
 * net.tn's {@code net.mac_type} constructor (EUI-48 and EUI-64 addresses, RFC 9542) -- deliberately bare
 * beyond the RFC pin and the width (I/G-/U/L-bit predicates and OUI vendor prefixes were considered and rejected
 * as niche). Pure constraint value, no parsing/validation behavior -- {@code MacTypeConstructor}'s atom
 * does the actual reading/writing.
 *
 * <p>{@code spec} is flat and a bare {@link String}, never a {@link java.net.URI} -- see {@link
 * Cidr4Type}'s own Javadoc for why.
 */
@Typename(name = "net.mac_type")
public record MacType(TypeChain chain,
        String spec, Width width) implements Atom {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public MacType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public MacType(String spec, Width width) {
        this(TypeChain.EMPTY, spec, width);
    }

    @Override
    public MacType withChain(TypeChain chain) {
        return new MacType(chain, spec, width);
    }

    /**
     * net.tn's {@code net.mac_width}, the octets an address has. It picks the value set, so it is part of the type and
     * no narrowing: an EUI-64 is not an EUI-48 with more digits, and an EUI-48 is no EUI-64 of any mapping.
     */
    public enum Width {
        EUI_48, EUI_64;

        /** The width as {@code ltr8-internet} names it. */
        public EuiFormat.Width width() {
            return switch (this) {
                case EUI_48 -> EuiFormat.Width.EUI_48;
                case EUI_64 -> EuiFormat.Width.EUI_64;
            };
        }
    }

    private static final String SPEC = "https://www.rfc-editor.org/rfc/rfc9542";

    /** {@code mac => !net.mac_type {}} -- the unconstrained EUI-48 address, net.tn's own {@code !mac}. */
    public static final MacType UNCONSTRAINED = new MacType(SPEC, Width.EUI_48);

    /** {@code eui64 => !net.mac_type { width: EUI_64 }} -- net.tn's own {@code !eui64}. */
    public static final MacType EUI_64 = new MacType(SPEC, Width.EUI_64);

    /**
     * {@inheritDoc}
     *
     * <p>{@code width} may not be refined at all: the two widths are two value sets, neither inside the other, so a
     * refinement stating another is no narrowing, and another width is another instance.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof MacType other)) {
            return List.of("refines a MAC address with " + refined.getClass().getSimpleName());
        }
        if (width != other.width) {
            return List.of("width " + other.width + " replaces the source's own " + width
                    + "; a width picks the type and is not a narrowing, so it is not refinable -- declare a new type "
                    + "instead (!net.mac_type { width: " + other.width + " })");
        }
        return List.of();
    }
}
