plugins {
    id("java-library")
}

// Worked examples of walking the descriptors, kept out of the published jar, with tests of their own. The binder's
// tests never see the examples, so what they hold is what the descriptors guarantee; the examples' tests may reuse
// the binder tests' fixture classes.
val examples = sourceSets.create("examples")
val examplesTest = sourceSets.create("examplesTest")

dependencies {
    "examplesImplementation"(sourceSets["main"].output)

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    "examplesTestImplementation"(sourceSets["main"].output)
    "examplesTestImplementation"(examples.output)
    "examplesTestImplementation"(sourceSets["test"].output)
    "examplesTestImplementation"(platform("org.junit:junit-bom:6.0.3"))
    "examplesTestImplementation"("org.junit.jupiter:junit-jupiter")
    "examplesTestRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

val examplesTestTask = tasks.register<Test>("examplesTest") {
    group = "verification"
    description = "Runs the tests of the examples."
    testClassesDirs = examplesTest.output.classesDirs
    classpath = examplesTest.runtimeClasspath
    shouldRunAfter(tasks.named("test"))
}

tasks.named("check") {
    dependsOn(examplesTestTask)
}
