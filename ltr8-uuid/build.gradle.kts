plugins {
    id("java-library")
}

// A copy of the library io.ltr8:ltr8-uuid (repository ltr8-uuid-java, commit 41af1da), held here until it is
// published. Then this module goes and the library becomes a dependency as ltr8-unicode-identifier is. A change to
// it is made in the library's own repository, never here.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
