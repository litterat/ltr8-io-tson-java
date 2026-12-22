package io.ltr8.tson.policy.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.base.policy.LimitsPolicy;

/**
 * policy.tn's {@code policy.limits} ([TSON-DATA] §9.1, [TSON-SCHEMA] §11.5), field for field. Each is a {@code long},
 * as {@code policy.limit}, an {@code int64}, is: a document states whatever limit its writer ran under, which need not
 * be one {@link LimitsPolicy} could hold.
 */
@Typename(name = "policy.limits")
public record Limits(@Field("max_depth") long maxDepth,
                     @Field("max_token_length") long maxTokenLength,
                     @Field("max_text_length") long maxTextLength,
                     @Field("max_numeric_literal_length") long maxNumericLiteralLength,
                     @Field("max_binary_size") long maxBinarySize,
                     @Field("max_document_size") long maxDocumentSize,
                     @Field("max_elements") long maxElements,
                     @Field("max_entries") long maxEntries,
                     @Field("max_fields") long maxFields,
                     @Field("max_annotations") long maxAnnotations,
                     @Field("max_values") long maxValues,
                     @Field("max_import_closure") long maxImportClosure,
                     @Field("max_schema_entries") long maxSchemaEntries,
                     @Field("max_alias_chain") long maxAliasChain,
                     @Field("max_supertype_chain") long maxSupertypeChain,
                     @Field("max_wait_depth") long maxWaitDepth) {

    public static Limits from(LimitsPolicy limits) {
        return new Limits(limits.maxDepth(), limits.maxTokenLength(), limits.maxTextLength(),
                limits.maxNumericLiteralLength(), limits.maxBinarySize(), limits.maxDocumentSize(),
                limits.maxElements(), limits.maxEntries(), limits.maxFields(), limits.maxAnnotations(),
                limits.maxValues(), limits.maxImportClosure(), limits.maxSchemaEntries(), limits.maxAliasChain(),
                limits.maxSupertypeChain(), limits.maxWaitDepth());
    }

    /**
     * The limits this states, each above what {@link LimitsPolicy} holds capped at the most it does: a count or a
     * depth at {@link Integer#MAX_VALUE}, the numeric literal length at {@link
     * LimitsPolicy#MOST_NUMERIC_LITERAL_LENGTH} and the binary size at {@link LimitsPolicy#MOST_BINARY_SIZE}. A
     * processor holds no limit past what it can count, and refusing one would refuse policy.tn's own default
     * numeric literal length, which is past the ceiling.
     *
     * @throws IllegalArgumentException if a limit is below 1, as {@link LimitsPolicy} refuses one
     */
    public LimitsPolicy toPolicy() {
        return new LimitsPolicy(count(maxDepth), maxTokenLength, maxTextLength,
                capped(maxNumericLiteralLength, LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH),
                Math.min(maxBinarySize, LimitsPolicy.MOST_BINARY_SIZE), maxDocumentSize, count(maxElements),
                count(maxEntries), count(maxFields), count(maxAnnotations), count(maxValues), count(maxImportClosure),
                count(maxSchemaEntries), count(maxAliasChain), count(maxSupertypeChain), count(maxWaitDepth));
    }

    private static int count(long limit) {
        return capped(limit, Integer.MAX_VALUE);
    }

    /** Clamped below as well, so a limit under {@code int}'s range stays below 1 rather than wrapping into it. */
    private static int capped(long limit, int most) {
        return Math.clamp(limit, Integer.MIN_VALUE, most);
    }
}
