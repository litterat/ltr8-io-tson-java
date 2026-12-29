package io.ltr8.tson.encoding.atom;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.AtomVocabulary.HostAtom;
import io.ltr8.tson.schema.atom.AtomRangeException;
import io.ltr8.tson.schema.atom.RuntimeAtom;

import java.lang.invoke.MethodHandle;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The reads a bind with no schema takes a value by, in either encoding, each bound once per atom and target class and
 * held for every later read: a class asks once, never per value.
 */
public final class SchemalessAtomReads {

    /**
     * The atom that reads a host class untagged and its read as that class; neither where no named atom reads it, and
     * {@code refusal} alone where several do and nothing picks one.
     */
    public record HostRead(RuntimeAtom<?, ?> atom, MethodHandle read, String refusal) {
    }

    /** A tagged atom's read as one class, or the refusal of it, worded to follow the tag. */
    public record TaggedRead(MethodHandle read, String refusal) {
    }

    private static final HostRead NONE = new HostRead(null, null, null);

    private final AtomVocabulary atoms;

    private final ClassValue<HostRead> hosts = new ClassValue<>() {
        @Override
        protected HostRead computeValue(Class<?> target) {
            return host(target);
        }
    };

    private final Map<String, ClassValue<TaggedRead>> tagged = new ConcurrentHashMap<>();

    public SchemalessAtomReads(AtomVocabulary atoms) {
        this.atoms = atoms;
    }

    public HostRead untagged(Class<?> target) {
        return hosts.get(target);
    }

    /** The named atom {@code name}'s read as {@code target}. */
    public TaggedRead tagged(String name, RuntimeAtom<?, ?> atom, Class<?> target) {
        ClassValue<TaggedRead> reads = tagged.get(name);
        if (reads == null) {
            reads = tagged.computeIfAbsent(name, named -> new ClassValue<>() {
                @Override
                protected TaggedRead computeValue(Class<?> type) {
                    try {
                        return new TaggedRead(AtomReads.bound(atom, type), null);
                    } catch (AtomRangeException narrower) {
                        return new TaggedRead(null, narrower.getMessage());
                    } catch (AtomBindException refused) {
                        return new TaggedRead(null, "cannot produce " + type.getTypeName() + ": "
                                + refused.getMessage());
                    }
                }
            });
        }
        return reads.get(target);
    }

    private HostRead host(Class<?> target) {
        Optional<HostAtom> host;
        try {
            host = atoms.atomReading(target);
        } catch (IllegalStateException ambiguous) {
            return new HostRead(null, null, ambiguous.getMessage());
        }
        if (host.isEmpty()) {
            return NONE;
        }
        RuntimeAtom<?, ?> atom = host.get().atom();
        try {
            return new HostRead(atom, AtomReads.bound(atom, target), null);
        } catch (AtomBindException refused) {
            throw new IllegalStateException("the atom " + host.get().name().orElse("of " + target.getName())
                    + " reads " + target.getName()
                    + " exactly and binds no read of it", refused);
        }
    }
}
