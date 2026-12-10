plugins {
    id("java-library")
}

// RFC 3339's date, time and date-time, and the duration and period cut from its Appendix A, read to java.time's
// values, with no dependency, so that it can leave this build as ltr8-internet and ltr8-uuid are to. tson-atom holds it as
// it holds ltr8-uuid: the values are the JDK's, so no public signature above names the library.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// What a parse allocates is measured in the interpreter, which allocates exactly what the bytecode does. Compiled code
// can only allocate less, and C2 removes an allocation at one call site and not at another, so a compiled figure
// moves with what was inlined; the interpreter's is the most any caller's call allocates, the same on every run. On
// its own task so that the rest of the suite keeps the JIT; `test` runs it.
val parseAllocation = tasks.register<Test>("parseAllocation") {
    description = "Measures what each parse allocates, in the interpreter, against the figures the README states."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("*ParseAllocationTest") }
    jvmArgs("-Xint")
}

tasks.test {
    filter { excludeTestsMatching("*ParseAllocationTest") }
    dependsOn(parseAllocation)
}
