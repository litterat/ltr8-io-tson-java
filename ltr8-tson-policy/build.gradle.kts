plugins {
    id("java-library")
}

dependencies {
    // `TsonPolicy.LIBRARY` is a `TsonLibrary`, and a record is built from tson-base's `ProcessorPolicy`.
    api(project(":tson-schema"))
    api(project(":tson-base"))
    // The records carry ltr8-bind's annotations, read where they bind.
    implementation(project(":ltr8-bind"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The library's text is policy.tn itself, packaged straight from the repo's spec/m, so there is one file per document
// to keep in step with the spec. At the module's root, outside every package, so tson-schema's TsonLibrary can read it
// through TsonPolicy without the package being opened.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("policy.tn")
    }
}
