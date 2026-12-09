plugins {
    id("java-library")
}

// Worked examples of walking the descriptors, kept out of the published jar, with tests of their own. The binder's
// tests never see the examples, so what they hold is what the descriptors guarantee; the examples' tests may reuse
// the binder tests' fixture classes.
val examples = sourceSets.create("examples")
val examplesTest = sourceSets.create("examplesTest")

// The JMH benchmark of calling through the descriptors, kept out of the published jar and out of `check`. `build`
// compiles it, so it cannot rot; only `bench` runs it.
val bench = sourceSets.create("bench")
val jmhVersion = "1.37"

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

    "benchImplementation"(sourceSets["main"].output)
    "benchImplementation"("org.openjdk.jmh:jmh-core:$jmhVersion")
    "benchAnnotationProcessor"("org.openjdk.jmh:jmh-generator-annprocess:$jmhVersion")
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

tasks.named("build") {
    dependsOn(bench.classesTaskName)
}

// `./gradlew :ltr8-bind:bench`, with the gc profiler; `-PjmhArgs="..."` passes JMH options, a benchmark's name
// pattern among them.
tasks.register<JavaExec>("bench") {
    group = "verification"
    description = "Runs the JMH benchmark of calling through the descriptors."
    classpath = bench.runtimeClasspath
    mainClass.set("org.openjdk.jmh.Main")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    val extra = providers.gradleProperty("jmhArgs").map { it.split(" ").filter(String::isNotBlank) }
    args = listOf("-prof", "gc") + extra.getOrElse(emptyList())
}
