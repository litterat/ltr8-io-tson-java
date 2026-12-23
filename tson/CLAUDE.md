# tson — the front door

One class, `Tson`, over `tson-compiler`. Read `design/front-door-and-config.md`.

- `ProcessorConfig` is not here — it is a value in `tson-base`; construction (`Tson.builder()`) is what lives here.
- No main code here names a library or depends on an `ltr8-tson-*` module: a `Tson` holds the kernel and the libraries
  its caller names. A test names the libraries it composes (`BundledTson` for all of them).
- `Tson.validateSchema` owns the phase boundary: resolve only if the parse was whole, link only if resolution was clean,
  never register a schema that reported anything.
- Concurrent reads through one `Tson` are safe and stated on the class; `SharedInstanceConcurrencyTest` pins it.
- `Class2ConformanceSuiteTest` and the allocation harness live in this module's tests (`design/conformance-suite.md`,
  `design/build.md`).
- `ResolvedFixtureTest` holds the resolver to `meta-resolved.tn`, a test resource of `tson-schema` that stays in step
  with the kernel and reaches this module's tests through its `testResources`.
