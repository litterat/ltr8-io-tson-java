plugins {
    id("java-library")
}

dependencies {
    // `TsonUuid.LIBRARY` is a `TsonLibrary`, and the constraint record is a `meta.Atom` body.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint record carries ltr8-bind's annotations, read where it binds.
    implementation(project(":ltr8-bind"))

    // `uuid` is RFC 9562's one text form, which UUID.fromString is laxer than, so its parser reads through ltr8-uuid.
    // `implementation`: the value is java.util.UUID, and no public signature names the library.
    implementation("io.ltr8:ltr8-uuid:1.0.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The library's text is uuid.tn itself, packaged straight from the repo's spec/m, so there is one file per document
// to keep in step with the spec. At the module's root, outside every package, so tson-schema's TsonLibrary can read
// it through TsonUuid without the package being opened.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("uuid.tn")
    }
}
