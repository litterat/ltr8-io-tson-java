plugins {
    id("application")
}

application {
    mainClass.set("io.ltr8.tson.cli.TsonCli")
    // The installed command is `tson` (matching its own usage text), not the Gradle module name
    // `tson-cli`. Unrelated to the TsonCli class or the io.ltr8.tson.Tson library facade.
    applicationName = "tson"
}

// The libraries a test composes when it names none of its own (BundledLibraries) and a Tson over them (BundledTson),
// shared with every module's tests.
sourceSets["test"].java.srcDir("../tson-compiler/src/testShared/java")
sourceSets["test"].resources.srcDir("../tson-compiler/src/testShared/resources")
sourceSets["test"].java.srcDir("../tson/src/testShared/java")

dependencies {
    implementation(project(":tson-base"))
    implementation(project(":tson"))
    implementation(project(":tson-compiler"))
    implementation(project(":tson-schema"))

    // The JSON encoding, so `validate` can read a .json input against a TSON schema
    // ([TSON-JSON] §3.4's out-of-band binding). One CLI over both encodings is the point:
    // the report, the exit codes and the policy field are the run's, not an encoding's.
    implementation(project(":tson-json"))

    // The libraries the one processor the commands build is composed with, as cli.tn lists them (`CliProcessor`).
    // A report states its policy in policy.tn's records.
    implementation(project(":ltr8-tson-numeric"))
    implementation(project(":ltr8-tson-binary"))
    implementation(project(":ltr8-tson-temporal"))
    implementation(project(":ltr8-tson-internet"))
    implementation(project(":ltr8-tson-uuid"))
    implementation(project(":ltr8-tson-http"))
    implementation(project(":ltr8-tson-docs"))
    implementation(project(":ltr8-tson-jsonpointer"))
    implementation(project(":ltr8-tson-policy"))

    implementation(project(":ltr8-bind"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
