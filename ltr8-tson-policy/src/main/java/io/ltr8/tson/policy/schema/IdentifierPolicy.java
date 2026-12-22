package io.ltr8.tson.policy.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.unicode.identifier.RestrictionLevel;

import java.util.List;

/**
 * policy.tn's {@code policy.identifier_policy} ([TSON-DATA] §8.2): the UTS #39 §5.2 restriction level, whether it
 * applies to each segment of a name rather than to the whole of it, whether no two names in one scope may share a
 * skeleton, and the script combinations admitted over the level, each script by its UAX #24 alias.
 */
@Typename(name = "policy.identifier_policy")
public record IdentifierPolicy(RestrictionLevel level, @Field("per_segment") boolean perSegment,
                               @Field("skeleton_distinctness") boolean skeletonDistinctness,
                               List<List<String>> permitting) {

    public static IdentifierPolicy from(io.ltr8.tson.base.policy.IdentifierPolicy policy) {
        return new IdentifierPolicy(policy.level(), policy.isPerSegment(), policy.appliesSkeletonDistinctness(),
                Scripts.names(policy.permittedScripts()));
    }

    /**
     * The policy this states, under {@link io.ltr8.unicode.identifier.Unicode#runtime()}.
     *
     * @throws IllegalArgumentException if a combination names no script
     */
    public io.ltr8.tson.base.policy.IdentifierPolicy toPolicy() {
        io.ltr8.tson.base.policy.IdentifierPolicy policy =
                io.ltr8.tson.base.policy.IdentifierPolicy.of(level).withSkeletonDistinctness(skeletonDistinctness);
        if (perSegment) {
            policy = policy.perSegment();
        }
        for (List<String> combination : permitting) {
            policy = policy.permitting(Scripts.combination("identifier_policy.permitting", combination));
        }
        return policy;
    }
}
