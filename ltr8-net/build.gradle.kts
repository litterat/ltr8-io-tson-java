plugins {
    id("java-library")
}

dependencies {
    // Native recognizers for network text formats, each an external standard rather than TSON's: RFC 3986 URIs and
    // RFC 3987 IRIs (java.net.URI implements RFC 2396 rather than either, so nothing is delegated to it), addresses,
    // and IDNA2008 host names. tson-base depends on it (canonical identity) and tson-atom (the uri, iri, address and
    // host families), never the reverse.
    //
    // ltr8-unicode-identifier is its one dependency: IDNA2008, implemented here, derives a code point's validity from
    // Unicode properties the JDK lacks (Joining_Type, the viramas, Default_Ignorable_Code_Point, White_Space,
    // NFKC_Casefold), and a host name is judged in NFC and names the runtime's Unicode version. `implementation`: no
    // public signature here names one of its types.
    implementation("io.ltr8:ltr8-unicode-identifier:1.0.0")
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
