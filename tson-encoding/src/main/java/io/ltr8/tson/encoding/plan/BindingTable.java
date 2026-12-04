package io.ltr8.tson.encoding.plan;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.encoding.TsonTypeBinding;
import io.ltr8.tson.schema.EntryKey;
import io.ltr8.tson.schema.ExternTarget;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeExpr;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Which host class each entry of a linked schema binds to under one {@link DataBindContext}, loaded once: each entry
 * the schema reaches that the binder binds, with its class described, and for each it does not, why. Both stacks'
 * bind readers are built from one, and a compiled schema answers from the one its compile loaded. A query never
 * consults the context, so a table is immutable once loaded and may be queried from any thread.
 *
 * <p>Loading asks the binder for every entry the schema reaches, its imports merged in and its externs' landings
 * included: each entry's binding candidates ({@link TsonSchema#bindingCandidates}) in order, each candidate
 * once. A parametric record is not asked: nothing reads one bare, and its applications are entries of their own.
 *
 * <p><b>Two loads, one table.</b> A strict load ({@link #strict}) is a deployment's: a class the binder names and the
 * context cannot describe fails it, since every read of that entry would. A checkpoint's ({@link #checkpoint}) is a
 * resolution's: its namespace is still being built and the bind context is the consumer's, so a chain reaching no
 * entry is passed over and a class that cannot be described is held as absent, the read reaching it failing --
 * a consumer's class must not fail resolving a schema, nor a tree read of it.
 */
public final class BindingTable {

    private final TsonSchema schema;
    private final boolean strict;
    private final Map<EntryKey, TsonTypeBinding> bound;
    private final Map<String, EntryKey> keys;
    private final Map<EntryKey, String> absent;

    private final Agreements agreements;

    private BindingTable(TsonSchema schema, boolean strict, Map<EntryKey, TsonTypeBinding> bound,
                         Map<String, EntryKey> keys, Map<EntryKey, String> absent) {
        this.schema = schema;
        this.strict = strict;
        this.bound = bound;
        this.keys = keys;
        this.absent = absent;
        this.agreements = Agreements.over(schema, this::get);
    }

    /**
     * {@code schema}'s bindings under {@code context}, for a compile of it that reads data.
     *
     * @throws BindMismatchException where the binder names a class the context cannot describe, or fails asked; the
     *                               message names the entry, the class, why, and the fix
     * @throws IllegalStateException where an alias chain of {@code schema} reaches no entry
     */
    public static BindingTable strict(TsonSchema schema, DataBindContext context) {
        return load(schema, context, true);
    }

    /** {@code schema}'s bindings under {@code context}, for a compile of a resolution in progress. */
    public static BindingTable checkpoint(TsonSchema schema, DataBindContext context) {
        return load(schema, context, false);
    }

    /** Whether this table was loaded {@link #strict}, as a compile reading data loads it. */
    public boolean isStrict() {
        return strict;
    }

    /** The binding of entry {@code key}; empty where nothing binds it, or the schema reaches no such entry. */
    public Optional<TsonTypeBinding> get(EntryKey key) {
        return Optional.ofNullable(bound.get(key));
    }

    /**
     * The binding of the entry {@code writtenName} denotes past its alias hops and its extern ({@link
     * TsonSchema#entryKey}); empty where nothing binds it, or the name reaches no entry.
     */
    public Optional<TsonTypeBinding> get(String writtenName) {
        EntryKey key = keys.get(writtenName);
        return key == null ? Optional.empty() : get(key);
    }

    /** Agreement for the types this table's schema writes, its entries bound as this table answers. */
    public Agreements agreements() {
        return agreements;
    }

    /** Whether {@code target} can carry every value of {@code type}, written in this table's schema. */
    public Agreement agreement(TypeExpr type, DataClass target) {
        return agreements.of(type, target);
    }

    /** Whether {@code target}, bound to the entry {@code entry} of this table's schema, can carry its values. */
    public Agreement agreement(String entry, DataClass target) {
        return agreements.ofEntry(entry, target);
    }

    /**
     * The binding of entry {@code key}: the one {@link MissingBindingException} both encodings report where nothing
     * binds it, saying the names the binder was asked and its own account of what it does bind.
     *
     * @throws IllegalArgumentException where the schema reaches no entry {@code key}
     */
    public TsonTypeBinding require(EntryKey key) {
        TsonTypeBinding binding = bound.get(key);
        if (binding != null) {
            return binding;
        }
        String reason = absent.get(key);
        if (reason == null) {
            throw new IllegalArgumentException("'" + key.name() + "' of " + key.declaringSchema()
                    + " is no entry " + schema.identity() + " reaches");
        }
        throw new MissingBindingException(reason);
    }

    private static BindingTable load(TsonSchema schema, DataBindContext context, boolean strict) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(context, "context");
        Map<EntryKey, Answer> asked = new HashMap<>();
        Map<EntryKey, TsonTypeBinding> bound = new HashMap<>();
        Map<String, EntryKey> keys = new HashMap<>();
        Map<EntryKey, String> absent = new HashMap<>();
        for (String name : schema.entries().keySet()) {
            Optional<EntryKey> reached = schema.entryKey(name);
            if (reached.isEmpty()) {
                if (strict) {
                    throw new IllegalStateException("'" + name + "' of " + schema.identity() + " reaches no entry, "
                            + "which linking refuses");
                }
                continue;
            }
            EntryKey key = reached.get();
            keys.put(name, key);
            if (bound.containsKey(key) || absent.containsKey(key)) {
                continue;
            }
            Top definition = schema.landing(name).map(ExternTarget.Landing::in).orElse(schema).entries()
                    .get(key.name());
            if (definition instanceof RecordBody record && record.isParametric()) {
                absent.put(key, "'" + key.name() + "' is a parametric record, which nothing reads bare "
                        + "([TSON-SCHEMA] §5.10): a value is read through an application of it, bound under the name "
                        + "the application is declared by");
                continue;
            }
            List<EntryKey> candidates = schema.bindingCandidates(name);
            Answer answer = null;
            for (EntryKey candidate : candidates) {
                answer = asked.computeIfAbsent(candidate, at -> ask(at, context));
                if (!(answer instanceof Answer.Unbound)) {
                    break;
                }
            }
            switch (answer) {
                case Answer.Bound found ->
                        bound.put(key, new TsonTypeBinding(key, definition, found.dataClass(), found.as()));
                case Answer.Refused refused -> {
                    String reason = named(key, refused.as()) + " " + refused.reason();
                    if (strict) {
                        throw new BindMismatchException(reason, refused.cause());
                    }
                    absent.put(key, reason);
                }
                case Answer.Unbound ignored -> absent.put(key, "no bound Java class for '" + String.join("' or '",
                        candidates.stream().map(EntryKey::name).toList()) + "': nothing in this bind context resolves "
                        + "that schema type name. Map it (ProcessorConfig.withDataBindContext) or give the context a "
                        + "DataNameBinder that can find it -- " + ((Answer.Unbound) asked.get(candidates.getFirst()))
                        .reason());
                case null -> throw new IllegalStateException("'" + name + "' has no binding candidate");
            }
        }
        return new BindingTable(schema, strict, Map.copyOf(bound), Map.copyOf(keys), Map.copyOf(absent));
    }

    /** What the binder answers for one candidate, held for the length of a load. */
    private sealed interface Answer {

        record Bound(DataClass dataClass, EntryKey as) implements Answer {
        }

        /** The binder binds no class; {@code reason} is its own sentence, saying what it does bind. */
        record Unbound(String reason) implements Answer {
        }

        /** The binder names a class the context cannot describe, or fails asked. */
        record Refused(EntryKey as, String reason, Throwable cause) implements Answer {
        }
    }

    private static Answer ask(EntryKey candidate, DataBindContext context) {
        Class<?> target;
        try {
            target = context.nameBinder().resolve(candidate.declaringSchema(), candidate.name());
        } catch (DataBindException unbound) {
            return new Answer.Unbound(unbound.getMessage());
        } catch (RuntimeException broken) {
            return new Answer.Refused(candidate, "could not be asked of the binder, which failed: " + broken
                    + ". A DataNameBinder answers a name it binds no class for by throwing DataBindException", broken);
        }
        try {
            return new Answer.Bound(context.getDescriptor(target), candidate);
        } catch (DataBindException | RuntimeException unanalysable) {
            return new Answer.Refused(candidate, "binds " + target.getName() + ", which cannot be analysed: "
                    + reasons(unanalysable) + ". Bind '" + candidate.name() + "' to a class this bind context can "
                    + "describe, or leave it out of the binding map", unanalysable);
        }
    }

    /** {@code key}, and where the binder bound it under another name, that name. */
    private static String named(EntryKey key, EntryKey as) {
        return named(key) + (as.equals(key) ? "" : ", bound as '" + as.name() + "',");
    }

    private static String named(EntryKey key) {
        return "'" + key.name() + "' of " + key.declaringSchema();
    }

    /**
     * Each distinct message along {@code e}'s cause chain, outermost first: a wrapper saying only that something
     * failed leaves what failed to its cause.
     */
    private static String reasons(Throwable e) {
        StringBuilder reasons = new StringBuilder();
        for (Throwable at = e; at != null; at = at.getCause() == at ? null : at.getCause()) {
            String message = at.getMessage() != null ? at.getMessage() : at.toString();
            if (reasons.indexOf(message) < 0) {
                reasons.append(reasons.isEmpty() ? "" : ": ").append(message);
            }
        }
        return reasons.toString();
    }
}
