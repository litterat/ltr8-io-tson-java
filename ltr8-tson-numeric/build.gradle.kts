plugins {
    id("java-library")
}

dependencies {
    // `TsonNumeric.LIBRARY` is a `TsonLibrary`, and the constraint records are `meta.Atom` bodies.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint records carry ltr8-bind's annotations, read where they bind.
    implementation(project(":ltr8-bind"))

    // `rational` and `complex` read to ltr8-number's values, and `RationalType`'s bounds are `Rational`s. `api`: the
    // values are host types the library binds.
    api("io.ltr8:ltr8-number:1.0.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The library's text is numeric.tn itself, packaged straight from the repo's spec/m, so there is one file per document
// to keep in step with the spec. At the module's root, outside every package, so tson-schema's TsonLibrary can read
// it through TsonNumeric without the package being opened.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("numeric.tn")
    }
}
