/**
 * The built-in atom vocabulary -- which tokens each family accepts, and what host value results
 * ([TSON-DATA] §5.2's parsing contracts).
 *
 * <p><b>A module rather than a package inside an engine, because the vocabulary is not an engine's.</b>
 * [TSON-JSON] §5.1 hands a JSON string's content to the atom's own parser exactly as a TSON quoted token's
 * text would be, so which families a reader can bind, and what they read to, is a property of the type
 * system rather than of the encoding that carried them. Left inside {@code tson-compiler} it would be
 * TSON text's by accident of placement, and a second encoding would either depend on the whole text engine
 * or mint a second vocabulary for one fact.
 *
 * <p>Two packages, split by who touches them.
 *
 * <ul>
 *   <li>{@code io.ltr8.tson.atom} -- what a caller names: the two indices over {@code AtomType}
 *       ({@code BuiltinTypeVocabulary} by name, {@code HostAtoms} by host class), {@code AtomParsers} from
 *       a resolved body, {@code StandardLibraries}, the bundled documents with the atoms each declares, and the
 *       {@code StandardAtoms} vocabulary they make, which all three answer from, {@code IdentifierGrammar}, which is
 *       [TSON-DATA] §7.7's name grammar as much as it is an atom, built over {@code ltr8-unicode-identifier}'s
 *       {@code IdentifierProfile}, and {@code DataNumbers}, §7.6's number grammar as {@code ltr8-number}'s
 *       switches set it.</li>
 *   <li>{@code io.ltr8.tson.atom.parser} -- the family implementations, <b>unexported</b>. A caller asks an
 *       index for an {@code AtomType} and never names {@code IntegerParser}; the same rule
 *       {@code tson-compiler} applies to its own {@code lexer} and {@code reader} packages.</li>
 * </ul>
 *
 * <p><b>What is deliberately not here</b> is everything that depends on <em>how</em> a token was written.
 * {@code AtomType} takes a {@code String}, and what needs the lexical form -- §4's base type resolution, whose §4.4
 * rule is that a quoted token is a string, and {@code Token}, which records the spelling §8's resolved form carries --
 * stays in {@code tson-compiler} with {@code TokenValue} itself: JSON has no token forms.
 */
module io.ltr8.tson.atom {
    exports io.ltr8.tson.atom;

    requires transitive io.ltr8.tson.schema;
    requires transitive io.ltr8.tson.base;
    requires transitive io.ltr8.number;
    // A schema over StandardLibraries.BINARY, NET, UUID or HTTP holds the library's constraint records as its bodies.
    requires transitive io.ltr8.tson.binary;
    requires transitive io.ltr8.tson.internet;
    requires transitive io.ltr8.tson.uuid;
    requires transitive io.ltr8.tson.http;
    requires io.ltr8.iregex;
    requires io.ltr8.unicode.units;
}
