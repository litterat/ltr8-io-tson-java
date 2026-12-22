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
