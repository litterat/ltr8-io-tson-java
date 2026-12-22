package io.ltr8.tson.policy.schema;

import io.ltr8.bind.annotation.Typename;
import io.ltr8.unicode.identifier.RestrictionLevel;

import java.util.List;

/**
 * policy.tn's {@code policy.token_policy} ([TSON-DATA] §8.2): the UTS #39 §5.2 restriction level over each whole
 * token, and the script combinations admitted over it, each script by its UAX #24 alias.
 */
@Typename(name = "policy.token_policy")
public record TokenPolicy(RestrictionLevel level, List<List<String>> permitting) {

    public static TokenPolicy from(io.ltr8.tson.base.policy.TokenPolicy policy) {
        return new TokenPolicy(policy.level(), Scripts.names(policy.permittedScripts()));
    }

    /**
     * The policy this states, under {@link io.ltr8.unicode.identifier.Unicode#runtime()}.
     *
     * @throws IllegalArgumentException if a combination names no script
     */
    public io.ltr8.tson.base.policy.TokenPolicy toPolicy() {
        io.ltr8.tson.base.policy.TokenPolicy policy = io.ltr8.tson.base.policy.TokenPolicy.of(level);
        for (List<String> combination : permitting) {
            policy = policy.permitting(Scripts.combination("token_policy.permitting", combination));
        }
        return policy;
    }
}
