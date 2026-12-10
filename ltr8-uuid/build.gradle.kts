plugins {
    id("java-library")
}

// A copy of the library io.ltr8:ltr8-uuid (repository ltr8-uuid-java, commit 41af1da), held here until it is
// published. Then this module goes and the library becomes a dependency as ltr8-unicode-identifier is. The copy is
// ahead of that commit by Uuids.parse taking a CharSequence and its ranged form, by tryParse, isValid, the
// configurable UuidParser and the variant RFC_9562 renamed IETF, by Uuids.timestamp replaced by unixMillis,
// timestampField and timestampInstant, by the parse taking the caller's value and refusal functions (UuidValue,
// UuidRefusal, UuidReader), by the builder's validate reporting every violation to the caller's UuidOptionRefusal
// with build() its caller, and versions taking long, by the exact form read on a fast path, byte[] input,
// writeText, octets at an offset, UuidRefusal a lambda of syntax and a LENGTH refusal's index, and by the allocation
// test and the README's table it holds, which the library takes before the two are compared again.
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
