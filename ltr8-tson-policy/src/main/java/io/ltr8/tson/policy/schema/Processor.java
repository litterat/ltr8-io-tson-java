package io.ltr8.tson.policy.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.base.policy.ProcessorPolicy;

/**
 * policy.tn's {@code policy.processor}: the policy a processor judges a document under ([TSON-DATA] §8.2, §9.1), as a
 * document states it. A deployment's own policy document leaves {@code unicodeDataVersion} out, {@code null} here;
 * a processor stating the policy it applies gives it.
 */
@Typename(name = "policy.processor")
public record Processor(@Field("identifier_policy") IdentifierPolicy identifierPolicy,
                        @Field("token_policy") TokenPolicy tokenPolicy,
                        @Field("unicode_data_version") String unicodeDataVersion,
                        Limits limits) {

    /** The policy {@code policy} applies, its data version included. */
    public static Processor from(ProcessorPolicy policy) {
        return new Processor(IdentifierPolicy.from(policy.identifierPolicy()), TokenPolicy.from(policy.tokenPolicy()),
                policy.unicodeDataVersion(), Limits.from(policy.limits()));
    }
}
