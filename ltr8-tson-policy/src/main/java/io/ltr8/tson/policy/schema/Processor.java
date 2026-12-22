package io.ltr8.tson.policy.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.identifier.UnicodeVersion;

import java.util.Arrays;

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

    /**
     * The policy this states: judged by the Unicode version it names, or by {@link Unicode#runtime()} where it names
     * none, with each limit as {@link Limits#toPolicy()} holds it.
     *
     * @throws IllegalArgumentException if it names a Unicode version this processor carries no tables for, a script
     *                                  that is none, or a limit below 1
     */
    public ProcessorPolicy toPolicy() {
        ProcessorPolicy policy = ProcessorPolicy.of(identifierPolicy.toPolicy(), tokenPolicy.toPolicy(),
                limits.toPolicy());
        return unicodeDataVersion == null ? policy : policy.withUnicode(Unicode.ofVersion(version()));
    }

    private UnicodeVersion version() {
        return Arrays.stream(UnicodeVersion.values()).filter(version -> version.toString().equals(unicodeDataVersion))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("unicode_data_version is '"
                        + unicodeDataVersion + "', and this processor carries the tables of Unicode "
                        + Arrays.toString(UnicodeVersion.values()) + " only"));
    }
}
