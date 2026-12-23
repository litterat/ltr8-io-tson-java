plugins {
    id("java-library")
}

// The libraries a test composes when it names none of its own (BundledLibraries) and a Tson over them (BundledTson),
// shared with every module's tests.
sourceSets["test"].java.srcDir("../tson-compiler/src/testShared/java")
sourceSets["test"].resources.srcDir("../tson-compiler/src/testShared/resources")
sourceSets["test"].java.srcDir("../tson/src/testShared/java")

dependencies {
    // What both encodings join when a document is read into Java objects: a linked schema and the binding engine
    // that describes host classes. `api`, because `TsonTypeBinding` holds their types (`EntryKey`, `Top`,
    // `DataClass`), and the two stacks above already depend on both, so no module gains a dependency it lacked.
    // `tson-base` arrives through them.
    api(project(":tson-schema"))
    api(project(":ltr8-bind"))

    // The tree a value entry no class binds is held as, which a bind compile refuses (`UnboundValues`).
    implementation(project(":tson-tree"))

    // Tests only, and one direction only: a binding is loaded from a schema resolved and linked by the real
    // pipeline, which is `tson-compiler`'s and reached through the front door, as `tson-json`'s tests reach it.
    testImplementation(project(":tson"))
    // The bundled libraries, which testShared's BundledLibraries and BundledTexts compose.
    testImplementation(project(":ltr8-tson-numeric"))
    testImplementation(project(":ltr8-tson-binary"))
    testImplementation(project(":ltr8-tson-internet"))
    testImplementation(project(":ltr8-tson-uuid"))
    testImplementation(project(":ltr8-tson-http"))
    testImplementation(project(":ltr8-tson-docs"))
    testImplementation(project(":ltr8-tson-temporal"))
    testImplementation(project(":ltr8-tson-policy"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
