plugins {
    id("java-library")
}

dependencies {
    // No main dependency: the engine reads nothing but the JDK's Unicode data.
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
