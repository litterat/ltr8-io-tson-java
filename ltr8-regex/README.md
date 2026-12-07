# ltr8-regex

ltr8-regex is a Java implementation of I-Regexp, the interoperable regular expression format of
[RFC 9485](https://www.rfc-editor.org/rfc/rfc9485). It parses a pattern against the RFC's grammar, tests whether a
whole string matches it, and decides whether two patterns have any string in common.

I-Regexp is a deliberately small dialect: literals, `.`, character classes, Unicode general categories (`\p{Lu}`),
grouping, alternation and quantifiers. It has no captures, back-references, lookaround or anchors, so every pattern
is a regular language. That is what lets this library match in time linear in the input, with no backtracking, so a
pattern from an untrusted source cannot stall it.

It is not `java.util.regex`, and does not wrap it. `java.util.regex` accepts a large superset of I-Regexp and
matches some shared constructs differently; this library refuses everything outside the RFC's grammar. It does not
search within a string, capture groups or replace text.

## Requirements

- Java 25.
- JPMS module `io.ltr8.regex`, exporting `io.ltr8.regex`.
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
    e.position();     // 1
    e.getMessage();   // '\d' is not a valid I-Regexp escape (at position 1 in "\d{4}")
}
```

Two patterns are disjoint when no string matches both:

```java
IRegex lower = IRegex.parse("[a-z]+");
IRegex digits = IRegex.parse("[0-9]+");
IRegex decimal = IRegex.parse("\\p{Nd}+");
lower.isDisjointFrom(digits);     // true
digits.isDisjointFrom(decimal);   // false: "42" matches both
```

## The public types

| Task                                  | Type and member                                                     |
|---------------------------------------|---------------------------------------------------------------------|
| Parse a pattern                       | `IRegex.parse(String)`, throwing `IRegexSyntaxException`            |
| Test a whole string                   | `IRegex.matches(String)`                                            |
| Decide whether two patterns overlap   | `IRegex.isDisjointFrom(IRegex)`                                     |
| Get the source back                   | `IRegex.pattern()`                                                  |
| Where and why a pattern was refused   | `IRegexSyntaxException.position()`, `pattern()`, `getMessage()`     |
| Walk the parsed pattern               | `IRegex.ast()`, a `RegexNode`                                       |
| Name a Unicode general category       | `RegexCategory`, one constant per category the grammar admits       |

`RegexNode` is a sealed interface of records that mirror the RFC's grammar: `Alternation`, `Sequence`, `Repeat`,
`Group`, `AnyChar`, `Literal`, `CharClass` and `CategoryEscape`, with `ClassRange` and the sealed `Member` for a
class's contents. A `switch` over it is checked for exhaustiveness by the compiler. Printed, a tree reads as its
records do:

```java
IRegex.parse("ab|c").ast();
// Alternation[alternatives=[Sequence[pieces=[Literal[codePoint=97], Literal[codePoint=98]]], Literal[codePoint=99]]]
```

## Conformance to RFC 9485

- **The grammar is RFC 9485 §3's, exactly.** Everything outside it is a syntax error, never reinterpreted: the
  escapes `\d`, `\w`, `\s` and their complements, `\b`, back-references, `(?:` and lookaround, non-greedy
  quantifiers, character-class subtraction (`[a-z-[aeiou]]`), Unicode blocks (`\p{IsGreek}`), the short form `\pL`,
  and an empty class `[]`.
- **The categories are the RFC's `IsCategory` production**, case-sensitive: `L`, `M`, `N`, `P`, `Z`, `S`, `C` and
  their two-letter subcategories, except `Cs`, which the RFC does not admit.
- **Matching is whole-string**, as the RFC's Boolean result is. `^` and `$` are ordinary literal characters.
- **`.` matches any character except line feed and carriage return.**
- **Matching is by code point**, so `.` matches one supplementary character, not half a surrogate pair.
- **The Unicode version is the running JDK's.** RFC 9485 names no Unicode version, and `\p{..}` is answered from
  `Character.getType`, so its answer moves with the JDK: Java 25 carries Unicode 16.0. A code point assigned or
  recategorised in a later version can match `\p{Cn}` (unassigned) on one JDK and `\p{Lu}` on the next, and
  `isDisjointFrom` can change its answer with it. Pin the JDK where that matters.

## Rules a newcomer meets

- **Parse once, match many.** `IRegex.parse` validates and builds the tree; the first `matches` compiles it to an
  automaton that later calls reuse. An `IRegex` is never changed by its methods and may be shared between threads.
- **Errors are unchecked.** `IRegexSyntaxException` extends `RuntimeException`. `position()` is a code-point index
  into the pattern, at or just after the point where parsing stopped, and the message names the construct.
- **Very large expansions are refused at the first match.** A bounded quantifier is compiled by repeating its atom,
  so `a{0,1000000}` parses, and its first `matches` throws `IRegexSyntaxException` ("pattern expands to too many
  states to compile", position 0). The limit is 200,000 automaton instructions; RFC 9485 §8 permits an
  implementation to limit range quantifiers. A quantity above `Integer.MAX_VALUE` is refused at parse.
- **`isDisjointFrom` is exact, and can be expensive.** It answers yes or no for every pair, never "unknown". Its cost
  is not linear: it explores combined sets of automaton states, which for some pairs of patterns grows
  exponentially, `(a|b)*a(a|b){16}` against `(a|b)*b(a|b){16}` taking about a second. Do not run it on untrusted
  pairs without a time budget.
- **A lone surrogate in the input is a character.** Java strings may hold one; RFC 9485 matches only Unicode scalar
  values and does not say. Here it is one code point of category `C`, so `.`, `\p{C}` and a negated class match it.
- **`null` is refused** with a `NullPointerException` naming the argument.

## Licence

Apache License 2.0; see [LICENSE](LICENSE).
