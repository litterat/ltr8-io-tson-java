plugins {
    id("java-library")
}

// The generator that writes the carried tables, and the Unicode data files it writes them from as its resources:
// a source set of its own, so neither is in the published jar. The tests read the files through its parser.
val tables = sourceSets.create("tables")
val ucd = "src/tables/resources/io/ltr8/unicode/ucd"

dependencies {
    // Unicode Character Database properties and the algorithms over them, to the Unicode standards and nothing
    // else. A pure leaf: it knows nothing of TSON, so every module that reads
    // Unicode data -- tson-base's identifier profile and name hygiene, and ltr8-net's host names -- shares one
    // set of tables at one Unicode version, and none depends on another to reach them.
    testImplementation(tables.output)
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// `./gradlew :ltr8-unicode:generateUnicodeTables [-PunicodeVersion=16.0.0]`
tasks.register<JavaExec>("generateUnicodeTables") {
    group = "build"
    description = "Writes the carried Unicode tables from the data files of one Unicode version."
    val version = providers.gradleProperty("unicodeVersion").getOrElse("16.0.0")
    classpath = tables.runtimeClasspath
    mainClass.set("io.ltr8.unicode.tables.GenerateTables")
    args(file("$ucd/$version"), file("src/main/java/io/ltr8/unicode"))
}
