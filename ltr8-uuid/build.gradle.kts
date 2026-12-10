plugins {
    id("java-library")
}

// A copy of the library io.ltr8:ltr8-uuid (repository ltr8-uuid-java, commit 41af1da), held here until it is
// published. Then this module goes and the library becomes a dependency as ltr8-unicode-identifier is. The copy is
// ahead of that commit by Uuids.parse taking a CharSequence and its ranged form, by tryParse, isValid, the
// configurable UuidParser and the variant RFC_9562 renamed IETF, and by Uuids.timestamp replaced by unixMillis,
// timestampField and timestampInstant, which the library takes before the two are compared again.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
