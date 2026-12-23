plugins {
    id("java-library")
}

// The allocation probe, shared with :tson's harness -- see that srcDir's note there.
sourceSets["test"].java.srcDir("../tson-base/src/testShared/java")

// The bundled libraries, and a Tson over them, for a test composing them.
sourceSets["test"].java.srcDir("../tson-compiler/src/testShared/java")
sourceSets["test"].resources.srcDir("../tson-compiler/src/testShared/resources")
sourceSets["test"].java.srcDir("../tson/src/testShared/java")

dependencies {
    // A JSON stack of its own -- lexer, event stream, tree, readers -- rather than a second front end over
    // `tson-compiler`'s `TsonEventSource`. The lexical, structural and tree layers depend on nothing: RFC 8259
    // is an external standard and none of them is TSON-specific.
    //
    // `ltr8-bind` is the one dependency, and it is the shape `tson-compiler` already takes on it: a
    // dependency-free binding engine that reads a class's own descriptor, so a JSON document binds to a Java
    // object with no TSON schema in sight. `api` rather than `implementation` because a caller building a
    // `DataBindContext` to hand `JsonObjectReader` names its types directly.
    //
    // The schema-directed decode of [TSON-JSON] §5-§8 does *not* bring a dependency on `tson-compiler`. What a
    // compiled JSON reader needs is `TsonSchema` -- a record in `tson-schema`, a module requiring only `tson-base`.
    // So what crosses from the schema pipeline is its output, a value model; the resolve -> link -> register phases
    // that produce it stay `tson-compiler`'s and are named by no type in this module.
    api(project(":tson-base"))
    api(project(":ltr8-bind"))

    // `TsonSchema` and the `schema.meta` value model the compiled readers walk, and `TsonLibrary`, whose scalars
    // and atoms a class-directed read binds by: [TSON-JSON] §5.1 hands a string's content to the atom's own parser
    // exactly as a TSON quoted token's text would be, so the libraries are the type system's and not an encoding's.
    api(project(":tson-schema"))

    // Which host class each schema entry binds to, the answer bind mode's readers are built from -- the one
    // `tson-compiler` builds its own on, so the two encodings bind by one implementation without this module
    // depending on that engine. `JsonCompiledSchema.binding(...)` returns its `TsonTypeBinding`, hence `api`.
    api(project(":tson-encoding"))

    // RFC 8259 §6's number, `NumberGrammar.JSON`, which the lexer reads by; no signature here names it.
    implementation("io.ltr8:ltr8-number:1.0.0")

    // Tests only, and one direction only. Producing a `TsonSchema` means parsing, resolving and
    // linking a schema document, which is `tson-compiler`'s and reached here through the `:tson` front door
    // -- so the schema-directed readers are exercised against schemas resolved by the real pipeline, the bundled
    // libraries included, rather than against a value model assembled by hand. It is also what a cross-encoding parity
    // test needs, since asserting one verdict over both encodings means running both.
    testImplementation(project(":tson"))

    // The bundled libraries, which no main code here composes: a test names the libraries it composes.
    testImplementation(project(":ltr8-tson-numeric"))
    testImplementation(project(":ltr8-tson-binary"))
    testImplementation(project(":ltr8-tson-internet"))
    testImplementation(project(":ltr8-tson-uuid"))
    testImplementation(project(":ltr8-tson-http"))
    testImplementation(project(":ltr8-tson-docs"))
    testImplementation(project(":ltr8-tson-temporal"))
    testImplementation(project(":ltr8-tson-policy"))

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// This encoding's allocation harness alone, with its report on stdout. It also runs as part of `test`,
// where its assertions are the point and the numbers scroll past; this task is for when the numbers *are*
// the point. The mirror of `:tson:allocationReport`, and it takes the same `-Dtson.alloc.jfr=<file>` for a
// Flight Recorder run when the next question is "where".
tasks.register<Test>("allocationReport") {
    group = "verification"
    description = "Runs the JSON allocation harness alone, printing bytes allocated per read."
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("io.ltr8.tson.json.perf.*") }
    testLogging { showStandardStreams = true }
    outputs.upToDateWhen { false }   // a measurement is never up to date
    val recording = providers.systemProperty("tson.alloc.jfr")
    if (recording.isPresent) {
        jvmArgs("-XX:StartFlightRecording=settings=profile,filename=${recording.get()}")
    }
}
