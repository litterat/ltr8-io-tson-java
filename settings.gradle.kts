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
include("tson-encoding")
include("tson-tree")
include("ltr8-internet")
include("ltr8-http")
include("ltr8-uuid")
include("ltr8-datetime")
include("ltr8-bytes")
include("ltr8-number")
include("ltr8-jsonpointer")
include("ltr8-unicode-units")
include("tson-cli")
include("tson")
include("tson-json")

