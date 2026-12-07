/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.regex;

import java.util.Objects;

/**
 * A parsed I-Regexp pattern (RFC 9485, "An Interoperable Regular Expression Format") -- this library's own
 * regex engine, so I-Regexp semantics are defined here rather than delegated to {@code java.util.regex} (which
 * accepts a large superset and matches shared constructs differently). {@link #parse} validates a pattern
 * against the RFC 9485 grammar and builds its {@link #ast() AST}, rejecting anything outside the interoperable
 * subset -- {@code \d}/{@code \w}/{@code \s}, character-class subtraction, capture/back-references, lookaround,
 * Unicode blocks, and so on. (I-Regexp treats {@code ^} and {@code $} as ordinary literal characters, not
 * anchors, so a pattern using them parses -- as literals.) This package's {@code package-info} carries the
 * conformance statement [TSON-SCHEMA] §9 requires, including the one divergence: the RFC pins no Unicode
 * version, and {@code \p{...}} resolves against the running JDK's.
 *
 * <p>{@link #matches(String)} tests a whole string against the pattern in guaranteed linear time (a Thompson
 * NFA, no backtracking -- no ReDoS). The name is the RFC's own, I-Regexp, which keeps it apart from {@code
 * java.util.regex} and any domain {@code Regex}/{@code Pattern} at a call site.
 */
public final class IRegex {

    private final String pattern;
    private final RegexNode ast;
    private NfaProgram program; // compiled lazily on first match, then reused

    private IRegex(String pattern, RegexNode ast) {
        this.pattern = pattern;
        this.ast = ast;
    }

    /**
     * Parses {@code pattern} as I-Regexp, returning its AST.
     *
     * @throws IRegexSyntaxException if {@code pattern} is not valid I-Regexp
     */
    public static IRegex parse(String pattern) {
        Objects.requireNonNull(pattern, "pattern");
        return new IRegex(pattern, new IRegexParser(pattern).parse());
    }

    /**
     * Whether {@code input} matches this pattern in its entirety (RFC 9485 §3's full-match semantics). Runs a
     * Thompson-NFA simulation in time linear in the input length -- no backtracking, so no catastrophic
     * blow-up on adversarial patterns. The NFA is compiled on the first call and reused.
     */
    public boolean matches(String input) {
        Objects.requireNonNull(input, "input");
        NfaProgram compiled = program;
        if (compiled == null) {
            compiled = NfaProgram.compile(ast, pattern);
            program = compiled;
        }
        return compiled.matches(input.codePoints().toArray());
    }

    /**
     * Whether this pattern and {@code other} are <b>disjoint</b> -- no string matches both. Exact (regular
     * languages have a decidable intersection-emptiness), so this is a definitive yes/no, never "unknown".
     *
     * <p><b>Not a choice-disjointness derivation.</b> [TSON-SCHEMA] §5.4 decides that by discrimination
     * class and forbids proving more -- "value-set separation such as disjoint numeric bounds or disjoint
     * patterns does not make a choice disjoint" -- so two {@code regex}-constrained variants are both
     * string-class and keep their tags however separated their languages. This answers the narrower
     * question, for a schema author reasoning about their own patterns.
     */
    public boolean isDisjointFrom(IRegex other) {
        Objects.requireNonNull(other, "other");
        return RegexDisjointness.disjoint(ast, other.ast);
    }

    /** The parsed syntax tree. */
    public RegexNode ast() {
        return ast;
    }

    /** The source pattern text this was parsed from. */
    public String pattern() {
        return pattern;
    }

    @Override
    public String toString() {
        return "IRegex[" + pattern + "]";
    }
}
