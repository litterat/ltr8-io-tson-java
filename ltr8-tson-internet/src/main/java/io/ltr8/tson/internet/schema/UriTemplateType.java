package io.ltr8.tson.internet.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.schema.unicode.TextFamily;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * net.tn's {@code net.uri_template_type} constructor (RFC 6570): {@code text_type}'s length and pattern facets,
 * {@code atom.specification}'s {@code spec} pinned to RFC 6570, and its own {@code max_level}. Pure constraint
 * values -- {@code UriTemplateTypeConstructor}'s atom does the reading. Every field is flat, mirroring the resolved
 * shape -- see {@link UriType}.
 */
@Typename(name = "net.uri_template_type")
public record UriTemplateType(TypeChain chain,
        String spec, @Field("min_length") Optional<Long> minLength,
                     @Field("max_length") Optional<Long> maxLength,
                     Optional<Long> length, Optional<String> pattern,
                     Optional<List<String>> members,
                     @Field("max_level") Optional<Long> maxLevel,
                     Normalization normalization) implements Atom, TextFamily {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public UriTemplateType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public UriTemplateType(String spec, Optional<Long> minLength, Optional<Long> maxLength, Optional<Long> length,
            Optional<String> pattern, Optional<List<String>> members, Optional<Long> maxLevel,
            Normalization normalization) {
        this(TypeChain.EMPTY, spec, minLength, maxLength, length, pattern, members, maxLevel, normalization);
    }

    @Override
    public UriTemplateType withChain(TypeChain chain) {
        return new UriTemplateType(chain, spec, minLength, maxLength, length, pattern, members, maxLevel,
                normalization);
    }

    /** RFC 6570, the one {@code spec} every {@code uri_template_type} carries. */
    public static final String SPEC = "https://www.rfc-editor.org/rfc/rfc6570";

    /** {@code uri_template => !net.uri_template_type {}} -- net.tn's {@code uri_template}, every level admitted. */
    public static final UriTemplateType UNCONSTRAINED = new UriTemplateType(SPEC, Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Normalization.NONE);

    /** RFC 6570 §1.2's levels, the range {@code max_level} lies in. */
    private static final int LOWEST_LEVEL = 1;
    private static final int HIGHEST_LEVEL = 4;

    /** The {@code text_type} facets this composes, as the {@link TextType} that owns their comparison rules. */
    public TextType textConstraints() {
        return new TextType(minLength, maxLength, length, pattern, members, normalization);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The text facets narrow as {@link TextType#constraintsCheck} says; {@code max_level} may only fall.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof UriTemplateType other)) {
            return List.of("refines a uri_template with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>(textConstraints().constraintsCheck(other.textConstraints()));
        AtomNarrowing.checkAtMost(violations, "max_level", maxLevel, other.maxLevel);
        return List.copyOf(violations);
    }

    /** {@inheritDoc} <p>{@link TextType#coherenceCheck}'s rule, and {@code max_level} one of RFC 6570's levels. */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>(textConstraints().coherenceCheck());
        AtomCoherence.checkWithin(violations, "max_level", maxLevel, LOWEST_LEVEL, HIGHEST_LEVEL);
        return List.copyOf(violations);
    }
}
