# ltr8-regex

ltr8-regex is a Java implementation of I-Regexp, the interoperable regular expression format of
[RFC 9485](https://www.rfc-editor.org/rfc/rfc9485). It parses a pattern against the RFC's grammar and tests whether
a whole string matches it.

I-Regexp is a deliberately small dialect: literals, `.`, character classes, Unicode general categories (`\p{Lu}`),
grouping, alternation and quantifiers. It has no captures, back-references, lookaround or anchors, so every pattern
is a regular language. That is what lets this library match in time linear in the input, with no backtracking, at a
cost per character that the size of the compiled pattern bounds (see
[Rules a newcomer meets](#rules-a-newcomer-meets)).

It is not `java.util.regex`, and does not wrap it. `java.util.regex` accepts a large superset of I-Regexp and
matches some shared constructs differently; this library refuses everything outside the RFC's grammar. It does not
search within a string, capture groups or replace text.

## Requirements

- Java 25.
- JPMS module `io.ltr8.iregex`, exporting the package `io.ltr8.iregex`.
- No dependencies.
- Maven coordinates `io.ltr8:ltr8-regex`.

## A first look

```java
IRegex sku = IRegex.parse("[A-Z]{3}-[0-9]{4}");
sku.matches("ABC-1234");       // true
sku.matches("ABC-1234 ");      // false: the whole string must match
sku.matches("ref ABC-1234");   // false
```

A pattern outside I-Regexp is refused when it is parsed:

```java
try {
    IRegex.parse("\\d{4}");
} catch (IRegexSyntaxException e) {
    e.position();      // 0
    e.description();   // '\d' is not a valid I-Regexp escape
    e.getMessage();    // '\d' is not a valid I-Regexp escape (at position 0 in "\d{4}")
}
```

## The public types

| Task                                  | Type and member                                                       |
|---------------------------------------|-----------------------------------------------------------------------|
| Parse a pattern                       | `IRegex.parse(String)`, throwing `IRegexSyntaxException`              |
| Parse, judging `\p{..}` by your data  | `IRegex.parse(String, IntUnaryOperator)`                              |
| Test a whole string                   | `IRegex.matches(CharSequence)`                                        |
| Get the source back                   | `IRegex.pattern()`, and `toString()`                                  |
| Where and why a pattern was refused   | `IRegexSyntaxException.position()`, `description()`, `getMessage()`   |
| The pattern refused, whole            | `IRegexSyntaxException.pattern()`                                     |

Those are the only two public types. Two `IRegex` are equal when their patterns are equal and they judge
categories by the same source, so a parsed pattern serves as a cache key; every pattern parsed without a source
shares one.

## Conformance to RFC 9485

- **The grammar is RFC 9485's**, and every pattern is checked against it, which the RFC calls a checking
  implementation. Everything outside the grammar is a syntax error, never reinterpreted: the escapes `\d`, `\w`,
  `\s` and their complements, `\b`, back-references, `(?:` and lookaround, non-greedy quantifiers, character-class
  subtraction (`[a-z-[aeiou]]`), Unicode blocks (`\p{IsGreek}`), the short form `\pL`, and an empty class `[]`.
- **A range or quantifier out of order is refused too.** The grammar alone admits `[z-a]` and `a{2,1}`, but the RFC
  gives a pattern the meaning XML Schema gives its regular expressions, and XML Schema makes a range whose start is
  above its end invalid and defines a quantifier `{n,m}` only where `n` is at most `m`.
- **The categories are the Unicode general categories the RFC's grammar lists**, case-sensitive: `L`, `M`, `N`,
  `P`, `Z`, `S`, `C` and their two-letter subcategories, except `Cs`, which the RFC does not admit. They are listed
  under [Unicode general categories](#unicode-general-categories).
- **Matching is whole-string.** The RFC defines one operation, whether a whole string matches a pattern, so a
  pattern is never searched for within the input, and `^` and `$` are ordinary literal characters.
- **`.` matches any character except line feed and carriage return.**
- **Matching is by code point**, so `.` matches one supplementary character, not half a surrogate pair.
- **An input holding a lone surrogate matches no pattern.** RFC 9485 matches sequences of Unicode scalar values,
  and a Java string may hold an unpaired surrogate, which is none. `matches` returns `false` for such a string,
  whatever the pattern, and throws nothing.
- **The Unicode version is the running JDK's.** RFC 9485 names no Unicode version, and `\p{..}` is answered from
  `Character.getType`, so choosing a Java version chooses the Unicode version a pattern is judged by: 15.0 on
  Java 21, 16.0 on Java 25, 17.0 on Java 26, unless the caller supplies a source of categories. The library
  carries no table of its own and reports no version. See
  [The Unicode version moves with Java](#the-unicode-version-moves-with-java).

## Unicode general categories

`\p{Name}` matches a character in the category, `\P{Name}` one outside it, and either may stand in a class. These
are the 36 names admitted, each with the `java.lang.Character` constant `Character.getType` answers for it, which is
also what a [category source](#supplying-the-categories) returns. A one-letter group covers the subcategories it
lists. Each example's category is the same on every Java from 21 on.

| Name | Unicode name          | Constant in `Character`                   | Example |
|------|-----------------------|-------------------------------------------|---------|
| `L`  | Letter                | any of `Lu` `Ll` `Lt` `Lm` `Lo`           | `A`     |
| `Lu` | Uppercase_Letter      | `UPPERCASE_LETTER`                        | `A`     |
| `Ll` | Lowercase_Letter      | `LOWERCASE_LETTER`                        | `a`     |
| `Lt` | Titlecase_Letter      | `TITLECASE_LETTER`                        | U+01C5  |
| `Lm` | Modifier_Letter       | `MODIFIER_LETTER`                         | U+02B0  |
| `Lo` | Other_Letter          | `OTHER_LETTER`                            | U+05D0  |
| `M`  | Mark                  | any of `Mn` `Mc` `Me`                     | U+0300  |
| `Mn` | Nonspacing_Mark       | `NON_SPACING_MARK`                        | U+0300  |
| `Mc` | Spacing_Mark          | `COMBINING_SPACING_MARK`                  | U+0903  |
| `Me` | Enclosing_Mark        | `ENCLOSING_MARK`                          | U+20DD  |
| `N`  | Number                | any of `Nd` `Nl` `No`                     | `0`     |
| `Nd` | Decimal_Number        | `DECIMAL_DIGIT_NUMBER`                    | `0`     |
| `Nl` | Letter_Number         | `LETTER_NUMBER`                           | U+2160  |
| `No` | Other_Number          | `OTHER_NUMBER`                            | U+00B2  |
| `P`  | Punctuation           | any of `Pc` `Pd` `Ps` `Pe` `Pi` `Pf` `Po` | `!`     |
| `Pc` | Connector_Punctuation | `CONNECTOR_PUNCTUATION`                   | `_`     |
| `Pd` | Dash_Punctuation      | `DASH_PUNCTUATION`                        | `-`     |
| `Ps` | Open_Punctuation      | `START_PUNCTUATION`                       | `(`     |
| `Pe` | Close_Punctuation     | `END_PUNCTUATION`                         | `)`     |
| `Pi` | Initial_Punctuation   | `INITIAL_QUOTE_PUNCTUATION`               | U+00AB  |
| `Pf` | Final_Punctuation     | `FINAL_QUOTE_PUNCTUATION`                 | U+00BB  |
| `Po` | Other_Punctuation     | `OTHER_PUNCTUATION`                       | `!`     |
| `Z`  | Separator             | any of `Zs` `Zl` `Zp`                     | U+0020  |
| `Zs` | Space_Separator       | `SPACE_SEPARATOR`                         | U+0020  |
| `Zl` | Line_Separator        | `LINE_SEPARATOR`                          | U+2028  |
| `Zp` | Paragraph_Separator   | `PARAGRAPH_SEPARATOR`                     | U+2029  |
| `S`  | Symbol                | any of `Sm` `Sc` `Sk` `So`                | `+`     |
| `Sm` | Math_Symbol           | `MATH_SYMBOL`                             | `+`     |
| `Sc` | Currency_Symbol       | `CURRENCY_SYMBOL`                         | `$`     |
| `Sk` | Modifier_Symbol       | `MODIFIER_SYMBOL`                         | `^`     |
| `So` | Other_Symbol          | `OTHER_SYMBOL`                            | U+00A9  |
| `C`  | Other                 | any of `Cc` `Cf` `Cn` `Co`                | U+0007  |
| `Cc` | Control               | `CONTROL`                                 | U+0007  |
| `Cf` | Format                | `FORMAT`                                  | U+00AD  |
| `Cn` | Unassigned            | `UNASSIGNED`                              | U+FFFF  |
| `Co` | Private_Use           | `PRIVATE_USE`                             | U+E000  |

`Cs` (Surrogate) is not admitted: RFC 9485's character ranges leave the surrogates out, and an input holding a lone
one matches nothing (see [Conformance](#conformance-to-rfc-9485)). So `C` covers `Cc`, `Cf`, `Cn` and `Co`, and no
`\p{..}` or `\P{..}` meets a surrogate. Nor is `LC` (Cased_Letter) admitted. Any other name, a script such as
`\p{Greek}` included, is refused, like the forms listed under [Conformance](#conformance-to-rfc-9485).

## The Unicode version moves with Java

Each Java release carries one version of the Unicode Character Database. A later version assigns code points an
earlier one leaves unassigned, and now and then moves an assigned code point to another category: U+0295 is `Ll` on
Java 21 and 25 and `Lo` on Java 26, and U+1171E is `Mn` on Java 21 and `Mc` on Java 25. A later Java carries a later
Unicode version still. `Character.getType` answers from that data, and so does every `\p{..}`:

```java
IRegex upper = IRegex.parse("\\p{Lu}");
IRegex unassigned = IRegex.parse("\\p{Cn}");

String tje = Character.toString(0x1C89);      // CYRILLIC CAPITAL LETTER TJE, assigned in Unicode 16.0
Character.getType(0x1C89);                    // Java 21: UNASSIGNED          Java 25: UPPERCASE_LETTER
upper.matches(tje);                           // Java 21: false               Java 25: true
unassigned.matches(tje);                      // Java 21: true                Java 25: false

String arkab = Character.toString(0x16EA0);   // BERIA ERFE CAPITAL LETTER ARKAB, assigned in Unicode 17.0
upper.matches(arkab);                         // Java 21 and 25: false        Java 26: true
```

So a string one deployment refuses, another on a newer Java accepts, and the reverse for a pattern that names `Cn` or
a negated category. A pattern holding no `\p{..}` or `\P{..}` answers the same on every Java version. Where two
processes must agree on a pattern that does, run them on the same Java release, or give both the same source.

### Supplying the categories

`IRegex.parse(String, IntUnaryOperator)` takes a function from a code point to its general category, answered in
`Character.getType`'s constants, those [listed with each category](#unicode-general-categories). A caller who must
judge by one Unicode version on every Java passes a table of that version. The library still carries none, and since
the vocabulary is the JDK's, the table's owner and this library need not name each other's types:

```java
// Stands in for a table generated from Unicode 15.0's UnicodeData.txt, which answers every code point.
IntUnaryOperator unicode15 = cp -> cp == 0x1C89 ? Character.UNASSIGNED : Character.getType(cp);

IRegex upper15 = IRegex.parse("\\p{Lu}", unicode15);
upper15.matches(tje);                         // Java 21, 25 and 26: false
upper15.equals(IRegex.parse("\\p{Lu}"));      // false: another source
```

The function must be pure, safe to call from any thread, and total over every Unicode scalar value. It is called
only when a `\p{..}` or `\P{..}`, alone or in a class, is tested against a code point of the input, perhaps more than
once for one code point, and never for a surrogate. An answer that is no `Character.getType` constant, or is
`Character.SURROGATE`, which no scalar value has, makes `matches` throw `IllegalArgumentException` naming the code
point and the answer.

## Rules a newcomer meets

- **Parse once, match many.** `IRegex.parse` validates the pattern and compiles it to an automaton that every
  `matches` reuses. An `IRegex` is immutable and may be shared between threads.
- **Errors are unchecked, and come only from `parse`.** `IRegexSyntaxException` extends `RuntimeException`, and
  `matches` never throws it. `position()` is the index, counted in code points from 0, of the first code point of
  the construct refused: the `\` of an escape, the `[` of a class, the `(` of a group, the first character of a
  class range, the quantifier of a piece. A construct cut short by the end of the pattern is reported at its start.
  `description()` is the reason alone; `getMessage()` adds the position and the pattern.
- **A refusal's message can be logged whatever the pattern.** `getMessage()` shows a pattern longer than 64 code
  points as the 64 around the position refused, each end cut off marked `...`, and shows a control character
  (U+0000 to U+001F, U+007F to U+009F), U+2028, U+2029 or a lone surrogate as `\uXXXX`, in the pattern and in the
  description alike, so a pattern cannot break or forge a line of a log. `pattern()` is the pattern exactly as passed:

  ```java
  try {
      IRegex.parse("ok\n\\d");
  } catch (IRegexSyntaxException e) {
      e.getMessage();    // '\d' is not a valid I-Regexp escape (at position 3 in "ok\u000A\d")
      e.pattern();       // "ok\n\\d", its line feed included
  }
  ```
- **A pattern that expands too far is refused at parse.** A bounded quantifier is compiled by repeating its atom,
  and the automaton may hold at most 200,000 instructions, the final accepting one included; RFC 9485 allows an
  implementation to limit bounded quantifiers. A character, `.`, a class or a category escape is one instruction, so
  `a{199999}` is the longest run of one character, and `a{200000}`, `a{0,1000000}` and `(a{1000}){1000}` are
  refused ("pattern expands to too many states to compile") at the quantifier whose repetition crosses the limit.
  The limit is fixed. A quantity above `Integer.MAX_VALUE` is refused too.
- **A pattern that nests too deeply is refused at parse.** Groups nest at most 1,000 deep; a deeper pattern is
  refused ("groups are nested too deeply") at the `(` that passes the limit. The limit is fixed. Neither `parse` nor
  `matches` takes more of the thread's stack for a longer or more deeply nested pattern.
- **Matching is linear in the input, at a cost per character the expansion limit bounds.** There is no
  backtracking, so no pattern makes matching worse than linear, but each character of the input may take a step
  through every instruction of the automaton, up to 200,000 of them: measured on JDK 25, patterns of that size such
  as `(a?){99999}` took 0.5 to 0.8 seconds per 1,000 characters of input, a figure that depends on the machine and is
  only indicative. A caller that takes both patterns and inputs from untrusted sources bounds the length of the input
  as well.
- **A match of a typical pattern allocates nothing.** A pattern that compiles to at most 63 character tests, which
  covers the usual field pattern, is matched without allocating, and one of up to 255, in an automaton of at most
  1,024 instructions, with one small array. A larger pattern allocates 16 bytes for each instruction of its
  automaton on every call, whatever the input, so at most 3.2 MB, which is garbage as soon as the call returns.
- **A lone surrogate in the input matches nothing**, and one in a pattern is refused: RFC 9485's grammar admits only
  scalar values.
- **`null` is refused** with a `NullPointerException` naming the argument.

## Licence

Apache License 2.0; see [LICENSE](LICENSE).

The grammar is [RFC 9485](https://www.rfc-editor.org/rfc/rfc9485)'s, and the comments of `IRegexParser` quote ABNF
productions from its section 3. Those productions carry the RFC's own terms:

> Copyright (c) 2023 IETF Trust and the persons identified as authors of the code. All rights reserved.
>
> Redistribution and use in source and binary forms, with or without modification, is permitted pursuant to, and
> subject to the license terms contained in, the Revised BSD License set forth in Section 4.c of the IETF Trust's
> Legal Provisions Relating to IETF Documents (https://trustee.ietf.org/license-info).
