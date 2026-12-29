plugins {
    id("java-library")
}

dependencies {
    // `TsonJsonPointer.LIBRARY` is a `TsonLibrary`, and the constraint record is a `meta.Atom` body.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint record carries ltr8-bind's annotations, read where it binds.
    implementation(project(":ltr8-bind"))

    // `json_pointer` reads through ltr8-jsonpointer to its value. `api`: the value is a host type the library binds,
    // and a caller's registered read or write is handed its format.
    api("io.ltr8:ltr8-jsonpointer:1.0.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    // A processor over the kernel and this library alone, to read a schema and a document end to end.
    testImplementation(project(":tson"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
