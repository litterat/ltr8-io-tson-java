package io.ltr8.tson.base;

import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.base.policy.*;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.unicode.identifier.RestrictionLevel;
import java.util.Objects;

/**
 * What a deployment states about reading TSON, as one immutable value -- and <b>the same value whichever
 * encoding reads it</b>.
 *
 * <p>Three questions, each answered by a value of its own:
 *
 * <ul>
 *   <li>{@link #withProcessorPolicy} -- what this processor will <b>admit and spend</b>: [TSON-DATA] §8.2's
 *       two Unicode surfaces and §9.1's resource bounds. A denial rule over documents, meaningful with no
 *       schema and no Java class in hand.</li>
 *   <li>{@link #withSchemaAccess} -- where it may <b>obtain a schema</b>, and under what constraints. Deny
 *       by default: nothing beyond the libraries a processor is built over is fetchable until this says so.</li>
 *   <li>{@link #withDataBindContext} -- which <b>Java classes</b> the schema's types bind to.</li>
 * </ul>
 *
 * <p><b>One binding serves schemas and data.</b> The context binds a data document's values ({@code order} ->
 * {@code Order}) and a schema's value entries ({@code create_order => !operation { ... }}, {@code operation} ->
 * {@code Operation}) alike: within one closure a name means one thing, so one binder is coherent. The kernel's own
 * vocabulary ({@code meta.record}, {@code numeric.integer_type}, ...) always binds to the schema model, composed
 * under the context's binder by {@code Tson.Builder}, so a consumer's binder cannot rebind it.
 *
 * <p><b>It lives here, and construction does not.</b> A configuration is a value: it names what a
 * deployment chose and knows nothing about how a processor is assembled from it. Building one names the
 * compiler's own registry and so belongs with the engine -- {@code Tson.builder()} -- which is what lets
 * this be shared rather than duplicated per encoding. Every setting returns a new instance, so a
 * configuration may be handed out, kept, and derived from without the holder losing what they stated.
 *
 * <p><b>What is deliberately not here</b> is anything a reader can decide for itself. Which schema a read
 * validates against, where its diagnostics go, whether an undeclared field is discarded -- all of those are
 * per-reader derivations, because two endpoints of one application legitimately differ on them.
 */
public final class ProcessorConfig {

    private final DataBindContext dataBindContext;
    private final SchemaAccess schemaAccess;
    private final ProcessorPolicy policy;

    ProcessorConfig(DataBindContext dataBindContext, SchemaAccess schemaAccess, ProcessorPolicy policy) {
        this.dataBindContext = dataBindContext;
        this.schemaAccess = schemaAccess;
        this.policy = policy;
    }

    public static ProcessorConfig defaults() {
        return new ProcessorConfig(DataBindContext.builder().build(), SchemaAccess.registeredOnly(),
                ProcessorPolicy.defaults());
    }

    public SchemaAccess schemaAccess() {
        return schemaAccess;
    }

    public DataBindContext dataBindContext() {
        return dataBindContext;
    }

    public ProcessorPolicy processorPolicy() {
        return policy;
    }

    /**
     * Where this deployment may obtain a schema beyond the libraries its processor is built over, and under what
     * constraints -- the {@link SchemaSource} and the {@link FetchPolicy} governing it, as one value.
     * Defaults to {@link SchemaAccess#registeredOnly()}: nothing beyond those libraries is fetchable.
     *
     * <p><b>The vocabulary for stating one lives on {@link SchemaAccess} and not here</b>, so there is one
     * place to learn it and one place it can drift: {@link SchemaAccess#httpSchemas} and
     * {@link SchemaAccess#fileSchemas} are the one-call forms of the two sources this library ships,
     * {@link SchemaAccess#of} wraps a source of your own, and {@link SchemaAccess#builder()} is the general
     * form -- a {@link FetchPolicy}, a mirror, a host mapped elsewhere. A second copy of those four on this
     * class would be a second surface to keep in step, and the mutual-exclusion rules among them would have
     * to be stated twice.
     *
     * <pre>{@code
     * ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.fileSchemas("schemas.example.com", dir));
     * }</pre>
     *
     * <p>It is the schema half of what a deployment constrains, {@link #withProcessorPolicy} being the reading
     * half. Two values because they are consumed by different subsystems: a reader applies one and fetches
     * nothing, the loader applies the other and reads no documents.
     */
    public ProcessorConfig withSchemaAccess(SchemaAccess schemaAccess) {
        return new ProcessorConfig(this.dataBindContext, Objects.requireNonNull(schemaAccess, "schemaAccess"), this.policy);
    }

    /**
     * The {@link DataBindContext} a processor built from this configuration binds its object readers and
     * writers against -- defaults to a context with nothing registered. A consumer registers none of the host classes
     * the libraries read to ({@code UUID}, {@code Inet4Address}, ...): the front door or facade built over a context
     * registers each that the context does not.
     *
     * <p><b>The vocabulary for building one is {@code ltr8-bind}'s, not this class's</b>, so there is one
     * place to learn it and one place it can drift:
     *
     * <pre>{@code
     * DataBindContext.builder()
     *         .nameBinder(DataNameBinder.ofMap(Map.of("order", Order.class)))
     *         .build()
     * }</pre>
     *
     * <p><b>A context's configuration is fixed once it is built</b>, so a context handed here cannot acquire
     * a binding later: {@code registerAtom} is {@link DataBindContext.Builder}'s and closes at
     * {@code build()}. What stays concurrent is the descriptor cache, where two threads resolving one class
     * both do the work and one answer wins -- duplicated work on a race, never duplicated state.
     *
     * <p><b>The same binding resolves schemas.</b> A schema's value entries bind through it, and a value entry
     * whose type it binds no class for is held as a tree, which loads and validates but is refused by a schema
     * obtained to bind. {@code Tson.of} composes the kernel's own vocabulary under this context's binder, asked
     * first, so {@code record}, {@code enum} and the rest bind to the schema model whatever this binder says.
     */
    public ProcessorConfig withDataBindContext(DataBindContext dataBindContext) {
        return new ProcessorConfig(Objects.requireNonNull(dataBindContext, "dataBindContext"), this.schemaAccess,
                this.policy);
    }

    /**
     * Everything about a read that is in neither the document nor the schema -- the two [TSON-DATA] §8.2
     * Unicode surfaces and §9.1's resource bounds -- as the one value a deployment states. Defaults to
     * {@link ProcessorPolicy#defaults()}.
     *
     * <p><b>This is the setter to reach for, and the three below are its components.</b> A deployment's
     * constraints are one decision made in one place -- typically a platform library handing an application
     * a policy it does not assemble itself -- so the primary form takes the whole value and
     * {@link #withIdentifierPolicy}/{@link #withTokenPolicy}/{@link #withLimits} fold into it. That is also what lets
     * one policy configure both encodings: {@code Json.withProcessorPolicy} takes this same value, and a
     * deployment that states its constraints twice has two places to get them wrong.
     *
     * <p>Reported back by {@code Tson.processorPolicy()}, by each reader, and by {@code tson policy}.
     *
     * <p><b>In code on purpose.</b> A security policy read from the environment is ambient authority: a CI
     * config, a container image or a dependency calling {@code setenv} would change it with no diff and
     * nothing in review, it would be invisible at the call site, and it would be process-global, so a
     * library embedding this one could not hold its own. A method call is greppable, diffable and scoped to
     * the instance that holds it.
     */
    public ProcessorConfig withProcessorPolicy(ProcessorPolicy policy) {
        return new ProcessorConfig(this.dataBindContext, this.schemaAccess, Objects.requireNonNull(policy, "policy"));
    }

    /**
     * [TSON-DATA] §8.2's three name-hygiene mechanisms over every name -- type names, field names, parameter
     * names, enum members, type-refs and annotation names, and every value whose type is an identifier family
     * -- and over the scopes those names form ([TSON-SCHEMA] §11.4, and the keys of an identifier-keyed map).
     *
     * <p>The default is {@link IdentifierPolicy#defaults()}: all three mechanisms, with {@link
     * TokenPolicy#highlyRestrictive()} over a whole name -- the strictest of UTS #39 §5.2's practically
     * deployable levels, and one it <em>names</em>, so the default is a position two implementations agree on
     * without reading this project's documents. It refuses a name that mixes scripts, which is how a homograph
     * reads as another name.
     *
     * <p><b>Reach for the unit before the level.</b> The default rejects ordinary compounds —
     * {@code id_}<i>пользователя</i>, {@code url_}<i>адрес</i>, {@code alpha_α} — because a Latin
     * abbreviation beside a word in another script is how identifiers are written outside English. {@link
     * IdentifierPolicy#perSegment()} applies the same level to each segment of a name, which admits all of
     * those and still refuses every within-word homograph, because a homograph has to sit inside a word to read
     * as that word. That is a narrower rule, not a weaker posture, and it is the relaxation to try first.
     * Narrower still is {@code permitting(LATIN, CYRILLIC)} on the level, for a deployment that knows exactly
     * which combination it means.
     *
     * <p>The two ways of switching the level off are deliberately distinct: {@link
     * TokenPolicy#scriptsUnchecked()} drops the script rule and keeps the identifier profile, while {@link
     * TokenPolicy#unrestricted()} drops that too — §5.2's own level 6, which takes {@code Identifier_Status}
     * with it and which §5.2 describes as a diagnostic tool. Neither touches skeleton distinctness, which is
     * {@link IdentifierPolicy#withSkeletonDistinctness}'s.
     *
     * <p>One component of {@link #withProcessorPolicy}, which is where a deployment stating all three at once
     * says so.
     */
    public ProcessorConfig withIdentifierPolicy(IdentifierPolicy identifierPolicy) {
        return new ProcessorConfig(this.dataBindContext, this.schemaAccess,
                policy.withIdentifierPolicy(Objects.requireNonNull(identifierPolicy, "identifierPolicy")));
    }

    /**
     * UTS #39 §5.2 over <b>every token a read pulls off the stream</b>, values included
     * ([TSON-DATA] §8.2's "Values") -- {@link #withIdentifierPolicy}'s peer on the other surface.
     * Defaults to {@link TokenPolicy#unrestricted()}, which checks nothing.
     *
     * <p><b>The default is the opposite of the identifier default, for the same reason in each case.</b> A
     * declared name is an interface and a homograph in one is an attack, so names default to Highly
     * Restrictive. A value is data, and data may legitimately be anything -- a Greek quotation, a Cyrillic
     * display name -- so imposing a script rule on it would break ordinary documents to no end. Nothing is
     * checked here until a deployment says otherwise, and at the default no scan runs at all.
     *
     * <p><b>Raise it when values are more than payload:</b> a service that renders what it reads into a UI,
     * or matches it against a blocklist or an allowlist, faces on values exactly the spoofing surface
     * [TSON-DATA] §9.4 raises for names, and nothing in the series speaks to it.
     *
     * <p><b>A name is a token, so this also constrains names, and that is deliberate.</b> The check runs
     * before anything knows which tokens are names, so a token policy stricter than the identifier policy
     * subsumes it -- {@code tokenPolicy(asciiOnly())} has made this instance's identifiers ASCII-only too,
     * whatever {@link #withIdentifierPolicy} says. The setter is named for the surface it acts on rather than
     * for the values it mostly affects, so that consequence is visible where it is configured.
     *
     * <p>The restriction level is the only rule available here, where for names it was the second
     * choice. Skeleton distinctness is a <em>relation</em> and needs a set to hold over; values have none --
     * two values in one array need not be distinguishable, and two values in different documents cannot be
     * compared at all. The per-string rule is what remains, which is the same reason it is right for a
     * browser judging a domain name.
     *
     * <p>{@link RestrictionLevel#MINIMALLY_RESTRICTIVE} and {@link RestrictionLevel#UNRESTRICTED}
     * collapse here: §5.2 says so directly, a token that is not a name having no identifier profile to drop.
     *
     * <p>A level over the whole token, never per segment: {@code _} and {@code -} are word separators by
     * convention in a name and ordinary characters in a value, so segmenting one would admit UTS #39's own
     * {@code Toys-Я-Us}, the spoof a strict token policy exists to refuse. A {@link TokenPolicy} has no unit
     * to state.
     *
     * <p>One component of {@link #withProcessorPolicy}, which is where a deployment stating all three at once
     * says so.
     */
    public ProcessorConfig withTokenPolicy(TokenPolicy tokenPolicy) {
        return new ProcessorConfig(this.dataBindContext, this.schemaAccess,
                policy.withTokenPolicy(Objects.requireNonNull(tokenPolicy, "tokenPolicy")));
    }

    /**
     * The [TSON-DATA] §9.1 resource limits every read off this instance applies -- {@link
     * LimitsPolicy#defaults()} unless this says otherwise.
     *
     * <p><b>In code, for {@link #withProcessorPolicy}'s reason.</b> §9.1 requires the bounds be configurable;
     * taking them from the ambient environment instead would let a deployment's behaviour change without any
     * statement of it in the deployment, which is the property that makes a refusal explainable. A caller
     * that raises the depth is choosing to spend more Java stack on one document, and {@link
     * LimitsPolicy#withMaxDepth} says what the ceiling on that choice actually is.
     *
     * <p>One component of {@link #withProcessorPolicy}, which is where a deployment stating all three at once
     * says so.
     *
     * <p>Reported back by {@code Tson.limitsPolicy()} and by each reader
     * ({@code TsonTreeReader.limitsPolicy()}), which is where a derived reader's own {@code withLimits}
     * shows.
     */
    public ProcessorConfig withLimits(LimitsPolicy limits) {
        return new ProcessorConfig(this.dataBindContext, this.schemaAccess,
                policy.withLimits(Objects.requireNonNull(limits, "limits")));
    }

}
