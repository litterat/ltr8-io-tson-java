plugins {
    id("java-library")
}

// A number's text read to its forms and exact value, and the rational and complex values, with no dependency, so
// that it can leave this build as ltr8-internet and ltr8-uuid are to. tson-atom and tson-schema hold it as `api`: a
// public signature of each names its types (`DataNumbers.GRAMMAR`, `RationalType`'s bounds).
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
