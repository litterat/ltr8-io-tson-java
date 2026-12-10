# ltr8-number

ltr8-number reads a number's text, in full, against a grammar of five switches, and gives the number's form and its
exact value. `NumberGrammar` recognizes a text and decomposes it into the grammar's own components, as written
(`NumberForm`, `RationalForm`, `ComplexForm`); `NumberForms` reads a form to its exact `BigInteger` or `BigDecimal`;
`NumberNarrowing` narrows that value to a Java numeric type. `Rational` and `Complex` are an exact fraction and an
exact complex number.

The library keeps two things apart: a form preserves the text as written, digits, separators, radix and sign each as
they stand, and the value read from a form is the number's, so equal values read equal (`255` and `0xFF`, `.5` and
`0.5`, `1_000` and `1000`).

## Requirements

- The source is Java 21 and compiles with `--release 21`. This build compiles it with JDK 25, so its jar needs
  Java 25.
- JPMS module `io.ltr8.number`, exporting `io.ltr8.number`.
- No dependencies.

## What it implements

- **`NumberGrammar.JSON`**, every switch off: `tryParse` reads exactly RFC 8259 §6's `number`.
- **The hex float** (`isHexFloat`) is C99's hexadecimal floating constant (ISO/IEC 9899:1999 §6.4.4.2), the form
  IEEE 754-2019 §5.12.3 names for a hexadecimal significand. It differs from C99's in that the prefix is lowercase
  `0x` only, a point is followed by a digit (`0x1.p0` is refused), there is no suffix (`f`, `l`), and it may open with
  a sign.
- **The special values** `.nan`, `.inf` and `.infinity` follow YAML 1.2.2's core schema (§10.3.2), except that they
  are lowercase only and `.infinity` is also read. As there, `.nan` is never signed.
- **Everything else is a switch**, stated below: a leading `+`, a leading point, `_` separators, radix prefixes and
  the special values. The rational and complex forms are this grammar's own, read only through their entry points.

## The grammar

```java
NumberGrammar grammar = NumberGrammar.builder()   // every switch off until given
        .allowPlusSign(true)
        .allowLeadingPoint(true)
        .allowSeparators(true)
        .allowRadixPrefixes(true)
        .allowSpecialValues(true)
        .build();                                 // immutable, and safe to share between threads
```

In ABNF ([RFC 5234](https://www.rfc-editor.org/rfc/rfc5234)), except that a quoted string matches its exact characters
rather than either case: the radix prefixes and the special values are lowercase only, and `e`/`E` and `p`/`P` are
each written out. A rule marked with a switch is absent where the switch is off. `number` is what `tryParse` reads,
and its four alternatives are pairwise disjoint; `rational`, `hex-float` and `complex` are each read only through
their own entry point (`tryRational`, `isHexFloat`, `tryComplex`).

```
number          = special-value / based-integer / float / integer
lead-sign       = "+" / "-"                         ; "+" only with allowPlusSign
sign            = "+" / "-"
sep             = "_"                               ; only with allowSeparators
digits          = DIGIT *( [sep] DIGIT )
decimal-natural = "0" / ( nonzero-digit *( [sep] DIGIT ) ) ; no leading zeros
nonzero-digit   = %x31-39
integer         = [lead-sign] decimal-natural
based-integer   = [lead-sign] ( "0x" hex-digits / "0o" octal-digits / "0b" binary-digits )
                                                    ; only with allowRadixPrefixes
hex-digits      = HEXDIG *( [sep] HEXDIG )
octal-digits    = ODIGIT *( [sep] ODIGIT )
binary-digits   = BDIGIT *( [sep] BDIGIT )
float           = [lead-sign] decimal-float
decimal-float   = decimal-natural "." digits [ exponent ]
                / "." digits [ exponent ]           ; only with allowLeadingPoint
                / decimal-natural exponent
exponent        = ( "e" / "E" ) [sign] digits
special-value   = [lead-sign] infinity / ".nan"     ; only with allowSpecialValues
infinity        = ".inf" / ".infinity"

rational        = [lead-sign] decimal-natural "/" denominator
denominator     = nonzero-digit *( [sep] DIGIT )
hex-float       = [lead-sign] "0x" hex-digits [ "." hex-digits ] hex-exponent
                / [lead-sign] "0x" "." hex-digits hex-exponent
hex-exponent    = ( "p" / "P" ) [sign] digits
complex         = [lead-sign] magnitude sign magnitude imag-unit
                / [lead-sign] magnitude imag-unit
magnitude       = decimal-natural [ "." digits ] [ exponent ]
                / "." digits [ exponent ]           ; only with allowLeadingPoint
imag-unit       = "i" / "j"

DIGIT           = %x30-39
ODIGIT          = %x30-37
BDIGIT          = "0" / "1"
HEXDIG          = DIGIT / %x41-46 / %x61-66
```

What each switch governs, by entry point:

| Switch | `tryParse` | `isHexFloat` | `tryRational` | `tryComplex` |
|---|---|---|---|---|
| `allowPlusSign` | `+` opening the number, an infinity's included | `+` opening it | `+` opening it | `+` opening it |
| `allowLeadingPoint` | `.5` | nothing: `0x.8p1` is the form's own | nothing | `.5` as either magnitude |
| `allowSeparators` | every digit run | every digit run | both digit runs | every digit run |
| `allowRadixPrefixes` | `0x`, `0o`, `0b` integers | nothing: `0x` is the form's own | nothing | nothing |
| `allowSpecialValues` | `.nan`, `.inf`, `.infinity` | nothing | nothing | nothing |

An exponent's sign and the sign between a complex number's parts are never governed: RFC 8259 has the first, and the
second is the operator the form requires. Only `JSON` is named here, a published standard's; a consumer wanting
another grammar, every switch on included, builds it as above. A switch only adds texts: a text two grammars both
read is read to one form.

## What it refuses

Every entry point reads the whole text, and a text the grammar does not match in full is no number: the entry point
returns `Optional.empty()` (`false` from `isHexFloat`), never a prefix. So, under every grammar, `007`, `5.`, `1_`,
`1__0`, `0X1F`, `+.nan`, `.NaN`, `3e`, `1/0`, `1/05` and `3 4i` are refused, and none of them throws.

## The values

- `NumberForms.toBigInteger` and `toBigDecimal` read an integer, based-integer or float form to its exact value.
  `floatToken` writes a `float` or `double` back in the grammar with every switch on, the special values as `.nan`,
  `+.inf` and `-.inf`.
- `NumberNarrowing` narrows an exact value to a Java numeric type, throwing `ArithmeticException` where the target
  cannot hold it exactly and `IllegalArgumentException` where the target is no numeric type it reaches. A decimal has
  no integral reading.
- `Rational` is a numerator and a strictly positive denominator, preserved as written (2/4 stays 2/4) and compared by
  value (2/4 equals 1/2). `Complex` is a real and an imaginary `BigDecimal`, compared by the record's own equality.
