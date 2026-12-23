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
include("tson-atom")
include("ltr8-tson-numeric")
include("ltr8-tson-temporal")
include("ltr8-tson-policy")
include("ltr8-tson-internet")
include("ltr8-tson-binary")
include("ltr8-tson-uuid")
include("ltr8-tson-http")
include("ltr8-tson-docs")
include("tson-encoding")
include("tson-tree")
include("tson-cli")
include("tson")
include("tson-json")

