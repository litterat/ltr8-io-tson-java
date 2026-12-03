package io.ltr8.tson.compiler;

import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.schema.EntryFacts;
import io.ltr8.tson.schema.ExternTarget;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.ParametricEntry;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.schema.meta.ValueEntry;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * What one namespace's externs land on, by identity ([TSON-SCHEMA] §5.13, §8.3): for each extern that lands, the
 * declaring schema and path of the entry at the end of its hops, and the constructors whose references admit it.
 *
 * <p>Taken from the foreign schemas once, as the namespace links ({@link ExternHops}), and holding no schema and no
 * registry. A name a data document writes under a reference is judged through this ({@link ValuesByName}), held in
 * the schema's entries: so a read looks nothing up through an extern, and nothing a schema holds reaches a registry.
 */
final class ExternIdentities {

    private final Function<String, Top> entries;
    private final Function<String, String> originOf;
    /** Each extern that lands, by its name: the identity of the entry it lands on. */
    private final Map<String, String> landings;
    /**
     * Each extern that lands, by its name: the identities of the constructors whose references admit it, none where no
     * reference admits it.
     */
    private final Map<String, Set<String>> admittedBy;

    /**
     * The namespace {@code entries}, each of whose names was declared where {@code originOf} says, whose externs
     * that land do so as {@code landed} holds, by name.
     */
    ExternIdentities(Map<String, Top> entries, Function<String, String> originOf,
                     Map<String, ExternTarget.Landing> landed) {
        this.entries = entries::get;
        this.originOf = originOf;
        Map<String, String> landings = new HashMap<>();
        Map<String, Set<String>> admittedBy = new HashMap<>();
        landed.forEach((name, end) -> {
            landings.put(name, end.declaringSchema() + "#" + end.name());
            admittedBy.put(name, admittedBy(end));
        });
        this.landings = Map.copyOf(landings);
        this.admittedBy = Map.copyOf(admittedBy);
    }

    /**
     * The identity of the type {@code name} denotes: the schema declaring the entry at the end of its hops, alias and
     * extern alike, and its path there.
     */
    String identity(String name) {
        String terminal = AliasChain.terminal(name, entries);
        String landed = landings.get(terminal);
        return landed != null ? landed : originOf.apply(terminal) + "#" + terminal;
    }

    /**
     * Whether {@code name}, landing through an extern, is a member of the reference over the constructor {@code of}
     * named in this namespace: the foreign entry's constructor, or one on that constructor's chain, is {@code of} by
     * identity ([TSON-SCHEMA] §4.2). Empty where {@code name} lands through no extern, the plain walk answering.
     */
    Optional<Boolean> membership(String name, String of) {
        Set<String> constructors = admittedBy.get(AliasChain.terminal(name, entries));
        return constructors == null ? Optional.empty() : Optional.of(constructors.contains(identity(of)));
    }

    /** The constructors, by identity, whose references admit the entry {@code end}: its head and the head's chain. */
    private Set<String> admittedBy(ExternTarget.Landing end) {
        Top definition = end.definition();
        if (ParametricEntry.isParametric(definition) || definition instanceof ValueEntry
                || definition instanceof IncompleteEntry) {
            return Set.of();
        }
        TsonSchema in = end.in();
        Function<String, Top> there = in.entries()::get;
        String head = AliasChain.terminal(in.factsOf(end.name()).constructor()
                .orElseGet(() -> EntryFacts.constructorOf(definition)), there);
        Top headDefinition = there.apply(head);
        Function<String, String> declaredBy = in::originOf;
        if (headDefinition == null && TsonBundledSchemas.isKernel(originOf.apply(head))) {
            // A schema whose closure holds no kernel writes the processor's own kernel's forms (§3.3.1), which
            // this namespace holds.
            headDefinition = entries.apply(head);
            declaredBy = originOf;
        }
        if (headDefinition != null && !TypeChain.isConstructor(head, headDefinition,
                entry -> TsonBundledSchemas.isKernel(in.originOf(entry))
                        || TsonBundledSchemas.isKernel(originOf.apply(entry)))) {
            return Set.of();
        }
        Set<String> constructors = new LinkedHashSet<>();
        constructors.add(declaredBy.apply(head) + "#" + head);
        if (headDefinition != null) {
            for (String supertype : TypeChain.supertypesOf(headDefinition)) {
                constructors.add(declaredBy.apply(supertype) + "#" + supertype);
            }
        }
        return Set.copyOf(constructors);
    }
}
