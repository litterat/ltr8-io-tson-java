plugins {
    id("java-library")
}

dependencies {
    // `StandardLibraries.ALL` starts with `TsonKernel.LIBRARY`, and its members are `TsonLibrary`s. `api`: a caller
    // naming the list names both.
    api(project(":tson-schema"))
    api(project(":tson-base"))

    // numeric.tn's, binary.tn's, net.tn's, uuid.tn's and http.tn's libraries are each their own module's;
    // `StandardLibraries.NUMERIC`, `BINARY`, `NET`, `UUID` and `HTTP` are they. `api`: a schema over one holds the
    // library's constraint records as its bodies, so a caller walking one names their classes.
    api(project(":ltr8-tson-numeric"))
    api(project(":ltr8-tson-binary"))
    api(project(":ltr8-tson-internet"))
    api(project(":ltr8-tson-uuid"))
    api(project(":ltr8-tson-http"))
    // docs.tn's library, `StandardLibraries.DOCS`. `implementation`: it binds no class, so a caller walking a schema
    // over it names none of its module's.
    implementation(project(":ltr8-tson-docs"))

    // temporal.tn's library, which a test of how a refusal from a library's own module is read composes.
    testImplementation(project(":ltr8-tson-temporal"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
