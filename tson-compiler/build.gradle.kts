// src/testShared holds the conformance-runner support both runners need -- the corpus checkout search
// and the sidecar-reading contract. The Class 1 runner is here (the lexer and both grammars are here);
// the Class 2 runner is in :tson, where the front door that resolves, links and validates a schema is.
// One source of the contract rather than two, which is what RUNNER.md exists to keep from drifting.
sourceSets["test"].java.srcDir("src/testShared/java")
sourceSets["test"].resources.srcDir("src/testShared/resources")

dependencies {
    implementation(project(":tson-base"))
    implementation(project(":tson-schema"))
    // The standard list: the libraries a registry over no list of its own and the schemaless front doors compose,
    // and the vocabulary they make.
    implementation(project(":tson-atom"))
    // Which host class each schema entry binds to, loaded once per bind compile: the answer this engine's bind
    // readers are built from, shared with tson-json so the two encodings bind by one implementation. Public
    // signatures return its TsonTypeBinding (TsonCompiledSchema.binding), so it is `requires transitive`.
    implementation(project(":tson-encoding"))
    // The immutable TsonValue tree model, a pure leaf module. tson-compiler holds the engine that produces
    // and consumes it (TsonTreeReader/TsonTreeWriter, the reader.*TreeReader family) -- the same direction
    // as the tson-schema dependency, model in its own module, engine here. Public tson-compiler signatures
    // return TsonValue, so it is `requires transitive` in module-info and re-declared `api` in the tson module.
    implementation(project(":tson-tree"))
    // The native RFC 9485 I-Regexp engine. The atom vocabulary (RegexParser, and TextParser/UriParser via
    // their `pattern` constraint) validates regex values against it rather than java.util.regex, so this
    // implementation defines I-Regexp semantics rather than inheriting the JVM's. Used internally only (no
    // public tson-compiler signature returns a ltr8-iregex type), so `implementation` + a non-transitive
    // `requires` in module-info.
    implementation("io.ltr8:ltr8-iregex:1.1.0")
    // ltr8-bind has no dependency on tson-compiler/tson-schema (a leaf module), so depending on it
    // here directly is clean -- needed in main scope because the class-driven read/write front doors
    // (TsonObjectReader/TsonObjectWriter, and the DataClassObjectReader engine under them) live in
    // this module, so schema resolution can bind a DataValue onto a schema.meta class without a
    // module cycle. DefinitionResolver's atom-refinement merge is the caller that forces it.
    implementation(project(":ltr8-bind"))

    // temporal.tn's and policy.tn's libraries, which no main module here composes: a test reading a temporal type or
    // a policy document composes the library, and testShared's BundledTexts serves both documents.
    testImplementation(project(":ltr8-tson-temporal"))
    testImplementation(project(":ltr8-tson-policy"))
    // meta.tn's resolved form, which KernelWaitGraphTest builds the kernel's wait graph from.
    testRuntimeOnly(project(":tson-schema", "testResources"))

    // docs.tn's library, which a test about the documentation annotations names.
    testImplementation(project(":ltr8-tson-docs"))
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
