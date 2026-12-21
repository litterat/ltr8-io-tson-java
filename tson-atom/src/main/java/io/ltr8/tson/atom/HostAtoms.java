package io.ltr8.tson.atom;

import io.ltr8.tson.schema.atom.AtomType;
import java.util.Optional;

/**
 * Which built-in atom reads a given host class -- the reverse of {@link BuiltinTypeVocabulary}'s
 * name-&gt;{@link AtomType} table, keyed on the Java type a value arrives as rather than the name a schema
 * wrote.
 *
 * <p>The entries are unconstrained instances, deliberately: a host class names a family and no refinement of
 * it, so the family's own instance is the whole contract the class implies.
 */
public final class HostAtoms {

    private HostAtoms() {
    }

    /**
     * The built-in atom that reads {@code hostType} from a <b>number</b>, or empty where no numeric family
     * produces that class.
     *
     * <p><b>The inverse of {@code IntegerParser.hostType}</b>, which already answers the forward direction:
     * given an atom, the narrowest Java type that holds it. Stating the reverse is what lets a reader with
     * no type-ref read a number by the contract of the family its target names rather than by narrowing a
     * host value the encoding chose -- so {@code 1.0} at an {@code int} is {@code int32}'s contract
     * rejecting a float form, which [TSON-JSON] §5.3 requires, and not a {@code BigDecimal} being asked whether
     * it happens to be integral.
     *
     * <p>What an encoding whose kinds already do the classifying asks -- [TSON-JSON] §4.1 makes the
     * position's type decide, so a decode needs none of base type resolution.
     * <b>The text encoding does not ask</b>, and must not: [TSON-DATA] §4 makes base type resolution
     * normative for an untyped token there, so the token is classified first and the target is a narrowing
     * question afterwards ({@code AtomBinder}). Both readings are right for their own encoding, which is why
     * this is a separate index rather than a widening of {@link #forStringContentHostType}.
     */
    public static Optional<AtomType<?>> forNumberContentHostType(Class<?> hostType) {
        return StandardAtoms.VOCABULARY.forNumberContent(hostType);
    }

    /**
     * The built-in atom that reads {@code hostType} at a position typed by it, or empty where no single
     * family does.
     *
     * <p><b>This is the whole vocabulary keyed by target</b>, string families and numeric alike, plus the
     * classes read only at a typed position. Its two siblings are split by [TSON-JSON] §5's per-family
     * <em>kinds</em>, because JSON's grammar tells a string from a number and §5's table admits one or the other
     * per family. TSON's does not: at a typed position a token is a token, [TSON-SCHEMA] §7.3 giving every value
     * "typed by its position or by its tag" and {@link AtomType} reading text rather than a token -- so {@code 12}
     * and {@code "12"} are one {@code int32}, and {@code .nan} and {@code ".nan"} one {@code float64}. One index,
     * because the target is the only question.
     *
     * <p><b>What a reader asks when the class is what types the position</b> -- an object-binding read of a
     * document with no {@code !!import}, where the target class fixes the shape of every record, array and
     * atom under it. [TSON-DATA] §4.1's base type resolution is for a position nothing types, which leaves
     * exactly tree mode; a declared host type naming a §5 family types the position, and that
     * family's own parsing contract reads the token.
     *
     * <p><b>What is deliberately absent</b> is every class no single family names: {@code char} and
     * {@code Object} (no family at all), the sealed {@code CidrNetwork} supertype (both {@code cidr4} and
     * {@code cidr6} produce a member of it), and {@code Rational}/{@code Complex}, which bind structurally
     * rather than as atoms. A caller falls back to base type resolution for those.
     */
    public static Optional<AtomType<?>> forTypedPosition(Class<?> hostType) {
        return StandardAtoms.VOCABULARY.forTypedPosition(hostType);
    }

    /**
     * The built-in atom whose values are {@code hostType} <b>and whose wire form is a string</b> ([TSON-JSON] §5.6),
     * or empty. What a reader dispatching on the target class rather than on a type-ref asks -- a schemaless
     * TSON read of a quoted token, and every JSON read, where §4.1 makes the position's type decide and
     * there is no type-ref to be had.
     *
     * <p>The numeric families are deliberately absent: [TSON-DATA] §4.4 makes a quoted token a string, and
     * §5.3/§5.4 read exact and approximate numerics from a number rather than a string, so letting {@code "123"}
     * become a {@code BigInteger} because a field is declared one would overrule base type resolution with a class.
     */
    public static Optional<AtomType<?>> forStringContentHostType(Class<?> hostType) {
        return StandardAtoms.VOCABULARY.forStringContent(hostType);
    }
}
