/**
 * The {@code policy} namespace's records: {@link io.ltr8.tson.policy.schema.Processor}, {@link
 * io.ltr8.tson.policy.schema.IdentifierPolicy}, {@link io.ltr8.tson.policy.schema.TokenPolicy} and {@link
 * io.ltr8.tson.policy.schema.Limits}, each a policy as a document states it, built from the policy a processor
 * applies ({@link io.ltr8.tson.base.policy.ProcessorPolicy}) by {@code from} and converted to it by {@code
 * toPolicy()}.
 *
 * <p>A record here is bound by the name it declares, its entry's path ({@code policy.token_policy} for {@code
 * TokenPolicy}), as the library states it.
 */
package io.ltr8.tson.policy.schema;
