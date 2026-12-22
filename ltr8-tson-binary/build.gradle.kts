plugins {
    id("java-library")
}

dependencies {
    // `TsonBinary.LIBRARY` is a `TsonLibrary`, and the constraint record is a `meta.Atom` body.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint record carries ltr8-bind's annotations, read where it binds.
    implementation(project(":ltr8-bind"))

    // `bytes` is RFC 4648's alphabets, padded, which java.util.Base64 is laxer than, so its parser reads and writes
    // through ltr8-bytes. `implementation`: the value is a byte[], and no public signature names the library.
    implementation("io.ltr8:ltr8-bytes:1.0.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The library's text is binary.tn itself, packaged straight from the repo's spec/m, so there is one file per document
// to keep in step with the spec. At the module's root, outside every package, so tson-schema's TsonLibrary can read
// it through TsonBinary without the package being opened.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("binary.tn")
    }
}
