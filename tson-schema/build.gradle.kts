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

    // `text_type.members` must answer to a `pattern` on the same body, which is a regex match. The engine
    // is an internal library like any other and the check belongs beside the length checks that share its
    // method, so the constraint model carries the dependency rather than splitting one coherence rule
    // across two modules. `implementation`: no public schema-model signature names a ltr8-iregex type.
    implementation("io.ltr8:ltr8-iregex:1.1.0")
    // A member's length is counted in code points through ltr8-unicode-units, as the atom's parser counts a value's.
    // `implementation`: no public signature names the library.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// TsonBundledSchemas needs the bundled schemas' own source files on the classpath at runtime (none can be resolved
// from nothing -- see that class's own Javadoc). Packaged straight from the repo's own spec/m rather than a duplicated
// copy under src/main/resources, so there is exactly one file per document to keep in sync with the spec.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("spec/m")) {
        include("meta.tn", "core.tn")
    }
}
