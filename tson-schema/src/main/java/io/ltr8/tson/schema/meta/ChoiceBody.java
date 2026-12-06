package io.ltr8.tson.schema.meta;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;

import java.util.List;
import java.util.Optional;

/**
 * The kernel's {@code choice} constructor's own vocabulary, resolved (Part 2 §4.1, §5.4,
 * §8.1): {@code variants: [meta.type_expr]} -- a sum body backing every declared choice type
 * (`contact_method => (email | phone | address)` and similar).
 */
@Typename(name = "meta.choice")
public record ChoiceBody(TypeChain chain,
        List<TypeExpr> variants, Optional<Boolean> disjoint) implements Sum {

    @Record
    public ChoiceBody {
        chain = TypeChain.orEmpty(chain);
        variants = List.copyOf(variants);
        disjoint = disjoint == null ? Optional.empty() : disjoint;
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public ChoiceBody(List<? extends TypeExpr> variants, Optional<Boolean> disjoint) {
        this(TypeChain.EMPTY, List.<TypeExpr>copyOf(variants), disjoint);
    }

    @Override
    public ChoiceBody withChain(TypeChain chain) {
        return new ChoiceBody(chain, variants, disjoint);
    }

    /** A choice as an author declares it -- the resolver derives {@link #disjoint} at link time. */
    public ChoiceBody(List<? extends TypeExpr> variants) {
        this(variants, Optional.empty());
    }
}
