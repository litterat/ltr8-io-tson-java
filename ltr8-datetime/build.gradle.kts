plugins {
    id("java-library")
}

// RFC 3339's date, time and date-time read to java.time's values, with no dependency, so that it can leave this
// build as ltr8-net and ltr8-uuid are to. tson-atom holds it as it holds ltr8-uuid: the values are the JDK's, so no
// public signature above names the library.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
