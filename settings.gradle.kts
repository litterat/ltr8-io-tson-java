rootProject.name = "tson-java"

gradle.projectsEvaluated {
    allprojects {
        tasks.withType<JavaCompile>().configureEach {
            options.compilerArgs.add("-Xlint:-module")
        }
    }
}

include("tson-compiler")
include("tson-base")
include("ltr8-bind")
include("tson-schema")
include("ltr8-tson-numeric")
include("ltr8-tson-temporal")
include("ltr8-tson-policy")
include("ltr8-tson-internet")
include("ltr8-tson-binary")
include("ltr8-tson-uuid")
include("ltr8-tson-http")
include("ltr8-tson-docs")
include("ltr8-tson-jsonpointer")
include("tson-encoding")
include("tson-tree")
include("tson-cli")
include("tson")
include("tson-json")

// The formats this tree reads are in no release of these libraries yet, so each is built from the commit
// scripts/fetch-references.sh pins, never from a released jar. This stands until they are released, when the pins
// give way to versions.
for (library in listOf(
    "ltr8-number-java", "ltr8-uuid-java", "ltr8-bytes-java", "ltr8-jsonpointer-java", "ltr8-datetime-java",
    "ltr8-http-java", "ltr8-internet-java", "ltr8-unicode-identifier-java",
)) {
    val checkout = rootDir.resolve(".references/$library")
    if (!checkout.resolve("settings.gradle.kts").isFile) {
        throw GradleException("$checkout is missing: run scripts/fetch-references.sh")
    }
    includeBuild(checkout)
}
