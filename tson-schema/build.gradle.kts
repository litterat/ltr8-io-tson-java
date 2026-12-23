plugins {
    id("java-library")
}

dependencies {
    api(project(":tson-base"))
    // [TSON-DATA] §7.6's number grammar is ltr8-number's, and every TSON reader and numeric parser reads through
    // `schema.atom`'s one instance of it. `api`: `DataNumbers.GRAMMAR` is a `NumberGrammar`.
    api("io.ltr8:ltr8-number:1.0.0")
    // A client of the binder: the model classes are bind targets, each bound to its schema version.
    api(project(":ltr8-bind"))

    // TSON pins its `regex` atom to I-Regexp (RFC 9485), so RegexParser validates through the native engine rather
    // than through java.util.regex, which is a laxer superset. And `text_type.members` must answer to a `pattern` on
    // the same body, which is a regex match: the check belongs beside the length checks that share its method, so
    // the constraint model carries the dependency rather than splitting one coherence rule across two modules.
    // `implementation`: no public signature names a ltr8-iregex type.
    implementation("io.ltr8:ltr8-iregex:1.1.0")
    // A member's length is counted in code points through ltr8-unicode-units, as the atom's parser counts a value's,
    // and a refused text is quoted by the rule every ltr8 library quotes by. `implementation`: no public signature
    // names the library.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// meta.tn's and core.tn's resolved forms, for the tests that hold the resolver to them: they are test resources here,
// beside their documents, and the resolver is in modules that depend on this one.
val testResources = configurations.create("testResources") {
    isCanBeConsumed = true
    isCanBeResolved = false
}
artifacts.add(testResources.name, layout.projectDirectory.dir("src/test/resources"))
