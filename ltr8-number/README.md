# ltr8-number

ltr8-number reads a number's text, in full, against one grammar, and gives the number's form and its exact value.
`NumberGrammar` recognizes a text and decomposes it into the grammar's own components, as written (`NumberForm`,
`RationalForm`, `ComplexForm`); `NumberForms` reads a form to its exact `BigInteger` or `BigDecimal`;
`NumberNarrowing` narrows that value to a Java numeric type. `Rational` and `Complex` are an exact fraction and an
exact complex number.

## Requirements

- The source is Java 21 and compiles with `--release 21`. This build compiles it with JDK 25, so its jar needs
  Java 25.
- JPMS module `io.ltr8.number`, exporting `io.ltr8.number`.
- No dependencies.

## What it reads

The grammar, in ABNF ([RFC 5234](https://www.rfc-editor.org/rfc/rfc5234)), except that a quoted string matches its
exact characters rather than either case: the radix prefixes and the special values are lowercase only, and `e`/`E`
and `p`/`P` are each written out. `number` is what `NumberGrammar.tryParse` reads, and its four alternatives are
pairwise disjoint; `rational`, `hex-float` and `complex` are each read only through their own entry point.

```
number          = special-value / based-integer / float / integer
sign            = "+" / "-"
digits          = DIGIT *( ["_"] DIGIT )                ; "_" only between digits
decimal-natural = "0" / ( nonzero-digit *( ["_"] DIGIT ) ) ; no leading zeros
nonzero-digit   = %x31-39
integer         = [sign] decimal-natural
based-integer   = [sign] ( "0x" hex-digits / "0o" octal-digits / "0b" binary-digits )
hex-digits      = HEXDIG *( ["_"] HEXDIG )
octal-digits    = ODIGIT *( ["_"] ODIGIT )
binary-digits   = BDIGIT *( ["_"] BDIGIT )
float           = [sign] decimal-float
decimal-float   = decimal-natural "." digits [ exponent ]
                / "." digits [ exponent ]
                / decimal-natural exponent
exponent        = ( "e" / "E" ) [sign] digits
special-value   = [sign] infinity / ".nan"
infinity        = ".inf" / ".infinity"

rational        = [sign] decimal-natural "/" denominator
denominator     = nonzero-digit *( ["_"] DIGIT )
hex-float       = [sign] "0x" hex-digits [ "." hex-digits ] hex-exponent
                / [sign] "0x" "." hex-digits hex-exponent
hex-exponent    = ( "p" / "P" ) [sign] digits
complex         = [sign] magnitude sign magnitude imag-unit
                / [sign] magnitude imag-unit
magnitude       = decimal-natural [ "." digits ] [ exponent ]
                / "." digits [ exponent ]
imag-unit       = "i" / "j"

DIGIT           = %x30-39
ODIGIT          = %x30-37
BDIGIT          = "0" / "1"
HEXDIG          = DIGIT / %x41-46 / %x61-66
```

## What it refuses

Every entry point reads the whole text, and a text the grammar does not match in full is no number: the entry point
returns `Optional.empty()` (`false` from `isHexFloat`), never a prefix. So `007`, `5.`, `1_`, `1__0`, `0X1F`, `+.nan`,
`.NaN`, `3e`, `1/0`, `1/05` and `3 4i` are all refused, and none of them throws.

## The values

- `NumberForms.toBigInteger` and `toBigDecimal` read an integer, based-integer or float form to its exact value, so
  `255` and `0xFF`, `.5` and `0.5`, `1_000` and `1000` are equal. `floatToken` writes a `float` or `double` back in
  the grammar, the special values as `.nan`, `+.inf` and `-.inf`.
- `NumberNarrowing` narrows an exact value to a Java numeric type, throwing `ArithmeticException` where the target
  cannot hold it exactly and `IllegalArgumentException` where the target is no numeric type it reaches. A decimal has
  no integral reading.
- `Rational` is a numerator and a strictly positive denominator, preserved as written (2/4 stays 2/4) and compared by
  value (2/4 equals 1/2). `Complex` is a real and an imaginary `BigDecimal`, compared by the record's own equality.
