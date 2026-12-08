package io.ltr8.tson.schema.net;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextFamily;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * net.tn's {@code net.uri_type} constructor (§5.5's {@code uri} and {@code uri_reference} atoms):
 * {@code text_type}'s length and pattern facets, {@code atom.specification}'s {@code spec} pinned to RFC
 * 3986, and its own {@code schemes}, {@code allow_relative} and {@code allow_fragment} fields. Pure constraint values, no
 * parsing/validation behavior -- {@code tson-atom}'s {@code UriParser} holds one of these and does the
 * actual reading/writing.
 *
 * <p>{@code allow_relative} is RFC 3986's own split: left at its default the value space is a
 * URI-reference (§4.1), a URI or a relative reference; withdrawn it is a URI (§3), which has a scheme.
 * {@code allow_fragment} withdrawn refuses a fragment (§3.5), so the two withdrawn together are an
 * absolute-URI (§4.3). {@code schemes} is a member set compared case-insensitively, as §3.1 compares a
 * scheme, and a value with no scheme is outside it.
 *
 * <p><b>Every field is flat, mirroring the resolved shape rather than the composition that produced
 * it</b> -- composition always flattens (§5.8), so an instance's wire record carries every facet side by
 * side with no sub-record anywhere, and a component nesting one under a name the wire doesn't have
 * receives nothing at all. See {@link RegexType}, declared by the same composition, for the longer form
 * of this note; {@link EmailType} and {@link Cidr4Type} are the same shape again.
 *
 * <p>{@code spec} is a bare {@link String}, not a {@link java.net.URI}, even though it holds one: the
 * schema writes it as an untyped, unannotated quoted value ({@code spec: = "https://..."}), and {@code
 * AtomBinder} converts a string into {@code URI} only through the built-in-vocabulary type-ref path
 * ({@code !uri "..."}), never the untyped one this field goes through. {@code pattern} is the regex's
 * own source text ({@link String}), not a compiled {@link java.util.regex.Pattern} -- see {@link
 * TextType#pattern()}.
 *
 * <p>{@code uri_reference => !net.uri_type {}} resolves to exactly {@link #REFERENCE}, and {@code uri =>
 * !uri_reference ^ { allow_relative: false }} to {@link #URI}.
 */
@Typename(name = "net.uri_type")
public record UriType(TypeChain chain,
        String spec, @Field("min_length") Optional<Long> minLength,
                      @Field("max_length") Optional<Long> maxLength,
                      Optional<Long> length, Optional<String> pattern,
                      Optional<List<String>> members, Optional<List<String>> schemes,
                      @Field("allow_relative") boolean allowRelative,
                      @Field("allow_fragment") boolean allowFragment,
                      Normalization normalization) implements Atom, TextFamily {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public UriType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public UriType(String spec, Optional<Long> minLength, Optional<Long> maxLength, Optional<Long> length,
            Optional<String> pattern, Optional<List<String>> members, Optional<List<String>> schemes, boolean allowRelative,
            boolean allowFragment, Normalization normalization) {
        this(TypeChain.EMPTY, spec, minLength, maxLength, length, pattern, members, schemes, allowRelative,
                allowFragment, normalization);
    }

    @Override
    public UriType withChain(TypeChain chain) {
        return new UriType(chain, spec, minLength, maxLength, length, pattern, members, schemes,
                allowRelative, allowFragment, normalization);
    }

    /** RFC 3986, the one {@code spec} every {@code uri_type} carries. */
    public static final String SPEC = "https://www.rfc-editor.org/rfc/rfc3986";

    /** {@code uri_reference => !net.uri_type {}} -- §5.5's {@code !uri_reference}, a URI or a relative reference. */
    public static final UriType REFERENCE = new UriType(SPEC, Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), true, true, Normalization.NONE);

    /** {@code uri => !uri_reference ^ { allow_relative: false }} -- §5.5's {@code !uri}, which has a scheme. */
    public static final UriType URI = new UriType(SPEC, Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, true, Normalization.NONE);

    /**
     * Whether {@code scheme} is one {@link #schemes} admits: compared in {@code net.scheme_name}'s form, the scheme
     * folded as §3.1 compares one, so {@code HTTP} is the element {@code http}.
     */
    public boolean admitsScheme(String scheme) {
        if (schemes.isEmpty()) {
            return true;
        }
        if (scheme == null) {
            return false;
        }
        Normalization form = IdentifierType.SCHEME_NAME.normalization();
        String folded = form.apply(scheme);
        return schemes.get().stream().anyMatch(admitted -> form.apply(admitted).equals(folded));
    }

    /** The {@code text_type} facets this composes, as the {@link TextType} that owns their comparison rules. */
    public TextType textConstraints() {
        return new TextType(minLength, maxLength, length, pattern, members, normalization);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The length facets narrow as {@link TextType}'s own rule says, {@link #length} pinning both ends.
     * {@link #pattern} is undecidable here for the reason {@link TextType#constraintsCheck} gives;
     * {@code spec} is fixed in the schema, so a refinement cannot move it in the first place.
     * {@link #schemes} is a member set and may only shrink, compared as §3.1 compares a scheme;
     * {@link #allowRelative} and {@link #allowFragment} are permissions, withdrawn but never granted back.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof UriType other)) {
            return List.of("refines a uri with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>(textConstraints().constraintsCheck(other.textConstraints()));
        AtomNarrowing.checkSubset(violations, "schemes", schemes.orElse(List.of()),
                other.schemes.orElse(List.of()), String::equalsIgnoreCase);
        AtomNarrowing.checkOnlyWithdraws(violations, "allow_relative", allowRelative, other.allowRelative);
        AtomNarrowing.checkOnlyWithdraws(violations, "allow_fragment", allowFragment, other.allowFragment);
        return List.copyOf(violations);
    }

    /** {@inheritDoc} <p>The length facets this composes, judged by {@link TextType#coherenceCheck} that owns them. */
    @Override
    public List<String> coherenceCheck() {
        return textConstraints().coherenceCheck();
    }
}
