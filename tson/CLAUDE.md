# tson — the front door

One class, `Tson`, over `tson-compiler`. Read `design/front-door-and-config.md`.

- `ProcessorConfig` is not here — it is a value in `tson-base`; construction (`Tson.of(config)`) is what lives here.
- `Tson.validateSchema` owns the phase boundary: resolve only if the parse was whole, link only if resolution was clean,
  never register a schema that reported anything.
- Concurrent reads through one `Tson` are safe and stated on the class; `SharedInstanceConcurrencyTest` pins it.
- `Class2ConformanceSuiteTest` and the allocation harness live in this module's tests (`design/conformance-suite.md`,
  `design/build.md`).
- `ResolvedFixtureTest` holds the resolver to each bundled schema's `*-resolved.tn`, a test resource of its document's
  module that stays in step with the document. It reaches this module's tests through that module's `testResources`,
  which `build.gradle.kts` lists: a new fixture is a new entry there.
