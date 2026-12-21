plugins {
    id("java-library")
}

dependencies {
    // A general binding engine with no knowledge of TSON -- the same standing as `ltr8-iregex` and the
    // JDK's own `java.net.http`, both of which this module already rests on. `ProcessorConfig` carries what a
    // deployment binds with; the engine that does it is a system library, not a layer above this one.
    api(project(":ltr8-bind"))
    // Native recognizers for network text formats. `api`: `CanonicalIdentity` and the sources split a reference
    // with `Iri`, and their values are host types the libraries bind, so a consumer naming one needs it readable.
    api("io.ltr8:ltr8-internet:1.0.1")
    // The media type. `api` for the same reason: `MediaType` is a host type the libraries bind.
    api("io.ltr8:ltr8-http:1.0.0")
    // Unicode's identifier mechanisms, a library of its own repository like ltr8-iregex. `api`: the engines above read
    // the tables directly (NFC, NFKC_Casefold, XID), so a module that requires this one reads them without naming a
    // second module.
    api("io.ltr8:ltr8-unicode-identifier:1.1.0")
    // Text measured and UTF-8 decoded without substitution. `implementation`: no public signature here names its types.
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")

    // The bottom of the stack: what every encoding and every phase reports through, and the position type
    // a report points at. A true pure leaf -- depends on nothing, and nothing here knows what a TSON
    // document or a JSON one looks like. That is the point: a diagnostic vocabulary shared by two encodings
    // has to be reachable from both without either dragging the other in.
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
