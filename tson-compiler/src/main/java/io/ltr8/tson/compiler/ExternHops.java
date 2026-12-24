package io.ltr8.tson.compiler;

import io.ltr8.tson.compiler.reader.DiscriminationClass;
import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.schema.ExternTarget;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.meta.Top;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * One namespace's judgements through its externs ([TSON-SCHEMA] §5.13, §8.3): an extern is another name for the
 * foreign entry it lands on, so every question asked of it is asked of that entry, in the namespace that holds it, and
 * every comparison is by identity -- the declaring schema and the path -- never by spelling, the two namespaces
 * spelling their names independently. Each extern's landing is found once, as the namespace links; what a read needs
 * of it is {@link #identities}, which holds no schema.
 */
final class ExternHops {

    private final Function<String, Top> entries;
    /** Each extern of the namespace that lands, by its name. */
    private final Map<String, ExternTarget.Landing> landings;
    private final ExternIdentities identities;
    private final CompiledAtoms atoms;
    private final boolean any;

    /** The namespace {@code entries}, whose externs' schemas are found in {@code registry}, the one it is linked in. */
    ExternHops(Map<String, Top> entries, Function<String, String> originOf, TsonSchemaRegistry registry) {
        this.entries = entries::get;
        Map<String, ExternTarget.Landing> landings = new HashMap<>();
        entries.forEach((name, value) -> {
            if (value instanceof Extern extern) {
                ExternTarget.of(extern, registry).flatMap(ExternTarget::landing)
                        .ifPresent(end -> landings.put(name, end));
            }
        });
        this.landings = landings;
        this.identities = new ExternIdentities(entries, originOf, landings);
        this.atoms = new CompiledAtoms(registry.atoms());
        this.any = entries.values().stream().anyMatch(Extern.class::isInstance);
    }

    /** Whether the namespace holds an extern at all: every answer below is the plain one where it holds none. */
    boolean any() {
        return any;
    }

    /**
     * The atoms of the registry the namespace is linked in, which every value it writes is read with, each compiled
     * once for the link.
     */
    CompiledAtoms atoms() {
        return atoms;
    }

    /** {@link #identity} and {@link #membership}, holding no schema: what a value's name is judged through. */
    ExternIdentities identities() {
        return identities;
    }

    /**
     * The foreign entry {@code name} lands on past its alias hops, or empty where it names no extern, or one landing
     * nowhere ({@link ExternTarget#landing}).
     */
    Optional<ExternTarget.Landing> landing(String name) {
        return Optional.ofNullable(landings.get(AliasChain.terminal(name, entries)));
    }

    String identity(String name) {
        return identities.identity(name);
    }

    Optional<Boolean> membership(String name, String of) {
        return identities.membership(name, of);
    }

    /**
     * The discrimination class of what {@code name} lands on, classified in the namespace holding it; empty in the
     * outer optional where {@code name} lands through no extern.
     */
    Optional<Optional<DiscriminationClass>> discrimination(String name) {
        return landing(name).map(end -> DiscriminationClass.of(end.in().compiledAtoms(), end.name(),
                end.in().entries()::get));
    }
}
