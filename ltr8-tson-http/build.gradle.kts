plugins {
    id("java-library")
}

dependencies {
    // `TsonHttp.LIBRARY` is a `TsonLibrary`, and the constraint record is a `meta.Atom` body.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The constraint record carries ltr8-bind's annotations, read where it binds.
    implementation(project(":ltr8-bind"))

    // The media type reads through ltr8-http to its `MediaType`. `api`: the value is a host type the library binds.
    api("io.ltr8:ltr8-http:1.0.0")
    // A refused text is quoted by the rule every ltr8 library quotes by.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The library's text is http.tn itself, packaged straight from the repo's spec/m, so there is one file per document
// to keep in step with the spec. At the module's root, outside every package, so tson-schema's TsonLibrary can read
// it through TsonHttp without the package being opened.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("http.tn")
    }
}
