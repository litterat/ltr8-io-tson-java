package io.ltr8.tson.schema;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.atom.AtomLibrary;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.WrittenAtom;
import io.ltr8.tson.schema.meta.Atom;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * One schema document a processor pre-loads, as its library states it: the document's identity, its published
 * content-hash digest ([TSON-SCHEMA] §10.2), its source text, the atoms it declares ({@link AtomLibrary}), the model
 * classes its entries bind to, and the host classes a binding treats as scalars. A registry is built over a list of
 * them ({@link TsonSchemaRegistry#TsonSchemaRegistry(io.ltr8.tson.base.ProcessorConfig, java.util.List)}), each
 * loaded after the ones it imports.
 *
 * <p>The builder states the atoms as {@link AtomLibrary.Builder} does, so a document with none is
 * {@code TsonLibrary.of(id, sha256, text).build()}. A class is bound under the name it declares for itself, its
 * {@link Typename}, or under the name the library states for it: every family's body is the first, {@link
 * Builder#binds(Class)} adds a model class that is no family's, and {@link Builder#binds(String, Class)} binds a class
 * that declares no name, so a library binds a class it does not own. A host class read from a string's content is a
 * scalar, so a component of it binds as one value; {@link Builder#scalar} adds one no read states.
 */
public final class TsonLibrary {

    private final String id;
    private final String sha256;
    private final Supplier<String> text;
    private final AtomLibrary atoms;
    private final Map<String, Class<?>> bound;
    private final List<Class<?>> scalars;

    private TsonLibrary(Builder builder) {
        this.id = builder.id;
        this.sha256 = builder.sha256;
        this.text = builder.text;
        this.atoms = builder.atoms.build();
        this.bound = bindings(id, builder.bound);
        this.scalars = List.copyOf(builder.scalars);
    }

    /**
     * Each statement's class by the name it binds under. A class binds under one name and a name binds one class, and
     * a class's own name and the one stated for it are both read (a schemaless read and a write tag by its own), so
     * where they differ the library is refused rather than one of them dropped.
     */
    private static Map<String, Class<?>> bindings(String id, List<Binding> statements) {
        Map<String, Class<?>> byName = new LinkedHashMap<>();
        Map<Class<?>, String> byClass = new HashMap<>();
        for (Binding statement : statements) {
            Class<?> type = statement.type();
            String own = ownName(id, type, statement.name() == null);
            String name = statement.name() == null ? own : statement.name();
            if (own != null && !own.equals(name)) {
                throw new IllegalArgumentException("the library '" + id + "' binds " + type.getName() + " to '"
                        + name + "', and the class declares the name '" + own + "': a class binds under one name, "
                        + "so bind it under '" + own + "', or drop its @Typename");
            }
            String other = byClass.putIfAbsent(type, name);
            if (other != null && !other.equals(name)) {
                throw new IllegalArgumentException("the library '" + id + "' binds " + type.getName() + " to both '"
                        + other + "' and '" + name + "', and a class binds under one name");
            }
            Class<?> rival = byName.putIfAbsent(name, type);
            if (rival != null && rival != type) {
                throw new IllegalArgumentException("the library '" + id + "' binds both " + rival.getName() + " and "
                        + type.getName() + " to '" + name + "', and a name binds one class");
            }
        }
        return Collections.unmodifiableMap(byName);
    }

    /** The name {@code type} declares, or {@code null} where it declares none and need not. */
    private static String ownName(String id, Class<?> type, boolean required) {
        Typename typename = type.getAnnotation(Typename.class);
        if (typename != null && typename.name().isBlank()) {
            throw new IllegalArgumentException("the library '" + id + "' binds " + type.getName()
                    + ", which carries a blank @Typename: give it a name, or remove it and state the name the "
                    + "library binds it under, binds(name, class)");
        }
        if (typename == null && required) {
            throw new IllegalArgumentException("the library '" + id + "' binds " + type.getName() + " by the name "
                    + "it declares, and it carries no @Typename: state the name the library binds it under, "
                    + "binds(name, class)");
        }
        return typename == null ? null : typename.name();
    }

    /**
     * A library for the document {@code id} names, whose text hashes to {@code sha256} (lowercase hex) and is
     * what {@code text} returns, each time it is asked; the text is checked against the digest where it is loaded.
     *
     * @throws io.ltr8.tson.base.SchemaValidationException if {@code id} names no identity
     * @throws IllegalArgumentException if {@code sha256} is not 64 lowercase hex digits
     */
    public static Builder of(String id, String sha256, Supplier<String> text) {
        SchemaReference.parse(Objects.requireNonNull(id, "id"));
        return new Builder(id, checkedDigest(sha256), Objects.requireNonNull(text, "text"));
    }

    /**
     * {@link #of(String, String, Supplier)} over the UTF-8 resource {@code resource}, read through {@code
     * anchor.getResourceAsStream}. In a named module the resource must be outside every package (the module's root,
     * or a directory whose name is no package name) or in a package the module opens to {@code io.ltr8.tson.schema}.
     */
    public static Builder of(String id, String sha256, Class<?> anchor, String resource) {
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(resource, "resource");
        return of(id, sha256, () -> read(anchor, resource));
    }

    private static String read(Class<?> anchor, String resource) {
        try (InputStream in = anchor.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("'" + resource + "' is not readable through " + anchor.getName());
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String checkedDigest(String sha256) {
        Objects.requireNonNull(sha256, "sha256");
        if (sha256.length() != 64 || !sha256.chars().allMatch(c -> c >= '0' && c <= '9' || c >= 'a' && c <= 'f')) {
            throw new IllegalArgumentException("'" + sha256 + "' is not a SHA-256 digest in lowercase hex");
        }
        return sha256;
    }

    /**
     * The document's identity as given, a reference to it: a canonical identity is no reference, so a lookup by
     * reference could not take it back.
     */
    public String id() {
        return id;
    }

    public String sha256() {
        return sha256;
    }

    /**
     * The document's source text, asked of the supplier each time.
     *
     * @throws IllegalStateException if the supplier returns {@code null}
     */
    public String text() {
        String document = text.get();
        if (document == null) {
            throw new IllegalStateException("the text of the library '" + id + "' is null");
        }
        return document;
    }

    public AtomLibrary atoms() {
        return atoms;
    }

    /**
     * Every class this library's entries bind to, by the entry name it binds under, the name stated or else the one it
     * declares, in the order first stated.
     */
    public Map<String, Class<?>> bound() {
        return bound;
    }

    /** The host classes a binding treats as scalars, in the order stated. */
    public List<Class<?>> scalars() {
        return scalars;
    }

    /**
     * {@code builder} with every scalar of {@code libraries} registered that it registers no atom for: a class the
     * builder already registers, with or without a bridge, keeps its registration.
     */
    public static DataBindContext.Builder registerScalars(DataBindContext.Builder builder,
            List<TsonLibrary> libraries) {
        registerAbsent(builder, libraries);
        return builder;
    }

    /**
     * {@code context} itself where it registers every scalar of {@code libraries}, and otherwise a context derived
     * from it by {@link #registerScalars}. A derived context describes each class again, so a caller building many
     * readers over one context passes one that registers the scalars, and its descriptors are shared.
     */
    public static DataBindContext withScalars(DataBindContext context, List<TsonLibrary> libraries) {
        DataBindContext.Builder builder = context.toBuilder();
        return registerAbsent(builder, libraries) ? builder.build() : context;
    }

    private static boolean registerAbsent(DataBindContext.Builder builder, List<TsonLibrary> libraries) {
        Objects.requireNonNull(builder, "builder");
        boolean registered = false;
        for (TsonLibrary library : Objects.requireNonNull(libraries, "libraries")) {
            for (Class<?> scalar : library.scalars) {
                if (!builder.registersAtom(scalar)) {
                    builder.registerAtom(scalar);
                    registered = true;
                }
            }
        }
        return registered;
    }

    @Override
    public String toString() {
        return "TsonLibrary[" + id + "]";
    }

    /** One statement of a bound class, {@code name} {@code null} where it binds under the name it declares. */
    private record Binding(String name, Class<?> type) {
    }

    /**
     * A library's atoms, each statement as {@link AtomLibrary.Builder}'s of the same name, and the classes it binds.
     *
     * <p>{@link #build()} refuses, naming them, a class bound by its own name that declares none, two classes
     * bound to one name, one class bound to two, and a class bound to a name other than the one it declares.
     */
    public static final class Builder {

        private final String id;
        private final String sha256;
        private final Supplier<String> text;
        private final AtomLibrary.Builder atoms;
        private final List<Binding> bound = new ArrayList<>();
        private final Set<Class<?>> scalars = new LinkedHashSet<>();

        private Builder(String id, String sha256, Supplier<String> text) {
            this.id = id;
            this.sha256 = sha256;
            this.text = text;
            this.atoms = AtomLibrary.declaredBy(id);
        }

        public <B extends Atom> Builder family(Class<B> body, Function<? super B, ? extends AtomType<?>> parser) {
            atoms.family(body, parser);
            bound.add(new Binding(null, body));
            return this;
        }

        public <B extends Atom> Builder family(Class<B> body, Function<? super B, ? extends AtomType<?>> parser,
                AtomFamily.Form form, Predicate<? super B> classStable) {
            atoms.family(body, parser, form, classStable);
            bound.add(new Binding(null, body));
            return this;
        }

        /** A model class an entry binds to that is no family's body, bound under the name it declares. */
        public Builder binds(Class<?> model) {
            bound.add(new Binding(null, Objects.requireNonNull(model, "model")));
            return this;
        }

        /**
         * {@code model} bound to the entry {@code name} of this library's document, a class that need declare no
         * name of its own; {@link #build()} refuses one declaring another.
         *
         * @throws IllegalArgumentException if {@code name} is blank
         */
        public Builder binds(String name, Class<?> model) {
            if (Objects.requireNonNull(name, "name").isBlank()) {
                throw new IllegalArgumentException("the library '" + id + "' binds a class to a blank name");
            }
            bound.add(new Binding(name, Objects.requireNonNull(model, "model")));
            return this;
        }

        /** A host class bound as one value, that no read from a string's content states. */
        public Builder scalar(Class<?> host) {
            scalars.add(Objects.requireNonNull(host, "host"));
            return this;
        }

        public Builder name(String name, AtomType<?> parser) {
            atoms.name(name, parser);
            return this;
        }

        public Builder reads(Class<?> host, AtomLibrary.Content content, AtomType<?> parser) {
            atoms.reads(host, content, parser);
            readFrom(host, content);
            return this;
        }

        public Builder writes(Class<?> host, String typeRef, AtomType<?> parser) {
            atoms.writes(host, typeRef, parser);
            return this;
        }

        public Builder writes(Class<?> host, WrittenAtom entry) {
            atoms.writes(host, entry);
            return this;
        }

        public <H> Builder identity(Class<H> host, Function<? super H, ?> identity) {
            atoms.identity(host, identity);
            return this;
        }

        public Builder atom(String name, Class<?> host, AtomLibrary.Content content, AtomType<?> parser) {
            atoms.atom(name, host, content, parser);
            readFrom(host, content);
            return this;
        }

        /**
         * A class read from a string's content is opaque to the binder, which would otherwise take a record apart
         * (a CIDR network) or refuse a class it cannot ({@code LocalDate}); one read from a number or from typed
         * content is a scalar the binder registers itself.
         */
        private void readFrom(Class<?> host, AtomLibrary.Content content) {
            if (content == AtomLibrary.Content.STRING) {
                scalars.add(host);
            }
        }

        public TsonLibrary build() {
            return new TsonLibrary(this);
        }
    }
}
