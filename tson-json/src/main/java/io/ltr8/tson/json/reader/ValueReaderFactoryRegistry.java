package io.ltr8.tson.json.reader;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ValueEntry;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The {@link ValueReaderFactory} for each resolved body, one table per read mode: {@link #tree()} and {@link
 * #bind(DataBindContext)}. A body of an atom family the compiled schema's vocabulary declares reaches the one atom
 * factory; every other body reaches the factory registered under its constructor name.
 *
 * <p><b>The atom factories are shared and only the wrapper differs.</b> An atom reader produces its family's
 * natural host value whichever mode is compiling, so tree mode wraps each leaf to yield the node the document
 * carried instead ({@link TreeAtomReader}) and changes nothing about what was parsed or refused, and bind mode
 * leaves it bare for a record to bind to a component.
 *
 * <p><b>What places a value is shared too.</b> A record family's dispatchers ({@link DispatchFactories}), the
 * choice's ({@link DispatchChoiceReader}) and a declared position's ({@link DispatchDeclaredReader}) select a
 * reader and build nothing, and a parametric record's refusal builds nothing either,
 * so every mode registers the same ones. So does a concrete record's loop ({@link RecordReader}); what is the
 * mode's own is the factory that builds it and the {@link RecordBuilder} it hands its slots to.
 *
 * <p><b>A body no family declares and no constructor name registers is a gap, not a fault.</b> {@link #resolve}
 * raises, {@code JsonSchemaCompiler} catches, and the entry becomes a {@link ErrorReader} -- so a schema whose types
 * this encoding cannot read still compiles, and each unreadable value costs a verdict on itself alone. Every body the
 * bundled schemas declare has a factory, so what reaches this is a constructor another schema declares.
 */
public final class ValueReaderFactoryRegistry implements ValueReaderFactoryResolver {

    private final ValueReaderFactory atom;
    private final Map<String, ValueReaderFactory> factories;

    /** The context bind mode binds with; null for every other registry. */
    private final DataBindContext binding;

    private ValueReaderFactoryRegistry(UnaryOperator<ValueReaderFactory> leaf, Map<String, ValueReaderFactory> factories) {
        this(leaf, factories, null);
    }

    private ValueReaderFactoryRegistry(UnaryOperator<ValueReaderFactory> leaf, Map<String, ValueReaderFactory> factories,
                                       DataBindContext binding) {
        this.atom = leaf.apply(AtomReader.ATOM);
        this.factories = factories;
        this.binding = binding;
    }

    /** The context bind mode binds with, from which a compile loads its binding; {@code null} for any other mode. */
    public DataBindContext binding() {
        return binding;
    }

    /**
     * [TSON-JSON] §5's vocabulary alone, with no mode over it: every atom family, the enums and {@code void}, each
     * reading to its family's natural host value. No container constructor is
     * registered, so a schema using one compiles to a gap.
     *
     * <p>This is what a mode's registry is built over rather than a mode of its own -- {@link #tree} wraps
     * each leaf to yield the node the document carried instead. It is also the registry that answers the
     * question a mode hides: <em>what did the parser produce</em>, which tree mode discards by design.
     */
    public static ValueReaderFactoryRegistry atoms() {
        return new ValueReaderFactoryRegistry(UnaryOperator.identity(), Map.copyOf(vocabulary(UnaryOperator.identity())));
    }

    /**
     * Tree mode: the document comes back as a {@link io.ltr8.tson.json.tree.JsonValue}, validated.
     *
     * <p>A schema-directed tree read answers <em>does this document conform</em> -- the atom parsers run,
     * which is the validation, and their host values are discarded. It yields a JSON tree and never a TSON
     * one: converting an encoding is a different operation from reading one, and a caller who wants a typed
     * value reads in bind mode, where a class says what to build.
     */
    public static ValueReaderFactoryRegistry tree() {
        UnaryOperator<ValueReaderFactory> leaf = TreeAtomReader::over;
        Map<String, ValueReaderFactory> factories = vocabulary(leaf);
        factories.put("meta.record", DispatchFactories.over(TreeRecordBuilder.FACTORY));
        factories.put("meta.array", TreeArrayBuilder.FACTORY);
        factories.put("meta.tuple", TreeTupleBuilder.FACTORY);
        factories.put("meta.map", TreeMapBuilder.FACTORY);
        factories.put("meta.choice", DispatchChoiceReader.FACTORY);
        factories.put("meta.declared_type", DispatchDeclaredReader.FACTORY);
        return new ValueReaderFactoryRegistry(leaf, Map.copyOf(factories));
    }

    /**
     * Bind mode over {@code binding}: a record reads into the class {@code binding} resolves for its schema type,
     * and an atom into the host value its component holds -- the atom factories unwrapped, each family reading
     * to its natural host value until a record binds it to a component. The dispatchers are the same as tree
     * mode's, placing a value and building nothing.
     *
     * <p>Every container binds: a record into the class bound to its schema type, and an array, set, tuple or map
     * into its natural {@code List} or {@code Map} -- or, at a record component, into the class the component
     * declares ({@link BindTargets}).
     */
    public static ValueReaderFactoryRegistry bind(DataBindContext binding) {
        Map<String, ValueReaderFactory> factories = vocabulary(UnaryOperator.identity());
        factories.put("meta.record", DispatchFactories.over(BindRecordBuilder.inPlace(binding)));
        factories.put("meta.array", BindArrayBuilder.FACTORY);
        factories.put("meta.tuple", BindTupleBuilder.FACTORY);
        factories.put("meta.map", BindMapBuilder.FACTORY);
        factories.put("meta.choice", DispatchChoiceReader.FACTORY);
        factories.put("meta.declared_type", DispatchDeclaredReader.FACTORY);
        return new ValueReaderFactoryRegistry(UnaryOperator.identity(), Map.copyOf(factories), binding);
    }

    /** §5's constructors that no family declares, each leaf passed through {@code leaf} so a mode can wrap it. */
    private static Map<String, ValueReaderFactory> vocabulary(UnaryOperator<ValueReaderFactory> leaf) {
        Map<String, ValueReaderFactory> factories = new LinkedHashMap<>();
        factories.put("meta.void_type", leaf.apply(AtomReader.VOID));
        factories.put("meta.enum_type", leaf.apply(AtomReader.ATOM));
        return factories;
    }

    @Override
    public ValueReaderFactory resolve(AtomVocabulary atoms, Top body) {
        if (body instanceof Atom family && atoms.constructor(family.getClass()).isPresent()) {
            return atom;
        }
        String name = constructorOf(body);
        ValueReaderFactory factory = factories.get(name);
        if (factory == null) {
            throw new IllegalStateException("no JSON reader is registered for constructor '" + name
                    + "', which no bundled schema declares");
        }
        return factory;
    }

    /**
     * Which constructor a resolved body is an instance of -- the name every {@code Top} leaf carries, so a parametric
     * record takes {@code record}'s factory, which answers it with the refusal of a parametric record named where a
     * type is read ([TSON-SCHEMA] §5.10). A value entry names the ordinary type it is a value of, which has no
     * factory: nothing is typed by such an entry, and its reader is the refusal; an incomplete entry, no type either,
     * the same.
     */
    private static String constructorOf(Top body) {
        if (body instanceof ValueEntry value) {
            return value.type();
        }
        if (body instanceof IncompleteEntry) {
            throw new IllegalStateException("an incomplete entry is no type, and has no reader");
        }
        Class<?> leaf = body.getClass();
        Typename typename = leaf.getAnnotation(Typename.class);
        if (typename == null) {
            throw new IllegalStateException(leaf + " has no @Typename -- every Top leaf must carry one");
        }
        return typename.name();
    }
}
