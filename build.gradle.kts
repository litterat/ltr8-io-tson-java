allprojects {
    group = "io.ltr8"
    version = "0.40.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }
}

/**
 * One line per module for its published POM -- the same account CLAUDE.md's own module list gives.
 */
val moduleDescriptions = mapOf(
    "tson" to "TSON front door: the Tson facade over the compiler's readers, writers and registries",
    "tson-compiler" to "TSON engine: lexer, both grammars, schema resolution, Class 2 compilation, readers, writers",
    "tson-base" to "The diagnostic vocabulary and source positions every encoding and phase reports through",
    "tson-schema" to "TSON resolved-schema value model plus the schema registry and identity algorithm",
    "tson-atom" to "The built-in atom vocabulary: which tokens each family accepts, and what host value results",
    "tson-encoding" to "Which host class each schema entry binds to: the one binding both encodings read objects through",
    "tson-tree" to "TSON data-document tree model: TsonValue and its pure immutable node types",
    "ltr8-bind" to "A binding engine between data values and Java objects: descriptors, annotations and bridges",
    "ltr8-internet" to "Native network text formats: URIs and IRIs, IPv4 and IPv6 addresses, CIDR networks, EUI-48",
    "ltr8-http" to "The values an HTTP field carries: the RFC 6838 media type with RFC 9110 parameters",
    "ltr8-uuid" to "RFC 9562 UUIDs over java.util.UUID: strict parsing, variant, version, time, octets; no generation",
    "ltr8-datetime" to "RFC 3339 dates, times and date-times read strictly to java.time values, with bounds",
    "ltr8-bytes" to "RFC 4648 base64, base64url, base32 and base16 read strictly to octets and written back, with lengths",
    "ltr8-number" to "A number's text read in full to its forms and exact value, and exact rational and complex values",
    "ltr8-jsonpointer" to "RFC 6901 JSON Pointer read to its reference tokens and written back, as text and URI fragment",
    "ltr8-unicode-units" to "Text measured in code points, UTF-8 octets and UTF-16 units, UTF-8 judged, and quoted",
    "tson-cli" to "The tson command-line application",
    "tson-json" to "The JSON encoding of TSON: an RFC 8259 stack of its own, aligned with JEP 540's JSON API"
)

subprojects {
    apply(plugin = "java")
    apply(plugin = "maven-publish")

    configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(25))
        }
        // Part of the publication, not an extra: a consumer reading this API in an IDE is the audience.
        withSourcesJar()
        withJavadocJar()
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all"))
    }

    // A library leaves this build for consumers from Java 21, and only `--release` holds its sources to 21's API: a
    // toolchain of 25 compiles a call newer than 21 without a word. Its tests reach no consumer, so they keep 25.
    if (name.startsWith("ltr8-") && name != "ltr8-bind") {
        tasks.named<JavaCompile>("compileJava") {
            options.release.set(21)
        }
    }

    tasks.withType<Javadoc> {
        options.encoding = "UTF-8"

        // Every doclint group except `missing`. Not every public member earns a doc comment -- an
        // obvious accessor is clearer undocumented than wrapped in a restatement of its own name --
        // so `missing` (no comment / no @param / no @return) is noise here, and ~560 lines of it
        // buried the errors that do matter. What stays on is the half that catches real breakage:
        // `reference` (a {@link} to something that doesn't exist), `syntax`, `html`, `accessibility`.
        //
        // Written as addStringOption because Gradle has no first-class doclint setting: it emits
        // `-<key> <value>`, so the flag rides in the key and `-quiet` is a harmless filler value.
        (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:all,-missing", "-quiet")
    }

    tasks.withType<Test> {
        useJUnitPlatform()

        // Test classes are spread over forked JVMs, up to one per core; Gradle's worker limit caps the total
        // across the modules testing at once. A class still has its JVM to itself while it runs, so
        // process-wide state it restores (System.out) is safe. A fixed port or a fixed path is not.
        maxParallelForks = Runtime.getRuntime().availableProcessors()

        // CI sets this so a missing conformance corpus fails the build instead of aborting through
        // Assumptions. An abort reads green, which is how CI ran none of the shared corpus for as
        // long as it did -- see SuiteCheckout. Passed through explicitly rather than left to
        // environment inheritance, so the daemon sees it change.
        System.getenv("TSON_REQUIRE_TEST_SUITE")?.let { environment("TSON_REQUIRE_TEST_SUITE", it) }
        System.getProperty("tson.testSuite.dir")?.let { systemProperty("tson.testSuite.dir", it) }

        // The conformance corpus is a real test input that lives outside this build, so Gradle cannot
        // see a vector change and would report the previous run's result as up to date -- a stale green
        // over an edited corpus, which is the one thing a conformance signal must not do. Declared here
        // with the same search order SuiteCheckout uses, so editing a vector re-runs the suite.
        val corpus = listOfNotNull(
            System.getProperty("tson.testSuite.dir")?.let { file(it) },
            rootProject.file("../ltr8-io-tson-test-suite"),
            rootProject.file(".references/ltr8-io-tson-test-suite")
        ).firstOrNull { it.isDirectory }
        corpus?.let { inputs.dir(it).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("conformanceCorpus") }
    }

    // A library's hub (../ltr8-bytes, and so on) holds the vectors every port of it must answer, and its HubVectorsTest
    // reads them through the reader they all share, hub-vectors/. The hub is found, and declared an input, as the TSON
    // corpus is above; the settings that name it are passed through so the daemon sees them change.
    if (name.startsWith("ltr8-") && name != "ltr8-bind") {
        val hub = name
        val key = hub.removePrefix("ltr8-")
        val variable = "LTR8_HUB_" + key.uppercase().replace('-', '_')
        configure<SourceSetContainer> {
            named("test") { java.srcDir(rootProject.file("hub-vectors/src/test/java")) }
        }
        tasks.withType<Test> {
            listOf("LTR8_REQUIRE_HUB_VECTORS", "LTR8_HUBS", variable).forEach { v ->
                System.getenv(v)?.let { environment(v, it) }
            }
            listOf("ltr8.hub.$key", "ltr8.hubs", "ltr8.require.hub.vectors").forEach { p ->
                System.getProperty(p)?.let { systemProperty(p, it) }
            }
            val cases = listOfNotNull(
                (System.getProperty("ltr8.hub.$key") ?: System.getenv(variable))?.let { file(it) },
                (System.getProperty("ltr8.hubs") ?: System.getenv("LTR8_HUBS"))?.let { file(it).resolve(hub) },
                rootProject.file("../$hub")
            ).map { it.resolve("conformance/cases") }.firstOrNull { it.isDirectory }
            cases?.let { inputs.dir(it).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("hubVectors") }
        }
    }

    // Every module publishes, so `./gradlew publishToMavenLocal` puts the whole set in ~/.m2 and another
    // project takes an ordinary `io.ltr8:tson:<version>` dependency instead of an included build. The jars
    // carry real `module-info.class`es, so they work on the module path as well as the class path.
    //
    // **Deliberately no remote repository.** This is packaging, not release: Maven Central needs signed
    // artifacts and a POM carrying scm/developers/url, and publishing under a name is a decision this build
    // should not make quietly. What is here is the part a consuming project needs.
    configure<PublishingExtension> {
        publications {
            create<MavenPublication>("mavenJava") {
                from(components["java"])
                pom {
                    name.set(project.name)
                    description.set(moduleDescriptions.getValue(project.name))
                    url.set("https://github.com/litterat/ltr8-io-tson-java")
                    licenses {
                        license {
                            name.set("The Apache License, Version 2.0")
                            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                        }
                    }
                }
            }
        }
    }
}
