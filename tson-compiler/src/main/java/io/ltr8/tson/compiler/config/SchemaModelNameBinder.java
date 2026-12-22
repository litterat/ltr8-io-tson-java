package io.ltr8.tson.compiler.config;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.compiler.ast.schema.SchemaMap;
import io.ltr8.tson.compiler.ast.schema.SchemaMapDef;
import io.ltr8.tson.compiler.library.LibraryMemo;
import io.ltr8.tson.compiler.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.SchemaPaths;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;

/**
 * The {@link DataNameBinder} for the schema model: the names the kernel, meta.tn, declares -- its root vocabulary and
 * its members of {@code meta}, {@code atom}, {@code numeric}, {@code unicode}, {@code net} and {@code binary} -- and
 * the names each other library binding a class fixes: every entry its document declares at a path, and the name of
 * every class it binds ({@link TsonLibrary#bound()}). A form taking no libraries takes {@link StandardLibraries#ALL}.
 *
 * <p><b>The kernel's names follow the rule a consumer's dotted name follows</b> ({@link
 * DataNameBinder.DefaultDataNameBinder}): every segment before the last is a sub-package of {@code
 * io.ltr8.tson.schema}, and the last is mangled from snake_case to PascalCase, so {@code numeric.integer_type} is
 * {@code io.ltr8.tson.schema.numeric.IntegerType} and {@code unicode.text_type} is {@code unicode.TextType}. The model
 * has one package per namespace for exactly this reason: a class lives where its entry is declared. {@link #ALIASES},
 * keyed by the full path, covers a name the mangling does not reach its class from. A root name binds into {@code
 * io.ltr8.tson.schema} itself, where no class is any entry's, so none binds a class and the bind lookup moves along
 * its chain. <b>Another library's names bind to its classes</b>, each under the name the library binds it to ({@link
 * TsonLibrary#bound()}), in whatever package it lives: one map over every library's classes, so two classes bound to
 * one name, or one class to two, are refused naming both, and one bound to a name the kernel declares is refused.
 *
 * <p><b>It answers only for that vocabulary, by declaring document.</b> Those entries are the ones whose values the
 * schema model describes; the libraries' roots, core.tn and policy.tn declare ordinary types over them, whose values are
 * data, and a member a consumer's schema contributes to an open map ({@code meta}, {@code numeric}, …) is the
 * consumer's own. The packages also hold classes no schema declares -- {@code Token}, {@code ParametricEntry}, {@code
 * ValueEntry} and the like, the resolver's own model -- and a name that merely mangles to one of
 * them ({@code meta.token}) is not this binder's: it refuses it, so a consumer's type of that name binds through the
 * consumer's binder. A fixed name no class binds ({@code numeric.ieee_format}) is refused, never the consumer's. The
 * vocabulary is read from the documents themselves ({@link Vocabulary}), so it cannot drift from them, once per list
 * of libraries.
 *
 * <p>A constructor's description in the kernel ({@code record => meta.product & { fields: ... }}) has the
 * shape of the {@code *Body} class that represents a bound instance of it ({@link
 * io.ltr8.tson.schema.meta.RecordBody}, {@link io.ltr8.tson.schema.meta.ArrayBody}, ...), and each such class's own
 * {@code @Typename} is the constructor's path, so the schema-name-to-class direction needs the {@code "_body"}
 * suffix added explicitly ({@link #ALIASES}: {@code meta.record} is {@code meta.RecordBody}).
 *
 * <p>Some entries resolve to a class that is not a record: {@code meta.atom}/{@code meta.product}/{@code
 * meta.sum}/{@code meta.top} mangle to the sealed marker interfaces {@link io.ltr8.tson.schema.meta.Atom}/{@link
 * io.ltr8.tson.schema.meta.Product}/{@link io.ltr8.tson.schema.meta.Sum}/{@link io.ltr8.tson.schema.meta.Top}. This
 * binder resolves the class either way; whether it is usable as a record is the reader's decision, surfacing as a
 * compile-time failure for that one entry.
 *
 * <p><b>The vocabulary is fixed; the binder is not the last word.</b> A schema may hold values of types the kernel
 * never heard of ({@code create_order => !operation { ... }}), and a data document values of its own types; both
 * bind to the consumer's classes through one context. {@link #over} is that context: a name in the vocabulary binds
 * here and nowhere else, and every other name goes to the consumer's binder, which is refused where it answers
 * another class for a name a library binds ({@link #extendedWith(DataNameBinder, List)}).
 */
public final class SchemaModelNameBinder {

    private SchemaModelNameBinder() {
    }

    /** The package a kernel name's segments before the last are sub-packages of. */
    private static final String PACKAGE = "io.ltr8.tson.schema";

    /** Full path to the path its class is mangled from, where the entry's own name does not reach it. */
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("meta.record", "meta.record_body"),

            Map.entry("meta.array", "meta.array_body"),
            Map.entry("meta.map", "meta.map_body"),
            Map.entry("meta.namespace", "meta.namespace_body"),
            Map.entry("meta.tuple", "meta.tuple_body"),
            Map.entry("meta.choice", "meta.choice_body"),
            Map.entry("meta.dependent", "meta.dependent_body"),
            Map.entry("meta.apply", "meta.apply_body"),
            Map.entry("meta.ref", "meta.ref_body"),
            Map.entry("meta.enum_type", "meta.enum_body"));

    private static final DataNameBinder MANGLED = new DataNameBinder.DefaultDataNameBinder(Set.of(PACKAGE), ALIASES);

    /** {@link #of} over {@link StandardLibraries#ALL}. */
    public static final DataNameBinder INSTANCE = name -> Vocabulary.standard().resolve(name, null);

    /**
     * The schema model's binder over {@code libraries}: a name the kernel declares, bound by its path; a name another
     * of them fixes, bound to its class; any other name is refused, whatever class it would mangle to.
     *
     * @throws IllegalArgumentException if two of the libraries bind one name to two classes or one class to two
     *         names, or one binds a name the kernel declares or one no entry of its document declares
     */
    public static DataNameBinder of(List<TsonLibrary> libraries) {
        Vocabulary vocabulary = Vocabulary.of(libraries);
        return name -> vocabulary.resolve(name, null);
    }

    /**
     * The schema model's default context -- {@link ResolverBindContext}'s own built-in atom
     * registrations, plus {@link #INSTANCE}. A {@link DataNameBinder} is fixed at a {@link DataBindContext}'s
     * own construction, so it can't be attached after the fact -- a caller binding their own schema to their own
     * Java library builds the context with {@link #contextExtendedWith} or {@link #over} instead and passes it to
     * {@link ValueReaderFactoryRegistry#bind}.
     */
    public static DataBindContext defaultContext() {
        return context(INSTANCE);
    }

    /**
     * {@link #defaultContext()} extended with the names {@code additional} binds -- the records a schema's value
     * entries are values of ({@code create_order => !operation { ... }}) and a data document's own types -- whose
     * values bind to that consumer's Java classes.
     *
     * <p>Composition, never replacement: a name in {@link #INSTANCE}'s vocabulary binds there and {@code
     * additional} is asked for every other name ({@link #extendedWith}). So a consumer cannot shadow {@code
     * meta.record}/{@code meta.enum_type}, and cannot lose {@link ResolverBindContext}'s registrations by building a context
     * that forgets them -- what the extension adds is names, and nothing else.
     */
    public static DataBindContext contextExtendedWith(DataNameBinder additional) {
        return context(extendedWith(additional));
    }

    /** {@link #over(DataBindContext, List)} over {@link StandardLibraries#ALL}. */
    public static DataBindContext over(DataBindContext consumer) {
        return over(consumer, StandardLibraries.ALL);
    }

    /**
     * The one context a processor binds schemas and data through, from the context a consumer configured: that
     * context's binder, profile and atom registrations, with the schema model's binder over {@code libraries}
     * composed with its binder ({@link #extendedWith(DataNameBinder, List)}), and the libraries' scalars and the
     * schema model's own registrations added where it lacks them ({@link ResolverBindContext#registerAbsent(
     * DataBindContext.Builder, List)}). The names of the kernel and the libraries are fixed; every other name is the
     * consumer's binder's to answer.
     *
     * @throws IllegalArgumentException if two of the libraries bind one name to two classes or one class to two
     *         names, or one binds a name the kernel declares or one no entry of its document declares, or the
     *         consumer's binder answers a class for a name a library binds other than the library's
     */
    public static DataBindContext over(DataBindContext consumer, List<TsonLibrary> libraries) {
        Objects.requireNonNull(consumer, "consumer");
        DataBindContext.Builder builder = consumer.toBuilder()
                .nameBinder(extendedWith(consumer.nameBinder(), libraries));
        return ResolverBindContext.registerAbsent(builder, libraries).build();
    }

    /** {@link #extendedWith(DataNameBinder, List)} over {@link StandardLibraries#ALL}. */
    public static DataNameBinder extendedWith(DataNameBinder additional) {
        return extendedWith(additional, StandardLibraries.ALL);
    }

    /**
     * {@link #of} over {@code libraries} for a name of its vocabulary, {@code additional} for every other -- the
     * binder half of {@link #over(DataBindContext, List)}, for a caller assembling a {@link DataBindContext}
     * themselves.
     *
     * <p>Decided by the name, never by a failed lookup: a vocabulary name no class binds ({@code enum}, {@code set},
     * {@code numeric.ieee_format}) is still not the consumer's; and a name outside the vocabulary never reaches the
     * schema model, whatever class it would mangle to. A {@link DataBindException} from {@code additional}
     * propagates as it stands: it names what that consumer's own binder searched, which is where the name was
     * expected to be. A type asked within its namespace reaches {@code additional} with it.
     *
     * <p>{@code additional} is asked here for every name a library binds, bare and within the library's namespace,
     * and answering any class but the library's is refused: it would be dropped at every lookup, a binding the
     * consumer wrote and nothing reads.
     *
     * @throws IllegalArgumentException if two of the libraries bind one name to two classes or one class to two
     *         names, or one binds a name the kernel declares or one no entry of its document declares, or {@code
     *         additional} answers a class for a name a library binds other than the library's
     */
    public static DataNameBinder extendedWith(DataNameBinder additional, List<TsonLibrary> libraries) {
        Objects.requireNonNull(additional, "additional");
        Vocabulary vocabulary = Vocabulary.of(libraries);
        vocabulary.refuseRebinding(additional);
        return new DataNameBinder() {
            @Override
            public Class<?> resolve(String name) throws DataBindException {
                return vocabulary.resolve(name, () -> additional.resolve(name));
            }

            @Override
            public Class<?> resolve(String namespace, String name) throws DataBindException {
                return vocabulary.resolve(name, () -> additional.resolve(namespace, name));
            }
        };
    }

    private static DataBindContext context(DataNameBinder binder) {
        return ResolverBindContext.registerDefaults(DataBindContext.builder().nameBinder(binder)).build();
    }

    /** The binder a name outside the vocabulary is asked of. */
    @FunctionalInterface
    private interface Outside {
        Class<?> resolve() throws DataBindException;
    }

    /**
     * The names the binder answers for, read from the documents by the schema parser: every entry the kernel,
     * meta.tn, declares -- its root vocabulary and its members of its six maps, by path -- and, for each other library
     * binding a class, every entry its document declares at a path, by declaring library, and the classes it binds,
     * by the entry each is bound under ({@link TsonLibrary#bound()}), which its own document declares.
     * The kernel's names are read once per process, and each list's vocabulary once per list ({@link #READ}). An
     * {@link #ALIASES} key naming no kernel entry would be an alias nothing can ask for, so one is a broken invariant.
     */
    private record Vocabulary(Map<String, String> declaredBy, Map<String, Class<?>> bound, List<Fixed> fixed) {

        /** A name a library binds, {@code namespace} being its identity as a binder is asked within it. */
        private record Fixed(String name, Class<?> binds, String library, String namespace) {
        }

        /**
         * Asked for by every root linked and every processor built, so it holds as many lists as {@code
         * TsonCompiledVocabularyRegistry} holds roots of.
         */
        private static final LibraryMemo<Vocabulary> READ = new LibraryMemo<>(16, Vocabulary::read);

        private static final class Kernel {
            static final Set<String> NAMES = kernel();
        }

        private static final class Standard {
            static final Vocabulary ALL = of(StandardLibraries.ALL);
        }

        static Vocabulary standard() {
            return Standard.ALL;
        }

        static Vocabulary of(List<TsonLibrary> libraries) {
            return READ.get(Objects.requireNonNull(libraries, "libraries"));
        }

        private static Set<String> kernel() {
            Set<String> names = new LinkedHashSet<>();
            declarations(StandardLibraries.META).forEach((name, declaration) -> {
                if (!(declaration.typeDef() instanceof SchemaMapDef)) {
                    names.add(name);
                }
            });
            for (String alias : ALIASES.keySet()) {
                if (!names.contains(alias)) {
                    throw new IllegalStateException("alias '" + alias + "' names no entry of meta.tn");
                }
            }
            return Set.copyOf(names);
        }

        private static Vocabulary read(List<TsonLibrary> libraries) {
            Map<String, String> declaredBy = new HashMap<>();
            Map<String, Fixed> byName = new LinkedHashMap<>();
            Map<Class<?>, Fixed> byClass = new HashMap<>();
            for (TsonLibrary library : libraries) {
                // A library binding no class describes no model: its types' values are data, the consumer's to bind,
                // as policy.tn's are the CLI's.
                if (TsonBundledSchemas.isKernel(library.id()) || library.bound().isEmpty()) {
                    continue;
                }
                Set<String> declared = new HashSet<>();
                declarations(library).forEach((name, declaration) -> {
                    if (!(declaration.typeDef() instanceof SchemaMapDef)) {
                        declared.add(name);
                        if (SchemaPaths.isPath(name)) {
                            declaredBy.putIfAbsent(name, library.id());
                        }
                    }
                });
                String namespace = SchemaReference.parse(library.id()).identity();
                library.bound().forEach((name, binds) -> {
                    if (Kernel.NAMES.contains(name)) {
                        throw new IllegalArgumentException("the library '" + library.id() + "' binds "
                                + binds.getName() + " to '" + name + "', which the kernel declares, and a library "
                                + "binds no name of the kernel's");
                    }
                    if (!declared.contains(name)) {
                        throw new IllegalArgumentException(binds.getName() + " is bound by the library '"
                                + library.id() + "' to '" + name + "', which no entry of its document declares, "
                                + "so nothing could ask for it: declare the entry, or correct the name");
                    }
                    Fixed fixed = new Fixed(name, binds, library.id(), namespace);
                    Fixed rival = byName.putIfAbsent(name, fixed);
                    if (rival != null && rival.binds() != binds) {
                        throw new IllegalArgumentException("'" + name + "' is bound by the library '"
                                + rival.library() + "' to " + rival.binds().getName() + " and by the library '"
                                + library.id() + "' to " + binds.getName() + ", and a name binds one class");
                    }
                    Fixed other = byClass.putIfAbsent(binds, fixed);
                    if (other != null && !other.name().equals(name)) {
                        throw new IllegalArgumentException(binds.getName() + " is bound by the library '"
                                + other.library() + "' to '" + other.name() + "' and by the library '"
                                + library.id() + "' to '" + name + "', and a class binds under one name");
                    }
                });
            }
            Map<String, Class<?>> bound = new HashMap<>();
            byName.forEach((name, fixed) -> bound.put(name, fixed.binds()));
            return new Vocabulary(Map.copyOf(declaredBy), Map.copyOf(bound), List.copyOf(byName.values()));
        }

        private static Map<String, SchemaMap.Declaration> declarations(TsonLibrary library) {
            return new TsonSchemaParser(library.text()).parseSchemaDocument().body().declarations();
        }

        private static Class<?> bindsOrNull(DataNameBinder binder, String name) {
            try {
                return binder.resolve(name);
            } catch (DataBindException unbound) {
                return null;
            }
        }

        private static Class<?> bindsOrNull(DataNameBinder binder, String namespace, String name) {
            try {
                return binder.resolve(namespace, name);
            } catch (DataBindException unbound) {
                return null;
            }
        }

        void refuseRebinding(DataNameBinder consumer) {
            StringJoiner refusals = new StringJoiner("; ");
            for (Fixed name : fixed) {
                Class<?> answered = bindsOrNull(consumer, name.name());
                if (answered == null || answered == name.binds()) {
                    answered = bindsOrNull(consumer, name.namespace(), name.name());
                }
                if (answered != null && answered != name.binds()) {
                    refusals.add("'" + name.name() + "' is bound by the library '" + name.library() + "' to "
                            + name.binds().getName() + ", and the consumer's binder answers " + answered.getName()
                            + " for it");
                }
            }
            if (refusals.length() > 0) {
                throw new IllegalArgumentException(refusals + ". A name binds one class: drop the consumer's "
                        + "binding of the name, or build the processor without the library binding it");
            }
        }

        /** {@code outside} is {@code null} where no binder lies past the vocabulary. */
        Class<?> resolve(String name, Outside outside) throws DataBindException {
            if (Kernel.NAMES.contains(name)) {
                return MANGLED.resolve(name);
            }
            Class<?> binds = bound.get(name);
            if (binds != null) {
                return binds;
            }
            String library = declaredBy.get(name);
            if (library != null) {
                throw new DataBindException("'" + name + "' is declared by the library '" + library
                        + "', which binds no class to it, so the schema model does not bind it");
            }
            if (outside == null) {
                throw new DataBindException("'" + name + "' is declared by neither the kernel nor a library, so the "
                        + "schema model does not bind it");
            }
            return outside.resolve();
        }
    }
}
