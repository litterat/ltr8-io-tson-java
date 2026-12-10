/**
 * Native recognizers for network text formats, each to its RFC -- see {@link io.ltr8.internet}.
 */
module io.ltr8.internet {
    // NFC, the runtime's Unicode version, and the properties IDNA2008's derivation reads that java.lang.Character
    // lacks: Joining_Type, the viramas, Default_Ignorable_Code_Point, White_Space and NFKC_Casefold.
    requires io.ltr8.unicode.identifier;

    exports io.ltr8.internet;
}
