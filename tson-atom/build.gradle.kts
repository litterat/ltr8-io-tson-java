plugins {
    id("java-library")
}

dependencies {
    // The atom families are the type system's, not the text encoding's: [TSON-JSON] §5.1 hands a JSON
    // string's content to the atom's own parser exactly as a TSON quoted token's text would be, so both
    // encodings read the same families to the same host values. This module is that vocabulary, over the
    // four things it genuinely needs and nothing else.
    //
    // The schema model's constraint records are what a parser holds (an IntegerParser holds an IntegerType),
    // and `schema.atom`'s host values are what several of them produce -- so `tson-schema` is api, not
    // implementation: a caller naming AtomParsers names a `Top` at the call site.
    api(project(":tson-schema"))
    api(project(":tson-base"))

    // TSON's `number` production and its numeric atoms' text forms are ltr8-number's grammar, and `rational` and
    // `complex` read to its values. `api`: `DataNumbers.GRAMMAR` is a `NumberGrammar`.
    api("io.ltr8:ltr8-number:1.0.0")

    // TSON pins its `regex` atom to I-Regexp (RFC 9485), so RegexParser validates through the native
    // engine rather than through java.util.regex, which is a laxer superset.
    implementation("io.ltr8:ltr8-iregex:1.1.0")

    // net.tn's, uuid.tn's and http.tn's libraries are each their own module's; `StandardLibraries.NET`, `UUID` and
    // `HTTP` are they. `api`: a schema over one holds the library's constraint records as its bodies, so a caller
    // walking one names their classes.
    api(project(":ltr8-tson-internet"))
    api(project(":ltr8-tson-uuid"))
    api(project(":ltr8-tson-http"))

    // TSON's `bytes` atom is RFC 4648's alphabets, padded, which java.util.Base64 is laxer than, so BytesParser reads
    // and writes through ltr8-bytes. `implementation`: the value is a byte[], and no public signature names the library.
    implementation("io.ltr8:ltr8-bytes:1.0.0")

    // A refused text is quoted by the rule every ltr8 library quotes by, and a length counted in code points, through
    // ltr8-unicode-units. `implementation`: no public signature names the library.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    // temporal.tn's library, which a test of how a refusal from a library's own module is read composes.
    testImplementation(project(":ltr8-tson-temporal"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
