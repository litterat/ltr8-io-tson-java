plugins {
    id("java-library")
}

// The media type alone, so that ltr8-net holds nothing that is not an internet name or address when it leaves this
// build. It depends on nothing, and tson-base holds it as it holds ltr8-net, never the reverse.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
