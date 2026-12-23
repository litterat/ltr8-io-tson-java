plugins {
    id("java-library")
}

dependencies {
    // `TsonDocs.LIBRARY` is a `TsonLibrary`.
    api(project(":tson-schema"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
