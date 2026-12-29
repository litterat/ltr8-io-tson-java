plugins {
    id("java-library")
}

dependencies {
    // `TsonHttp.LIBRARY` is a `TsonLibrary`, and each constraint record is a `meta.Atom` body.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // A constraint record carries ltr8-bind's annotations, read where it binds.
    implementation(project(":ltr8-bind"))

    // Each atom reads through ltr8-http to its `MediaType` or `MediaRange`. `api`: the value is a host type the library
    // binds.
    api("io.ltr8:ltr8-http:1.0.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    // A processor over the kernel and this library alone, to read a schema and a document end to end.
    testImplementation(project(":tson"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
