# ltr8-unicode-units — text measured, decoded and quoted (`io.ltr8.unicode.units`)

The bottom of the `ltr8` libraries: it depends on nothing, so that each of them, `ltr8-unicode-identifier` included,
can take it. Read the module's entry in `design/modules.md`.

- **Every scan over `CharSequence` has a `String` copy.** `text instanceof String s ? scan(s, …) : scan(text, …)`, each
  a private method typed for its argument. One shared loop goes megamorphic on `charAt` once callers pass more than one
  type: measured 85 ns against 8.5 ns for a 40-character `String`. Merging the copies, or routing the `CharSequence`
  copy through a public entry point (which dispatches again), undoes it. `Quote.of` alone has one loop: it reads at
  most 80 units, on a refusal. A private scan two classes share sits in the package-private `Sequences`, never behind
  another class's public method.
- **Keep each hot method under 325 bytes of bytecode**, the JIT's inline limit (`javap -c -p`); the copies are separate
  small methods for that reason.
- **`Utf8.decode` hands the JDK's decoder only what `Sequences` has passed.** `new String(…, UTF_8)` substitutes U+FFFD
  for what it cannot decode; the validating pass before it is what makes the call never substitute.
- **Ill-formed octets count by Unicode §3.9's maximal subparts, and the JDK is not the oracle for a surrogate's
  encoding.** For `ED` then `A0`–`BF` the JDK writes one U+FFFD where §3.9, `TextDecoder` and Python write one per
  octet: `ED A0 80` is three here. `AgreementTest.bySection39` rewrites that `ED` before asking the JDK; an oracle that
  does not is wrong there, not the count.
- **No Unicode character data, and nothing asked of the runtime's.** `Quote`'s escaped set is a frozen list of code
  points, never extended, so that a quotation is the same on every runtime, Unicode version and port; what changes with
  each Unicode version -- General_Category, default ignorables, and so the limit on combining marks in a row -- is
  `ltr8-unicode-identifier`'s, which carries versioned tables. A release per Unicode version is what this library
  exists not to need.
- A refusal is a packed `long` (reason ordinal, index) until `Utf8.read` hands it to a `Utf8Refusal`, so `isValid`
  allocates nothing. `ThrowingRefusal`, `Utf8Refusal.throwing()`, is the one place a `Utf8SyntaxException` is built,
  and nothing here catches one.
