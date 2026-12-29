package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.compiler.stream.ArrayStart;
import io.ltr8.tson.compiler.stream.EmptyBraceEvent;
import io.ltr8.tson.compiler.stream.EventSkip;
import io.ltr8.tson.compiler.ast.TokenValue;
import io.ltr8.tson.compiler.stream.MapStart;
import io.ltr8.tson.compiler.stream.RecordStart;
import io.ltr8.tson.compiler.stream.TokenEvent;
import io.ltr8.tson.compiler.stream.TsonEvent;
import io.ltr8.tson.schema.meta.TypeExpr;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Dispatch-by-{@code !typeName} over a table, built by {@link ChoiceReader}, from every name a tag may carry to the
 * variant it selects. Reads the value's own type-ref (via {@link EventSkip#annotationsAndTypeRef}) and delegates to
 * that variant's own reader, resolved lazily at dispatch time, which is handed the whole data-value, tag included. A
 * variant written in place has no name a tag could give, so it is reached by untagged recovery alone. A variant
 * that is a choice spends the tag ([TSON-SCHEMA] §5.4): the value carries the one tag naming it, and is read there
 * untagged ({@link TsonReadContext#spendTypeRef}).
 *
 * <p><b>Untagged recovery.</b> When {@code untaggedRecovery} is non-empty and the value carries no type-ref,
 * the value is instead recovered structurally: its own §4 base-type class selects the variant (§5.4) -- a scalar
 * token's resolved class, a reference token's string class, and an opening brace or bracket its delimiter's class.
 * The map is built (by {@link ChoiceReader}) only where that's sound -- a disjoint choice whose variants each have a
 * distinct class. When it's empty, an untagged value is the usual error (the tag is required).
 */
final class NamedDispatchReader implements TsonTypeReader<Object> {

    private final String positionName;
    private final String missingTypeRefMessage;
    private final Set<String> candidateNames;
    private final Map<String, TypeExpr> selects;
    private final Set<TypeExpr> spendTag;
    private final Map<String, List<String>> selectsNone;
    private final TsonTypeReaderResolver resolver;
    private final Map<DiscriminationClass, TypeExpr> untaggedRecovery;
    private final Predicate<String> inScope;

    /**
     * Whether a value is handed on beside the variant read it ({@link ValueIdentity.Selected}), for a position
     * judging identity: {@link #identifying}.
     */
    private final boolean identifies;

    /** Each variant's reader as an identity-judging position reads it, built on the first value it reads. */
    private final Map<TypeExpr, TsonTypeReader<?>> identifyingReaders;

    /**
     * @param candidateNames the variants as declared, for a message to list
     * @param selects        every name a tag may carry, to the variant it selects
     * @param spendTag       the variants that are choices, at which the value is read without the tag that named them
     * @param selectsNone    every name IS-A more than one variant and meaning none, to those variants
     * @param inScope        whether a name is one of the enclosing scope, where a tag at a choice is read (§7.9)
     */
    NamedDispatchReader(String positionName, String missingTypeRefMessage, Set<String> candidateNames,
                        Map<String, TypeExpr> selects, Set<TypeExpr> spendTag, Map<String, List<String>> selectsNone,
                        TsonTypeReaderResolver resolver, Map<DiscriminationClass, TypeExpr> untaggedRecovery,
                        Predicate<String> inScope) {
        this(positionName, missingTypeRefMessage, candidateNames, selects, spendTag, selectsNone, resolver,
                untaggedRecovery, inScope, false);
    }

    private NamedDispatchReader(String positionName, String missingTypeRefMessage, Set<String> candidateNames,
                                Map<String, TypeExpr> selects, Set<TypeExpr> spendTag,
                                Map<String, List<String>> selectsNone, TsonTypeReaderResolver resolver,
                                Map<DiscriminationClass, TypeExpr> untaggedRecovery, Predicate<String> inScope,
                                boolean identifies) {
        this.positionName = positionName;
        this.missingTypeRefMessage = missingTypeRefMessage;
        this.candidateNames = candidateNames;
        this.selects = selects;
        this.spendTag = spendTag;
        this.selectsNone = selectsNone;
        this.resolver = resolver;
        this.untaggedRecovery = untaggedRecovery;
        this.inScope = inScope;
        this.identifies = identifies;
        this.identifyingReaders = identifies ? new ConcurrentHashMap<>() : Map.of();
    }

    /**
     * This dispatch at a position judging identity ([TSON-SCHEMA] §7.5): each value beside the variant that read it,
     * whichever name its tag spelled or its class recovered it by, so values of two variants are two values.
     */
    NamedDispatchReader identifying() {
        return new NamedDispatchReader(positionName, missingTypeRefMessage, candidateNames, selects, spendTag,
                selectsNone, resolver, untaggedRecovery, inScope, true);
    }

    private Object read(TypeExpr variant, TsonReadContext ctx) {
        TsonTypeReader<?> reader = resolver.resolve(variant);
        if (!identifies) {
            return reader.read(ctx);
        }
        Object value = identifyingReaders.computeIfAbsent(variant, ignored -> AtomTypeReader.identifying(reader))
                .read(ctx);
        return value == null ? null : new ValueIdentity.Selected(value, variant, AtomTypeReader.atomAt(reader));
    }

    /** Whether an untagged value of {@code valueClass} is recovered to a variant rather than refused. */
    boolean recovers(DiscriminationClass valueClass) {
        return untaggedRecovery.containsKey(valueClass);
    }

    /** The variant an untagged value of {@code valueClass} is recovered to, or {@code null} where none is. */
    TypeExpr recoveredTo(DiscriminationClass valueClass) {
        return untaggedRecovery.get(valueClass);
    }

    /** The choice, as a message names it. */
    String positionName() {
        return positionName;
    }

    /** The declared variants a value can reach: each named one, and one written in place where its class does. */
    List<TypeExpr> variants() {
        List<TypeExpr> variants = new ArrayList<>();
        for (String written : candidateNames) {
            TypeExpr named = selects.get(written);
            if (named != null) {
                variants.add(named);
            } else {
                untaggedRecovery.values().stream().filter(inPlace -> inPlace.text().equals(written)).findFirst()
                        .ifPresent(variants::add);
            }
        }
        return variants;
    }

    /**
     * This dispatch with an untagged value of each class in {@code readers} read by that reader rather than by its
     * variant's own: how a bound slot reads a type slot's choice ({@link BindTargets}) -- a name through the reader a
     * {@code TypeRef} component gets, which keeps the annotations written on the name, and a type written in place
     * through one that keeps the constructor its body is tagged with.
     */
    Recovering recoveringWith(Map<DiscriminationClass, TsonTypeReader<?>> readers) {
        return new Recovering(this, Map.copyOf(readers));
    }

    /** {@link #recoveringWith}'s dispatch: an untagged value of a class it holds to its reader, else as is. */
    record Recovering(NamedDispatchReader dispatch, Map<DiscriminationClass, TsonTypeReader<?>> readers)
            implements TsonTypeReader<Object> {

        @Override
        public Object read(TsonReadContext ctx) {
            TsonEvent ahead = EventSkip.aheadOfValue(ctx);
            DiscriminationClass valueClass = ahead instanceof io.ltr8.tson.compiler.stream.TypeRef ? null
                    : classOf(ahead);
            TsonTypeReader<?> reader = valueClass == null ? null : readers.get(valueClass);
            return reader != null ? reader.read(ctx) : dispatch.read(ctx);
        }
    }

    @Override
    public Object read(TsonReadContext ctx) {
        Optional<String> typeRef = EventSkip.typeRefAhead(ctx);
        if (typeRef.isPresent()) {
            String ref = typeRef.get();
            TypeExpr variant = selects.get(ref);
            if (variant != null) {
                if (spendTag.contains(variant)) {
                    TsonReadContext.spendTypeRef(ctx);
                }
                return read(variant, ctx);
            }
            List<String> among = selectsNone.get(ref);
            if (among != null) {
                ctx.report(Diagnostic.Code.TYPE_MISMATCH, "'" + ref + "' is a subtype of more than one variant of '"
                                + positionName + "' -- " + among + " -- and names none of them, so it selects none "
                                + "(§5.4)", "one of " + among, ref);
            } else if (inScope.test(ref)) {
                ctx.report(Diagnostic.Code.TYPE_MISMATCH, "'" + ref + "' is not a declared variant of '"
                                + positionName + "' -- expected one of " + candidateNames
                                + ", or a type that IS-A exactly one",
                        "one of " + candidateNames + ", or a type that IS-A exactly one", ref);
            } else {
                ctx.report(Diagnostic.Code.UNKNOWN_TYPE_REF, "'" + ref + "' names no type of the scope holding '"
                                + positionName + "', where its tag is read -- expected one of " + candidateNames
                                + ", or a type that IS-A exactly one ([TSON-SCHEMA] §5.4, §7.9)",
                        "one of " + candidateNames + ", or a type that IS-A exactly one", ref);
            }
            EventSkip.dataValue(ctx); // framing included: nothing consumed it, this value being unreadable
            return null;
        }
        if (!untaggedRecovery.isEmpty()) {
            return recoverUntagged(ctx);
        }
        ctx.report(Diagnostic.Code.TYPE_MISMATCH,
                "'" + positionName + "' " + missingTypeRefMessage + ": " + candidateNames,
                "one of " + candidateNames, "no type annotation");
        EventSkip.dataValue(ctx); // framing included: nothing consumed it, this value being unreadable
        return null;
    }

    /**
     * The class of the untagged value an event opens: a scalar token's §4 base-type class, a brace's or a bracket's;
     * {@code null} for anything else.
     */
    private static DiscriminationClass classOf(TsonEvent event) {
        return switch (event) {
            case TokenEvent token -> DiscriminationClass.ofToken(new TokenValue(token.text(), token.form()));
            case RecordStart ignored -> DiscriminationClass.BRACE;
            case MapStart ignored -> DiscriminationClass.BRACE;
            case EmptyBraceEvent ignored -> DiscriminationClass.BRACE;
            case ArrayStart ignored -> DiscriminationClass.BRACKET;
            case null, default -> null;
        };
    }

    /** Recovers an untagged value to the variant of its own §4 base-type class (see the class Javadoc). */
    private Object recoverUntagged(TsonReadContext ctx) {
        // Past the annotations, which are still unread: they belong to the value, and the variant's own
        // reader takes the whole data-value from the cursor as it stands.
        TsonEvent event = EventSkip.aheadOfValue(ctx);
        DiscriminationClass valueClass = classOf(event);
        TypeExpr variant = valueClass == null ? null : untaggedRecovery.get(valueClass);
        if (variant != null) {
            return read(variant, ctx);
        }
        ctx.report(Diagnostic.Code.TYPE_MISMATCH,
                "'" + positionName + "' has no variant matching this untagged value -- expected a value of one "
                        + "of " + candidateNames + ", or an explicit type annotation",
                "one of " + candidateNames, String.valueOf(event));
        EventSkip.dataValue(ctx); // framing included: nothing consumed it, this value being unreadable
        return null;
    }
}
