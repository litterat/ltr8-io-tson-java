# Build, measurement and publishing

The full command list, what the allocation harness measures, and what `publishToMavenLocal` produces. Current form
only; history lives in git.

**Invariants**

- No system Gradle — always the wrapper. `build` runs javadoc, so doclint failures are build failures.
- Modules build side by side and test classes run in parallel forked JVMs, so a test owns no fixed port and no
  fixed path, and a task reaches another module only through a declared dependency. Either breaks as a flake, not
  a failure.
- Retention across reads is a flat 0 bytes per read; transient-byte ceilings are loose on purpose — the shape is the
  signal, not the number.
- Per-value cost is measured as a difference between two document sizes, never as a whole-read total.
- No remote repository is configured, deliberately; every version carries `-SNAPSHOT`.

Related: `design/conformance-suite.md`.

## Commands

No system Gradle — always use the wrapper:

```
./gradlew build                   # also builds the javadoc/sources jars, so doclint runs under `build`
./gradlew test
./gradlew publishToMavenLocal     # installs every module into ~/.m2 as io.ltr8:<module>:0.40.0-SNAPSHOT
./gradlew :tson-compiler:test --tests "io.ltr8.tson.compiler.lexer.LexerTest"
./gradlew :tson-compiler:test --tests "io.ltr8.tson.compiler.TsonDataParserTest"
./gradlew :tson-compiler:test --tests "io.ltr8.tson.compiler.ConformanceSuiteTest"  # class1; needs the corpus
./gradlew :tson:test --tests "io.ltr8.tson.Class2ConformanceSuiteTest"                 # class2, same corpus
./gradlew :tson-compiler:test --tests "io.ltr8.tson.compiler.TsonSchemaLinkerTest"
./gradlew :tson-compiler:test --tests "io.ltr8.tson.compiler.TsonCompiledSchemaRegistryTest"
./gradlew :tson-compiler:test --tests "io.ltr8.tson.compiler.resolver.DefinitionResolverTest"
./gradlew :tson-cli:installDist   # then tson-cli/build/install/tson/bin/tson validate ...
./gradlew :tson:allocationReport  # the allocation harness alone, numbers on stdout
./gradlew :tson-base:test         # the shared vocabulary: diagnostics, policies, identity, schema sources
./gradlew :tson-json:test         # the JSON encoding's own stack
./gradlew :ltr8-bytes:test --tests "io.ltr8.bytes.HubVectorsTest"  # a library's hub vectors; needs the hub
```

**A library is held to its hub's vectors.** Each `ltr8-*` library but `ltr8-bind` has a `HubVectorsTest` that reads
the stated cases of its hub (`../ltr8-bytes/conformance/cases/`, and so on) through the reader in `hub-vectors/`,
which the root build adds to each of their test sources rather than making a module, so that no library depends on
another to be tested. The hub is read from its working tree, not pinned: until a library moves out, its vectors and
its code change together. `ltr8.hub.<name>`, `LTR8_HUB_<NAME>` or `LTR8_HUBS` names another place. An absent hub
aborts through `Assumptions` and reads green, as the TSON corpus does, unless `LTR8_REQUIRE_HUB_VECTORS` is set.

**Allocation is measured, not assumed** (`AllocationHarnessTest`, `tson/src/test/.../perf/`, with
`JsonAllocationHarnessTest` the JSON stack's own; `AllocationProbe` is shared from
`tson-base/src/testShared`). Two separate questions over the bind read path: **retention** — settled heap
across 20,000 reads of one schema, plus a
weak-reference check that no read output stays reachable, both currently a flat **0 bytes per read**, which
is what the "resolve every schema at startup, then read" design claims and nothing else asserts — and
**transient bytes**, reported per read with a ceiling loose enough to survive a JDK upgrade and tight enough
to catch a 50x mistake (a `Pattern` per character was one, at 188 bytes per character written). Numbers move
with the JDK and the machine; treat the *shape* as the signal — `whereAReadsBytesGo` splits a read into
stream/tree/bind so a change says which stage moved. **Per-*value* work needs a difference, not a total**: a
per-record map is a fraction of a read and two whole-read figures land within noise of each other, so both
harnesses also report bytes per bound record, measured between a document of 4 records and one of 64. What
that costs is a ratchet here; the exact properties are pinned where they are cheap to state — that a name
index is built once per class in `ltr8-bind` (`DataClassRecordFieldIndexTest`), and that a repeated
*undeclared* field is still reported in each reader's own test, that being the one repeat a filled slot
cannot answer for — because a threshold tight enough to catch a tenth of a read is a budget the next JDK
breaks. `AllocationProbe`'s Javadoc has the Flight Recorder
flags for when the next question is "where".

**Publishing is packaging, not release.** Every subproject applies `maven-publish` with a `mavenJava`
publication (the `java` component plus sources and javadoc jars) and a POM carrying name/description/
url/licence, so `publishToMavenLocal` gives another project on the same machine an ordinary
`io.ltr8:tson:0.40.0-SNAPSHOT` dependency instead of an included build. **No remote repository is
configured, deliberately** — Maven Central needs signed artifacts and a POM with scm/developers, and
publishing under a name is not a decision the build should make quietly. The jars carry real
`module-info.class`es, so a consumer works on the class path or the module path. The two dependencies from outside
this build resolve from Maven Central: `io.ltr8:ltr8-iregex` lands in a consumer's POM at runtime scope (an
`implementation` dependency of the modules that use it), and `io.ltr8:ltr8-unicode-identifier` at compile scope
through `tson-base`, whose public signatures name its types.
