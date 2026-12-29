package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A library's type constructors, each built with the reads and writes registered on its builder while the library
 * was, and its named atoms, each constructed at {@code build()} through them: immutable, so a registration on
 * another builder, or on this one's after it built, reaches none of its atoms.
 */
public final class AtomConstructors {

    private final Map<Class<?>, AtomTypeConstructor<?, ?>> constructors;
    private final Map<String, RuntimeAtom<?, ?>> instances;

    private AtomConstructors(Builder builder) {
        Map<Class<?>, AtomTypeConstructor<?, ?>> built = new LinkedHashMap<>();
        for (AtomTypeConstructor.Builder<?, ?> held : builder.constructors.values()) {
            AtomTypeConstructor<?, ?> constructor = held.build();
            if (built.putIfAbsent(constructor.definitionClass(), constructor) != null) {
                throw new IllegalArgumentException("A type constructor of " + constructor.definitionClass().getName()
                        + " is held already");
            }
        }
        this.constructors = Map.copyOf(built);
        Map<String, RuntimeAtom<?, ?>> named = new LinkedHashMap<>();
        builder.instances.forEach((name, definition) -> named.put(name, construct(definition)));
        this.instances = Map.copyOf(named);
    }

    static Builder builder() {
        return new Builder();
    }

    /**
     * The atom {@code definition} denotes, offering what is registered for its type constructor.
     *
     * @throws IllegalArgumentException where no constructor of {@code definition}'s class is held
     */
    @SuppressWarnings("unchecked") // held under its own definition class
    public <B extends Atom> RuntimeAtom<B, ?> construct(B definition) {
        Class<?> type = Objects.requireNonNull(definition, "definition").getClass();
        AtomTypeConstructor<B, ?> constructor = (AtomTypeConstructor<B, ?>) constructors.get(type);
        if (constructor == null) {
            throw new IllegalArgumentException("No type constructor of " + type.getName() + " is held");
        }
        return constructor.construct(definition);
    }

    /** The atom named {@code name}, or {@code null}. */
    public RuntimeAtom<?, ?> instance(String name) {
        return instances.get(Objects.requireNonNull(name, "name"));
    }

    /** Each constructor, under its constraint record, for a vocabulary to index. */
    Map<Class<?>, AtomTypeConstructor<?, ?>> constructors() {
        return constructors;
    }

    /** Each named atom, under its name, for a vocabulary to index. */
    Map<String, RuntimeAtom<?, ?>> instances() {
        return instances;
    }

    /** What a library's builder holds: builders of type constructors, which {@code build()} builds; its library's. */
    public static final class Builder {

        /** Each under the class of the constructor it builds. */
        private final Map<Class<?>, AtomTypeConstructor.Builder<?, ?>> constructors = new LinkedHashMap<>();
        private final Map<String, Atom> instances = new LinkedHashMap<>();

        private Builder() {
        }

        /**
         * {@code builder}, which {@code build()} builds, a caller's registrations reaching it through
         * {@link #constructor(Class)}.
         *
         * @throws IllegalArgumentException where a constructor of its class is held already
         */
        public Builder constructor(AtomTypeConstructor.Builder<?, ?> builder) {
            Class<?> type = Objects.requireNonNull(builder, "builder").family();
            if (constructors.putIfAbsent(type, builder) != null) {
                throw new IllegalArgumentException("A type constructor of class " + type.getName() + " is held already");
            }
            return this;
        }

        /**
         * The builder held of the constructor of class {@code type}, typed by its atom.
         *
         * @throws IllegalArgumentException where none is held
         */
        @SuppressWarnings("unchecked") // held under the class of a constructor of B, whose atom is A
        public <B extends Atom, A extends RuntimeAtom<B, ?>, C extends AtomTypeConstructor<B, A>>
                AtomTypeConstructor.Builder<B, A> constructor(Class<C> type) {
            AtomTypeConstructor.Builder<?, ?> held = constructors.get(Objects.requireNonNull(type, "type"));
            if (held == null) {
                throw new IllegalArgumentException("No type constructor of class " + type.getName() + " is held");
            }
            return (AtomTypeConstructor.Builder<B, A>) held;
        }

        /** {@code definition}'s atom, constructed at {@code build()}, under {@code name}. */
        public Builder instance(String name, Atom definition) {
            instances.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(definition, "definition"));
            return this;
        }

        /**
         * @throws IllegalArgumentException where two constructors are of one constraint record, or a named atom's
         *         definition has none
         */
        AtomConstructors build() {
            return new AtomConstructors(this);
        }
    }
}
