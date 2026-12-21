plugins {
    id("java-library")
}

dependencies {
    // `TsonTemporal.LIBRARY` is a `TsonLibrary`, and the constraint records are `meta.Atom` bodies.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint records carry ltr8-bind's annotations, read where they bind.
    implementation(project(":ltr8-bind"))

    // The five atoms are RFC 3339's forms, which java.time's parsers are laxer than and refuse in words of their own,
    // so the parsers read through ltr8-datetime. `implementation`: the values are java.time's, and no public
    // signature names the library.
    implementation("io.ltr8:ltr8-datetime:1.0.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The library's text is temporal.tn itself, packaged straight from the repo's spec/m, so there is one file per
// document to keep in step with the spec. At the module's root, outside every package, so tson-schema's
// TsonLibrary can read it through TsonTemporal without the package being opened.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("temporal.tn")
    }
}
