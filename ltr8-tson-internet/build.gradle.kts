plugins {
    id("java-library")
}

dependencies {
    // `TsonInternet.LIBRARY` is a `TsonLibrary`, and the constraint records are `meta.Atom` bodies.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint records carry ltr8-bind's annotations, read where they bind.
    implementation(project(":ltr8-bind"))

    // The network atoms read through ltr8-internet's recognizers to its values. `api`: the values are host types the
    // library binds, and the records' network facets are ltr8-internet's `CidrNetwork` pair.
    api("io.ltr8:ltr8-internet:1.0.1")
    // A `pattern` facet is I-Regexp (RFC 9485), matched through ltr8-iregex rather than java.util.regex.
    implementation("io.ltr8:ltr8-iregex:1.1.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    // A processor over the kernel and this library alone, to read a schema and a document end to end.
    testImplementation(project(":tson"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
