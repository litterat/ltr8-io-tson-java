plugins {
    id("java-library")
}

dependencies {
    // A pure, immutable value model (TsonValue and its node types), not even on ltr8-bind: the nodes aren't bind
    // targets, they're produced by hand-written readers in tson-compiler. The data-tree counterpart to tson-schema's
    // schema.meta model. ltr8-jsonpointer reads TsonValue.at's pointer, whose syntax exception `at` lets through.
    api("io.ltr8:ltr8-jsonpointer:1.0.0")
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
