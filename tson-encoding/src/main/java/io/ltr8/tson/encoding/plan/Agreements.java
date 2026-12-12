package io.ltr8.tson.encoding.plan;

import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassTuple;
import io.ltr8.bind.DataClassUnion;
import io.ltr8.tson.atom.AtomParsers;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.encoding.TsonTypeBinding;
import io.ltr8.tson.schema.EntryKey;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.ChoiceBody;
import io.ltr8.tson.schema.meta.DeclaredType;
import io.ltr8.tson.schema.meta.DependentBody;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.meta.MapBody;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.ParamRef;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TupleBody;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.schema.meta.TypeExpr;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.meta.VoidType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Whether a host class can carry what a schema type reads, judged by the type and never by a reader: the type is
 * followed past its alias hops to its body, in the namespace it is written in ({@link #over}), and the class is asked
 * what its descriptor says. Both encodings' bind compiles ask it at every position they build a reader for, and build
 * from the answer; a consumer asks it of a compiled binding ({@link BindingTable#agreement}).
 *
 * <p>{@link #at} judges one position: an atom parses into the class's wire form, an array, map or tuple has the class's
 * shape, a record is bound to a class the position holds, a name at a reference or kind slot reaches the class that
 * holds it, a dependent field is an {@code Object}. A container's elements, keys, values and positions are positions of
 * their own, which {@link #of} walks. A record written in place is judged by the record match ({@link #component},
 * {@link #unheld}, {@link #unfilled}) once its class is known, as a declared record's entry is.
 *
 * <p><b>Not judged</b>, each with its reason: an extern position, a record family, a record bound to a union, a choice,
 * a declared position, an entry nothing binds, a {@link Token} component of a record field ({@link #atField}), and the
 * positions where the two encodings' readers answer differently and no rule says which is right.
 */
public final class Agreements {

    private static final String EXTERN = "an extern position, which is judged at the entry it lands on in the "
            + "foreign schema by the encoding reading it";
    private static final String FAMILY = "a record with subtypes, whose value is any of its family: a family's "
            + "classes are judged against a union by the encoding reading it";
    private static final String LABELLED = "a record bound to a union, a labelled choice, whose members are judged by "
            + "the encoding reading it";
    private static final String CHOICE = "a choice, whose value is read by the variant it selects";
    private static final String DECLARED = "a declared position, whose value names its own type";
    private static final String APPLICATION = "an application not yet closed to the record it applies";
    private static final String PARAMETER = "a parameter of a parametric record, read only through an application";
    private static final String TOKEN = "a Token component holds a value's spelling, which only an encoding that "
            + "writes tokens carries: each encoding answers for its own";
    private static final String VOID = "void, whose one value is the void sentinel";
    private static final String VOID_BY_NAME = "void at a component holding a name: TSON refuses it at compile and "
            + "JSON leaves it to the read, and no rule says which is right";
    private static final String KIND_AT_TYPE_EXPR = "a type's name at a TypeExpr component: TSON reads it as a "
            + "TypeRef and JSON refuses the class, and no rule says which is right";
    private static final String ATOM_BY_NAME = "an atom whose text reaches the name a reference class holds: TSON "
            + "refuses it at compile as no reference and JSON reads the text into it, and no rule says which is right";
    private static final String RECORD_BY_NAME = "a record whose class is a reference class: TSON refuses a record "
            + "whose bare token is not positional and JSON binds it, and no rule says which is right";
    private static final String IN_PLACE_BY_NAME = "a record written in place at a reference class that is a record: "
            + "TSON refuses it as no reference and JSON binds it, and no rule says which is right";

    private final TsonSchema scope;
    private final Function<EntryKey, Optional<TsonTypeBinding>> bindings;

    private Agreements(TsonSchema scope, Function<EntryKey, Optional<TsonTypeBinding>> bindings) {
        this.scope = Objects.requireNonNull(scope, "scope");
        this.bindings = Objects.requireNonNull(bindings, "bindings");
    }

    /**
     * Agreement for types written in {@code scope}, whose entries bind as {@code bindings} answers: the compile's
     * {@link BindingTable} for a schema it compiles, or a foreign schema's compiled binding for an extern's landing.
     */
    public static Agreements over(TsonSchema scope, Function<EntryKey, Optional<TsonTypeBinding>> bindings) {
        return new Agreements(scope, bindings);
    }

    /**
     * The verdict at one position typed {@code type}, held by {@code target} -- an {@code Annotated} box judged by what
     * it holds. {@code what} names the position in a reason ({@code field 'age'}) and {@code where} the class's side
     * of it ({@code component 'age'}).
     */
    public Agreement at(TypeExpr type, DataClass target, String what, String where) {
        DataClass payload = unboxed(target);
        Class<?> host = payload.typeClass();
        Reached reached = reach(type);
        if (reached.unjudged() != null) {
            return new Agreement.NotJudged(reached.unjudged());
        }
        return switch (reached.body()) {
            case DependentBody ignored -> host == Object.class ? Agreement.AGREES : disagrees(what + " is a dependent "
                    + "field, whose type its sibling's value names per instance, and " + where + " holds a "
                    + host.getSimpleName() + " -- declare it Object, which receives what the named type reads to");
            case RefBody kind when kind.namesTypes() -> kind(reached.name(), kind, payload, what, where);
            case RefBody reference -> reference(reached.name(), reference, payload, what, where);
            case VoidType ignored -> new Agreement.NotJudged(byName(host) ? VOID_BY_NAME : VOID);
            case Atom atom -> byName(host) ? atomByName(reached.name(), atom, payload, what, where)
                    : atom(reached.name(), atom, payload, what, where);
            case NamespaceBody namespace -> map(namespace.read(), reached.namespace(), payload, what, where);
            case MapBody map -> map(map, reached.namespace(), payload, what, where);
            case ArrayBody array -> array(array, payload, what, where);
            case TupleBody tuple -> tuple(tuple, payload, what, where);
            case RecordBody record -> record(reached, record, payload, what, where);
            case ChoiceBody ignored -> new Agreement.NotJudged(CHOICE);
            case DeclaredType ignored -> new Agreement.NotJudged(DECLARED);
            case ApplyBody ignored -> new Agreement.NotJudged(APPLICATION);
            default -> new Agreement.NotJudged("'" + reached.name() + "' is no type");
        };
    }

    /**
     * {@link #at}, for a record field's own position: a {@link Token} component there holds the spelling the value was
     * written in, which is the encoding's to give, so it is not judged.
     */
    public Agreement atField(TypeExpr type, DataClass target, String what, String where) {
        return unboxed(target).typeClass() == Token.class ? new Agreement.NotJudged(TOKEN)
                : at(type, target, what, where);
    }

    /**
     * The verdict over every position a value of {@code type} reaches -- its elements, keys, values and positions, and
     * a record written in place's fields: disagreeing where any position does, not judged where none disagrees and
     * one is not judged.
     */
    public Agreement of(TypeExpr type, DataClass target) {
        return of(type, target, "'" + type.text() + "'", target.typeClass().getTypeName());
    }

    /** {@link #of(TypeExpr, DataClass)}, the reasons naming the position {@code what} and the class's side {@code where}. */
    public Agreement of(TypeExpr type, DataClass target, String what, String where) {
        Collected collected = new Collected();
        collect(type, target, what, where, collected);
        return collected.verdict();
    }

    /**
     * The verdict for the entry {@code entry} read into {@code target}, as the class bound to it: a record's fields
     * against the class's components, a tuple's arity and voidable positions against the class's elements, and any
     * other entry as {@link #of} judges a position typed by it.
     */
    public Agreement ofEntry(String entry, DataClass target) {
        String terminal = scope.terminal(entry);
        Top body = scope.entries().get(terminal);
        if (body instanceof RecordBody record && !record.isParametric()) {
            if (!TypeChain.subtypesOf(record).isEmpty()) {
                return new Agreement.NotJudged(FAMILY);
            }
            if (target instanceof DataClassUnion) {
                return new Agreement.NotJudged(LABELLED);
            }
            if (!(target instanceof DataClassRecord descriptor)) {
                return disagrees("'" + entry + "' is a record, and " + target.typeClass().getName() + ", which is "
                        + "bound to it, is not record-shaped");
            }
            Collected collected = new Collected();
            record(record, descriptor, collected);
            return collected.verdict();
        }
        if (body instanceof TupleBody tuple) {
            if (!(target instanceof DataClassTuple positional)) {
                return disagrees("'" + entry + "' is a tuple, and " + target.typeClass().getName() + ", which is "
                        + "bound to it, is not tuple-shaped");
            }
            List<String> reasons = tuplePositions(tuple, positional);
            return reasons.isEmpty() ? new Agreement.NotJudged("the positions of a tuple read as its own entry: "
                    + "TSON leaves them to the read and JSON judges each at compile, and no rule says which is right")
                    : new Agreement.Disagrees(reasons);
        }
        return of(TypeRef.of(entry), target, "'" + entry + "'", target.typeClass().getTypeName());
    }

    /**
     * Where {@code target} cannot build {@code tuple}'s values, before any document: an arity of its own, or a voidable
     * position held by a primitive element, which has no {@code null} for a void value to arrive as. Empty where they
     * agree.
     */
    public static List<String> tuplePositions(TupleBody tuple, DataClassTuple target) {
        List<String> reasons = new ArrayList<>();
        if (tuple.elements().size() != target.elements().length) {
            reasons.add("it has " + tuple.elements().size() + " positions, and " + target.typeClass().getSimpleName()
                    + " has " + target.elements().length);
            return reasons;
        }
        for (int i = 0; i < tuple.elements().size(); i++) {
            Class<?> element = target.elements()[i].dataClass().typeClass();
            if (tuple.elements().get(i).voidable() && element.isPrimitive()) {
                reasons.add("position " + i + " is voidable, and " + element.getName()
                        + " has no null to hold a void value");
            }
        }
        return reasons;
    }

    /**
     * The component the field {@code field} fills, by name; null where the class has none. The annotations carrier
     * takes no part, so a field that happens to share its name binds nowhere rather than overwriting the annotations.
     */
    public static DataClassField component(DataClassRecord record, String field) {
        Integer at = record.fieldIndex().get(field);
        return at == null ? null : record.fields()[at];
    }

    /**
     * Why the field {@code field} cannot reach {@code component}, null for none, before its type is judged: a field
     * with no component, where only a FIXED one may go without, the schema settling its value; and a field that can
     * deliver no value -- voidable, or left out with nothing injected -- held by a primitive, which has no {@code null}.
     */
    public static String unheld(String field, RecordField schema, RecordField.Omitted omitted,
                                DataClassField component) {
        if (component == null) {
            // OPTIONAL is not exempt: it is the field that works in development and fails the first time a caller
            // sends it.
            return schema.role() == io.ltr8.tson.schema.meta.FieldRole.FIXED ? null
                    : "no component for field '" + field + "'";
        }
        String deliversNull = schema.voidable() ? "is voidable"
                : omitted == RecordField.Omitted.NOTHING ? "may be left out with nothing injected" : null;
        if (deliversNull != null && component.dataClass().typeClass().isPrimitive()) {
            return "field '" + field + "' " + deliversNull + ", and component '" + component.name() + "' binds "
                    + component.dataClass().typeClass().getName() + ", which has no null to hold it";
        }
        return null;
    }

    /**
     * Each component of {@code record} no field fills, the carrier aside: it reaches the constructor as {@code null} on
     * every document. {@code fields()} holds no {@code @Unbound} component, so each is one a field must fill.
     */
    public static List<String> unfilled(DataClassRecord record, Collection<DataClassField> filled) {
        DataClassField carrier = record.annotationsCarrier().orElse(null);
        List<String> reasons = new ArrayList<>();
        for (DataClassField component : record.fields()) {
            if (component != carrier && !filled.contains(component)) {
                reasons.add("component '" + component.name() + "' is filled by no field, so it reaches the "
                        + "constructor as null on every document -- annotate it @Unbound if the class means to own it");
            }
        }
        return reasons;
    }

    /** The sentence a record's disagreement with its class fails the compile with. */
    public static String recordRefusal(String displayName, Class<?> bound, List<String> reasons) {
        return "'" + displayName + "' and " + bound.getName() + " do not agree: " + String.join("; ", reasons)
                + ". Bind the class the schema describes -- a class that means to read one version of a schema while "
                + "another is current declares a @Profile constructor for it, which says which fields it takes rather "
                + "than dropping whatever it does not name";
    }

    /** The sentence a tuple's disagreement with its class fails the compile with. */
    public static String tupleRefusal(String displayName, Class<?> bound, List<String> reasons) {
        return "'" + displayName + "' and " + bound.getName() + " do not agree: " + String.join("; ", reasons);
    }

    // ---- one position

    /** What a type denotes: its body and the name a reader is built under, or why it is no position to judge. */
    private record Reached(String name, Top body, boolean inPlace, boolean namespace, String unjudged) {
    }

    private Reached reach(TypeExpr type) {
        return switch (type) {
            case TypeInline inline -> new Reached(inline.text(), inline.of(), true, false, null);
            case ParamRef ignored -> new Reached(null, null, false, false, PARAMETER);
            case TypeRef reference -> {
                String terminal = scope.terminal(reference.name());
                Top body = scope.entries().get(terminal);
                if (body == null) {
                    yield new Reached(terminal, null, false, false, "'" + reference.name() + "' reaches no entry of "
                            + scope.identity());
                }
                if (body instanceof Extern) {
                    yield new Reached(terminal, body, false, false, EXTERN);
                }
                yield new Reached(terminal, body, false, scope.namespace(terminal).isPresent(), null);
            }
        };
    }

    /** A kind ({@code meta.ref<record>}, {@code meta.type_ref}): a token there is a type's name. */
    private Agreement kind(String name, RefBody kind, DataClass payload, String what, String where) {
        Class<?> host = payload.typeClass();
        if (host == TypeRef.class) {
            return Agreement.AGREES;
        }
        if (host == TypeExpr.class) {
            return new Agreement.NotJudged(KIND_AT_TYPE_EXPR);
        }
        if (host == ValueRef.class) {
            return disagrees(what + " holds a type's name, and " + where + " binds a ValueRef -- declare it TypeRef");
        }
        return atom(name, kind, payload, what, where);
    }

    /** A value's reference ({@code meta.ref<T>}): a token there is a value's qualified name ([TSON-SCHEMA] §5.12). */
    private Agreement reference(String name, RefBody reference, DataClass payload, String what, String where) {
        Class<?> host = payload.typeClass();
        if (host == TypeRef.class || host == TypeExpr.class) {
            return disagrees(what + " holds a value by name (meta.ref<" + reference.of().name() + ">), and " + where
                    + " holds a " + host.getSimpleName() + " -- a value is no type, so declare it ValueRef, which "
                    + "receives the value its name reaches, or String, which receives the name");
        }
        if (host == ValueRef.class) {
            return Agreement.AGREES;
        }
        return atom(name, reference, payload, what, where);
    }

    /** An atom that is no reference, at a class that holds a name: a token there is a literal. */
    private Agreement atomByName(String name, Atom atom, DataClass payload, String what, String where) {
        Optional<AtomType<?>> parser = AtomParsers.forEntry(name, atom, scope.enumForm(name));
        if (parser.isEmpty()) {
            return new Agreement.NotJudged("'" + name + "' has no parser in the atom vocabulary");
        }
        if (payload instanceof DataClassAtom bound && payload.typeClass() != TypeExpr.class
                && parser.get().boundTo(bound.dataClass()).isPresent()) {
            return new Agreement.NotJudged(ATOM_BY_NAME);
        }
        return notAReference(what, where, payload);
    }

    /** An atom, bound to the class's wire form: a bridged class is reached by whatever its bridge takes. */
    private Agreement atom(String name, Atom atom, DataClass payload, String what, String where) {
        Optional<AtomType<?>> parser = AtomParsers.forEntry(name, atom, scope.enumForm(name));
        if (parser.isEmpty()) {
            return new Agreement.NotJudged("'" + name + "' has no parser in the atom vocabulary");
        }
        if (!(payload instanceof DataClassAtom bound)) {
            return disagrees(what + " is an atom, and " + where + " binds " + payload.typeClass().getName()
                    + " structurally -- register it as an atom (DataBindContext.Builder.registerAtom, or "
                    + "@Transparent on a single-component record) so that the value it produces has a way to reach "
                    + "it");
        }
        if (parser.get().boundTo(bound.dataClass()).isEmpty()) {
            return disagrees(what + " cannot produce " + bound.dataClass().getName() + ", which is what " + where
                    + " binds");
        }
        return Agreement.AGREES;
    }

    private static Agreement array(ArrayBody array, DataClass payload, String what, String where) {
        if (!(payload instanceof DataClassArray collection)) {
            return disagrees(what + " is an array, and " + where + " binds " + payload.typeClass().getName());
        }
        if (array.voidable() && collection.typeClass().isArray()
                && collection.arrayDataClass().typeClass().isPrimitive()) {
            return disagrees(what + " admits void elements, and " + where + " binds "
                    + collection.typeClass().getSimpleName() + ", which has no null to hold one");
        }
        return Agreement.AGREES;
    }

    /**
     * A map, or a namespace type's value at a {@link Namespace} component, read for the namespace's own entries: a map
     * that is no namespace has no namespace type for a {@code Namespace} to name.
     */
    private static Agreement map(MapBody map, boolean namespace, DataClass payload, String what, String where) {
        if (payload.typeClass() == Namespace.class && !namespace) {
            return disagrees(what + " is a map that is no namespace, and " + where + " binds "
                    + Namespace.class.getName() + ", a value of a namespace type -- declare a map");
        }
        DataClassMap keyed = keyed(payload);
        if (keyed == null) {
            return disagrees(what + " is a map, and " + where + " binds " + payload.typeClass().getName());
        }
        if (map.ordered() && !keyed.ordered()) {
            return disagrees(what + " is an ordered map, and " + where + " binds " + keyed.typeClass().getName()
                    + ", which does not keep insertion order -- declare a SequencedMap");
        }
        return Agreement.AGREES;
    }

    /** The map {@code payload} holds a map's entries in: a {@link Namespace}'s {@code entries}, or the map itself. */
    private static DataClassMap keyed(DataClass payload) {
        if (payload.typeClass() == Namespace.class) {
            if (payload instanceof DataClassRecord record && record.fieldIndex().get("entries") instanceof Integer at
                    && record.fields()[at].dataClass() instanceof DataClassMap entries) {
                return entries;
            }
            throw new IllegalStateException(Namespace.class.getName() + " binds as " + payload
                    + ", which has no map of 'entries' to read a namespace's map into");
        }
        return payload instanceof DataClassMap keyed ? keyed : null;
    }

    private static Agreement tuple(TupleBody tuple, DataClass payload, String what, String where) {
        if (!(payload instanceof DataClassTuple positional)) {
            return disagrees(what + " is a tuple, and " + where + " binds " + payload.typeClass().getName()
                    + ", which is not a tuple class (@Tuple)");
        }
        List<String> reasons = tuplePositions(tuple, positional).stream().map(reason -> what + " is a tuple, and "
                + where + " binds " + positional.typeClass().getName() + ": " + reason).toList();
        return reasons.isEmpty() ? Agreement.AGREES : new Agreement.Disagrees(reasons);
    }

    /**
     * A record. One written in place has no name a binding map holds ([TSON-SCHEMA] §8.2), so it binds to the record
     * class the position declares; a declared one is bound by its own name, so the class it builds has to be one the
     * position holds.
     */
    private Agreement record(Reached reached, RecordBody record, DataClass payload, String what, String where) {
        if (record.isParametric()) {
            return new Agreement.NotJudged(PARAMETER);
        }
        boolean byName = byName(payload.typeClass());
        if (reached.inPlace()) {
            if (payload instanceof DataClassRecord) {
                return byName ? new Agreement.NotJudged(IN_PLACE_BY_NAME) : Agreement.AGREES;
            }
            return byName ? notAReference(what, where, payload) : disagrees(what + " is a record written in place, and "
                    + where + " binds " + payload.typeClass().getName() + ", which is not a record class -- a record "
                    + "in place binds to the record class its component declares");
        }
        if (!TypeChain.subtypesOf(record).isEmpty()) {
            return new Agreement.NotJudged(FAMILY);
        }
        Optional<TsonTypeBinding> binding = scope.entryKey(reached.name()).flatMap(bindings);
        if (binding.isEmpty()) {
            return new Agreement.NotJudged("'" + reached.name() + "' is bound to no class: a read reaching it "
                    + "raises MissingBindingException");
        }
        if (binding.get().dataClass() instanceof DataClassUnion) {
            return new Agreement.NotJudged(LABELLED);
        }
        Class<?> built = binding.get().dataClass().typeClass();
        boolean held = payload.typeClass().isAssignableFrom(built)
                || payload.bridge().isPresent() && payload.dataClass().isAssignableFrom(built);
        if (byName) {
            return held ? new Agreement.NotJudged(RECORD_BY_NAME) : notAReference(what, where, payload);
        }
        return held ? Agreement.AGREES : disagrees(what + " binds " + built.getName() + ", which " + where + " ("
                + payload.typeClass().getName() + ") cannot hold");
    }

    private static Agreement notAReference(String what, String where, DataClass payload) {
        return disagrees(what + " is not a reference, and " + where + " holds a " + payload.typeClass().getSimpleName()
                + " -- a value stands by name only at a position typed meta.ref<T> (and a type's name at one typed by "
                + "a kind); a position typed by a record holds the record's value inline, so declare that record's "
                + "class");
    }

    /** Whether {@code host} holds a name -- a type's, a value's, or either at a type slot -- rather than a value. */
    private static boolean byName(Class<?> host) {
        return host == TypeRef.class || host == TypeExpr.class || host == ValueRef.class;
    }

    private static DataClass unboxed(DataClass target) {
        return target instanceof DataClassAnnotated box ? box.valueClass() : target;
    }

    private static Agreement disagrees(String reason) {
        return new Agreement.Disagrees(List.of(reason));
    }

    // ---- every position below

    /** The reasons and the unjudged positions a walk meets. */
    private static final class Collected {

        final List<String> reasons = new ArrayList<>();
        String unjudged;

        void add(Agreement verdict) {
            switch (verdict) {
                case Agreement.Disagrees disagrees -> reasons.addAll(disagrees.reasons());
                case Agreement.NotJudged notJudged -> unjudged = unjudged != null ? unjudged : notJudged.reason();
                case Agreement.Agrees ignored -> {
                }
            }
        }

        Agreement verdict() {
            return !reasons.isEmpty() ? new Agreement.Disagrees(reasons)
                    : unjudged != null ? new Agreement.NotJudged(unjudged) : Agreement.AGREES;
        }
    }

    private void collect(TypeExpr type, DataClass target, String what, String where, Collected collected) {
        collect(type, target, what, where, false, collected);
    }

    private void collect(TypeExpr type, DataClass target, String what, String where, boolean field,
                         Collected collected) {
        Agreement own = field ? atField(type, target, what, where) : at(type, target, what, where);
        collected.add(own);
        if (own instanceof Agreement.NotJudged) {
            return;
        }
        DataClass payload = unboxed(target);
        Reached reached = reach(type);
        boolean noNamespace = payload.typeClass() == Namespace.class && !reached.namespace();
        switch (reached.body()) {
            case ArrayBody array when payload instanceof DataClassArray collection -> collect(array.elementType(),
                    collection.arrayDataClass(), what + "'s element", collection.typeClass().getSimpleName()
                            + "'s element", collected);
            case NamespaceBody namespace when !noNamespace -> entries(namespace.read(), payload, what, collected);
            case MapBody map when !noNamespace -> entries(map, payload, what, collected);
            case TupleBody tuple when payload instanceof DataClassTuple positional
                    && positional.elements().length == tuple.elements().size() -> {
                for (int i = 0; i < tuple.elements().size(); i++) {
                    collect(tuple.elements().get(i).elementType(), positional.elements()[i].dataClass(),
                            what + "'s position " + i, positional.typeClass().getSimpleName() + "'s element " + i,
                            collected);
                }
            }
            case RecordBody record when type instanceof TypeInline && payload instanceof DataClassRecord descriptor ->
                    record(record, descriptor, collected);
            default -> {
            }
        }
    }

    private void entries(MapBody map, DataClass payload, String what, Collected collected) {
        DataClassMap keyed = payload.typeClass() == Namespace.class || payload instanceof DataClassMap
                ? keyed(payload) : null;
        if (keyed == null) {
            return;
        }
        String name = keyed.typeClass().getSimpleName();
        collect(map.keyType(), keyed.keyDataClass(), what + "'s key", name + "'s key", collected);
        collect(map.valueType(), keyed.valueDataClass(), what + "'s value", name + "'s value", collected);
    }

    /** {@code record}'s fields against {@code descriptor}'s components, each field's type judged at its component. */
    private void record(RecordBody record, DataClassRecord descriptor, Collected collected) {
        List<DataClassField> filled = new ArrayList<>();
        for (Map.Entry<String, RecordField> field : record.fields().entrySet()) {
            String name = field.getKey();
            DataClassField component = component(descriptor, name);
            RecordField.Omitted omitted = field.getValue().omitted(record.groups().stream()
                    .anyMatch(group -> group.hasMember(name)));
            String unheld = unheld(name, field.getValue(), omitted, component);
            if (unheld != null) {
                collected.reasons.add(unheld);
            }
            if (component != null) {
                filled.add(component);
                collect(field.getValue().type(), component.dataClass(), "field '" + name + "'",
                        "component '" + component.name() + "'", true, collected);
            }
        }
        collected.reasons.addAll(unfilled(descriptor, filled));
    }
}
