plugins {
    id("java-library")
}

dependencies {
    // `TsonInternet.LIBRARY` is a `TsonLibrary`, and the constraint records are `meta.Atom` bodies.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint records carry ltr8-bind's annotations, read where they bind.
    implementation(project(":ltr8-bind"))

    // The network atoms read through ltr8-internet's recognizers to its values, and the media type through ltr8-http
    // to its `MediaType`. `api`: the values are host types the library binds, and the records' network facets are
    // ltr8-internet's `CidrNetwork` pair.
    api("io.ltr8:ltr8-internet:1.0.1")
    api("io.ltr8:ltr8-http:1.0.0")
    // `uuid` is RFC 9562's one text form, which UUID.fromString is laxer than, so its parser reads through ltr8-uuid.
    // `implementation`: the value is java.util.UUID, and no public signature names the library.
    implementation("io.ltr8:ltr8-uuid:1.0.0")
    // A `pattern` facet is I-Regexp (RFC 9485), matched through ltr8-iregex rather than java.util.regex.
    implementation("io.ltr8:ltr8-iregex:1.1.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The library's text is net.tn itself, packaged straight from the repo's spec/m, so there is one file per document to
// keep in step with the spec. At the module's root, outside every package, so tson-schema's TsonLibrary can read it
// through TsonInternet without the package being opened.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("net.tn")
    }
}
