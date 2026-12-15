plugins {
    id("java-library")
}

// The bottom of the ltr8 libraries: what any of them counts, decodes or quotes over text, with no dependency, so that
// every other library can take it, ltr8-unicode-identifier included.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
