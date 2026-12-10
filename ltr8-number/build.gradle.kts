plugins {
    id("java-library")
}

// A number's text read to its forms and exact value, and the rational and complex values, with no dependency, so
// that it can leave this build as ltr8-internet and ltr8-uuid are to. tson-atom and tson-schema hold it as `api`: a
// public signature of each names its types (`BaseValue.NumberValue`'s form, `RationalType`'s bounds).
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
