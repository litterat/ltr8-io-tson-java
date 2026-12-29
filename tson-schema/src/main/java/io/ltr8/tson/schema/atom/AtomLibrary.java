package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * The atoms one schema document declares, for an {@link AtomVocabulary} to index.
 *
 * <p><b>Each kind of statement is made alone</b>, because a document declares them independently: its type
 * constructors and their instances ({@link #constructors()}), what a host class compares as, and the atom a host class
 * defaults to.
 *
 * <p>A library states nothing twice and checks nothing itself: the vocabulary built from it refuses what two
 * statements, in one library or two, both claim.
 */
public final class AtomLibrary {

    /** Which content a token is carried as, for an encoding whose kinds are distinct ({@link AtomCarriage#admits}). */
    public enum Content {
        /** A string's content: [TSON-JSON] §5.6's string families. */
        STRING,
        /** A number: the exact tier ([TSON-JSON] §5.3) and the approximate one (§5.4). */
        NUMBER,
        /** Neither: only at a position the class types, whatever form the token took. */
        TYPED
    }

    record Identity(Class<?> host, Function<Object, ?> reduction) {
    }

    /**
     * {@code host} boxed, so a declaration of a primitive and one of its box are one key, and the atom it defaults to:
     * a named one, or one with no {@code name}, which a writer writes untagged.
     */
    record Default(Class<?> host, String name, RuntimeAtom<?, ?> atom) {
    }

    /** A default as stated: against a name, or against a definition this library's constructors build. */
    private record Stated(Class<?> host, String name, Atom definition) {
    }

    private final String document;
    private final List<Identity> identities;
    private final AtomConstructors constructors;
    private final List<Default> defaults;

    private AtomLibrary(Builder builder) {
        this.document = builder.document;
        this.identities = List.copyOf(builder.identities);
        this.constructors = builder.constructors.build();
        this.defaults = checked(document, builder.defaults, constructors);
    }

    /**
     * Each declaration of a default resolved to its atom and checked against it: the atom reads or writes every class
     * it covers -- a primitive and its box both, since a lookup of either finds it -- or the lookup would pass it over.
     */
    private static List<Default> checked(String document, List<Stated> defaults, AtomConstructors constructors) {
        Set<Class<?>> declared = new HashSet<>();
        List<Default> checked = new ArrayList<>();
        for (Stated stated : defaults) {
            String subject = stated.name() != null ? "'" + stated.name() + "'" : "an unnamed " + stated.definition();
            RuntimeAtom<?, ?> atom = stated.name() != null ? constructors.instances().get(stated.name())
                    : constructors.construct(stated.definition());
            if (atom == null) {
                throw new IllegalArgumentException(document + " declares " + subject + " the default for "
                        + stated.host().getName() + ", and names no atom of that name: name one it registers with "
                        + "instance(name, definition)");
            }
            for (Class<?> covered : pair(stated.host())) {
                if (!atom.readTypes().contains(covered) && !atom.writeTypes().contains(covered)) {
                    throw new IllegalArgumentException(document + " declares " + subject + " the default for "
                            + stated.host().getName() + ", and that atom neither reads nor writes "
                            + covered.getName());
                }
            }
            if (!declared.add(stated.host())) {
                throw new IllegalArgumentException(document + " declares a default for " + stated.host().getName()
                        + " twice");
            }
            checked.add(new Default(stated.host(), stated.name(), atom));
        }
        return List.copyOf(checked);
    }

    /** {@code boxed} and the primitive it boxes, where it boxes one. */
    private static List<Class<?>> pair(Class<?> boxed) {
        Class<?> primitive = MethodType.methodType(boxed).unwrap().returnType();
        return primitive == boxed ? List.of(boxed) : List.of(primitive, boxed);
    }

    /** {@code host}, boxed where it is a primitive. */
    static Class<?> boxed(Class<?> host) {
        return MethodType.methodType(host).wrap().returnType();
    }

    /** A library for the document {@code document} names, the name a duplicate is reported under. */
    public static Builder declaredBy(String document) {
        return new Builder(Objects.requireNonNull(document, "document"));
    }

    public String document() {
        return document;
    }

    public AtomConstructors constructors() {
        return constructors;
    }

    List<Identity> identities() {
        return identities;
    }

    List<Default> defaults() {
        return defaults;
    }

    @Override
    public String toString() {
        return "AtomLibrary[" + document + "]";
    }

    public static final class Builder {

        private final String document;
        private final List<Identity> identities = new ArrayList<>();
        private final AtomConstructors.Builder constructors = AtomConstructors.builder();
        private final List<Stated> defaults = new ArrayList<>();

        private Builder(String document) {
            this.document = document;
        }

        /** A value of {@code host} compares as what {@code identity} reduces it to. */
        public <H> Builder identity(Class<H> host, Function<? super H, ?> identity) {
            Objects.requireNonNull(host, "host");
            Objects.requireNonNull(identity, "identity");
            identities.add(new Identity(host, value -> identity.apply(host.cast(value))));
            return this;
        }

        /**
         * The named atom {@code atom} of this library is the one {@code host} is read and written as where no atom
         * has it as its natural type ({@link AtomVocabulary#atomReading}), in each direction the atom offers. A
         * primitive and its box are one host class: either covers both.
         *
         * <p>{@link #build()} refuses a name this library registers no atom under, an atom that neither reads nor
         * writes the class, and a class declared twice; composing a vocabulary refuses two libraries declaring one.
         */
        public Builder defaultFor(Class<?> host, String atom) {
            defaults.add(new Stated(boxed(Objects.requireNonNull(host, "host")), Objects.requireNonNull(atom, "atom"),
                    null));
            return this;
        }

        /**
         * The atom this library's constructors build for {@code definition}, which has no name, is the one
         * {@code host} is read and written as where no named atom has it as its natural type: a class whose values a
         * reader takes only where the class types the position, so a tag would name nothing it could resolve, and
         * a writer writes the text untagged. Refused at {@link #build()} as {@link #defaultFor(Class, String)} is,
         * and where no constructor of the definition's class is held.
         */
        public Builder defaultFor(Class<?> host, Atom definition) {
            defaults.add(new Stated(boxed(Objects.requireNonNull(host, "host")), null,
                    Objects.requireNonNull(definition, "definition")));
            return this;
        }

        public AtomConstructors.Builder constructors() {
            return constructors;
        }

        public AtomLibrary build() {
            return new AtomLibrary(this);
        }
    }
}
