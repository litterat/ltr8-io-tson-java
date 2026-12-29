package io.ltr8.tson.compiler;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.KernelAtoms;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.atom.ReferenceGrammar;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.compiler.reader.DependentFieldReader;
import io.ltr8.tson.compiler.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.compiler.resolver.KindMembers;
import io.ltr8.tson.compiler.resolver.NameType;
import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.SchemaPaths;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.schema.resolved.ValueByName;
import io.ltr8.tson.schema.resolved.SlotType;
import io.ltr8.tson.schema.Entry;
import io.ltr8.tson.schema.meta.FieldRole;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.meta.MapBody;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.compiler.resolver.Externs;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.ParametricEntry;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.tree.TsonMap;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeExpr;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.unicode.identifier.Normalization;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The names a value entry holds ({@link ValueEntry}) resolved and judged by their slots
 * ([TSON-SCHEMA] §5.12, §4.2): a value's qualified name at a slot typed {@code meta.ref<T>}, held as a {@link ValueRef} the
 * linker delivers into, or as the name alone where a host holds it as text; and a type's name at a slot typed by a kind,
 * judged a member ({@link #judgeMember}). The same walk judges every other value's name ({@link #reach}): a field's
 * default or pin at a reference, and a name a data document writes at one, which the linker leaves the reference a
 * lookup for ({@code RefBody.Values}).
 *
 * <p><b>Fed by the read, not by the host.</b> The references judged are the ones the resolver's read produced by
 * name, each with its slot ({@link TsonResolvedSchema#valuesByName()}). The host class declares nothing for them, so none
 * can be missed.
 *
 * <p><b>The grammar is judged here, where the name is resolved.</b> The read keeps a token of either form; this splits
 * its text at each {@code .} before any family is consulted ({@link #segments}), so {@code .orders} and {@code
 * orders.} are refused as no qualified name before anything is looked up. <b>Each segment is a name of the family of
 * what it enters</b> ([TSON-SCHEMA] §5.12), judged as the walk enters it ({@link Family}): {@code meta.type_name} at
 * the root and at a nested schema map, the namespace's {@code key_type} at a namespace value, the record's {@code
 * name_type} at a record value, matched as a document's own key or field name there is, in the family's form. No
 * family a segment is matched against admits {@code .} ({@link NameType#dotRefusal}), so the split is the walk's.
 *
 * <p><b>One namespace holds both sides.</b> The slot's type arrives with the name: the reader that read the name was built
 * from the slot's declared type and recorded it beside the name ({@link SlotType}),
 * the slot's reference's {@code
 * of}, whatever the host class holds there. What {@code of} names decides what the name is, judged here over this namespace
 * whatever the read guessed: a constructor's values are types, so the name is a type's and a member or refused ({@link
 * KindMembers}); any other type's values are values. Both it and the name resolve in this schema's one namespace, its own
 * entries and its import closure: the first segment, alias hops followed ([TSON-SCHEMA] §8.3), and each further segment
 * selects a key of a value of a named product -- a namespace value's key, or a record value's field, the record being a
 * namespace whose keys its type fixes; never a position in a list or a key of a map that is no namespace -- and a type entry
 * admits none. A parametric record is no referent at all: it denotes no value until it is applied. The referent's
 * declared type is then judged against the slot's by §7.2's IS-A, comparing canonical identities: an entry's declared type
 * is the constructor that built its body, a field's is its type, and a map value's is the map's value type. Found first,
 * judged after, never a choice among candidates.
 *
 * <p><b>An entry's constructor</b> is its value's tag, as its facts record it, where that names a constructor, and
 * otherwise the kernel constructor its body mirrors ({@code @Typename}): a record declaration or a composition is
 * built by {@code record}, and {@code uuid => !uuid_type {}} by {@code uuid_type}. An imported referent's constructor
 * is in the closure that declared it, which this schema's closure contains, so every type is looked up in the one
 * namespace and compared by identity, declaring schema and name.
 *
 * <p><b>The value is walked beside its type.</b> A value entry holds a value of its type: of a namespace type, the map
 * it describes, so a segment selects a key of it and the value reached is of the namespace type's {@code value_type};
 * of a record type, a record, so a segment selects a field. A segment selecting a field of a bound record value reads
 * that field of the host object the read bound ({@link #fieldOf}), through the descriptor of the bind context it was
 * bound under, by the field's wire name, so the walk agrees with the binding on what the field is called and where it
 * lives; it never reflects over the host's class itself. A value no class binds is held as a tree, and a segment
 * selects in the tree by key or field name. A field the record declares and the value does not hold is refused as
 * not present, after the referent's type is judged, so a name wrong by type is told so whatever the value holds.
 *
 * <p><b>A dependent field's type is the one its sibling names in the same value</b> ([TSON-SCHEMA] §5.2, {@link
 * #dependentType}): the sibling's pin, else what the record value holds there, else its default, judged by the read
 * path's rules ({@link DependentFieldReader#typeNamed}) and the walk going on with that type. A sibling the value does
 * not hold, or one naming no type a value can be read against, is refused. Past a field the value does not hold, only
 * a pin or default can type the field, and without one the name is refused as reaching no value.
 *
 * <p>Every refusal is a {@link SchemaValidationException} naming the step that failed.
 */
final class ValuesByName {

    private final Map<String, Top> merged;
    private final Map<String, Entry> declared;
    private final Space space;
    private final DataBindContext values;
    private final CompiledAtoms atoms;

    /**
     * @param values the bind context the schema's namespace values were bound under, which a field step reads a
     *               record value through; {@code null} where the link was given none
     */
    ValuesByName(TsonResolvedSchema schema, Map<String, Top> merged, Map<String, Entry> declared,
                 DataBindContext values, ExternIdentities externs, CompiledAtoms atoms) {
        this.merged = merged;
        this.atoms = atoms;
        this.declared = declared;
        String ownIdentity = SchemaReference.parse(schema.id()).identity();
        this.space = new Space(merged,
                name -> Objects.requireNonNullElse(TsonSchemaLinker.originOf(declared, name), ownIdentity), externs);
        this.values = values;
    }

    /** The schema's one namespace: its entries, where each was declared, and where its externs land. */
    private record Space(Map<String, Top> entries, Function<String, String> originOf, ExternIdentities externs) {

        /** Whether {@code name} is a constructor, IS-A the kernel's {@code top} ({@link TypeChain#isConstructor}). */
        boolean isConstructor(String name, Top value) {
            return TypeChain.isConstructor(name, value, entry -> TsonBundledSchemas.isKernel(originOf.apply(entry)));
        }
    }

    /** A type named in the schema's namespace. */
    private record Typed(Space space, String name, Optional<TypeInline> inline) {

        Typed(Space space, String name) {
            this(space, name, Optional.empty());
        }

        String terminal() {
            return inline.isPresent() ? name : AliasChain.terminal(name, space.entries()::get);
        }

        Top definition() {
            return inline.<Top>map(TypeInline::of).orElseGet(() -> space.entries().get(terminal()));
        }

        Typed of(String typeName) {
            return new Typed(space, typeName);
        }

        /** What a field's type holds: a name's entry, or a type written in place, named by its written form. */
        Typed of(TypeExpr type) {
            return switch (type) {
                case TypeRef reference -> of(reference.name());
                case TypeInline written -> new Typed(space, written.text(), Optional.of(written));
            };
        }

        /**
         * Declaring schema and entry, which is what two spellings of one type agree on. Every entry of a linked
         * namespace records its canonical origin, so the origin is compared as recorded. A type written in place has
         * no entry and is its own: no named type is it.
         */
        String identity() {
            if (inline.isPresent()) {
                return "#" + name;
            }
            return space.externs().identity(name);
        }

        Top body() {
            return definition();
        }

        /** §7.2: this type is {@code wanted}, or lists it among its supertypes. */
        boolean isA(Typed wanted) {
            String target = wanted.identity();
            if (identity().equals(target)) {
                return true;
            }
            Top definition = definition();
            return definition != null && TypeChain.supertypesOf(definition).stream()
                    .anyMatch(supertype -> of(supertype).identity().equals(target));
        }
    }

    /**
     * Resolves and judges every reference by name the read collected from the body of local entry {@code entryName}
     * ({@link TsonResolvedSchema#valuesByName()}).
     */
    void check(String entryName, List<ValueByName> held, Consumer<SchemaValidationException> refused,
               Consumer<UnsupportedOperationException> gap) {
        for (ValueByName value : held) {
            String where = "'" + entryName + "' at " + pointer(value.slot());
            try {
                Object reached = judge(where, value.reference(), value.type());
                value.cell().ifPresent(cell -> cell.deliver(reached));
            } catch (SchemaValidationException e) {
                refused.accept(e);
            } catch (UnsupportedOperationException e) {
                gap.accept(e); // a name this library does not yet follow: reported as the gap it is, never thrown
            }
        }
    }

    /** The segments of the qualified name {@code reference} writes, refused where {@link ReferenceGrammar} splits none. */
    static List<String> segments(String where, TypeRef reference) {
        ReferenceGrammar.malformed(reference.name()).ifPresent(violation -> {
            throw new SchemaValidationException(where + " holds '" + reference.name() + "', which is no qualified "
                    + "name -- " + violation);
        });
        return reference.segments();
    }

    /**
     * The family a segment is a name of where it enters a container ([TSON-SCHEMA] §5.12): its name, as a message
     * says it, the atom a document's own key or field name there is read by, and the form two names are one in.
     */
    private record Family(String name, RuntimeAtom<?, ?> reader, Normalization form) {

        private static final RuntimeAtom<?, ?> IDENTIFIER = KernelAtoms.forType(IdentifierType.IDENTIFIER).orElseThrow();

        static final Family TYPE_NAME = new Family("meta.type_name", IDENTIFIER, Normalization.NFC);

        static final Family DEFAULT_NAME_TYPE = new Family(RecordBody.DEFAULT_NAME_TYPE, IDENTIFIER, Normalization.NFC);

        /**
         * {@code segment} as a name of this family, in its form; refused, opening with {@code naming}, where it is
         * none, the family's own reason given with {@code role}, what the family names there.
         */
        String read(String naming, String role, String segment) {
            try {
                return String.valueOf(reader.read(segment));
            } catch (AtomTypeException refused) {
                throw new SchemaValidationException(naming + ", and '" + segment + "' is no name of '" + name
                        + "', " + role + " -- " + refused.getMessage());
            }
        }

        /** Whether {@code key}, as declared or as a value holds it, is the name {@code read}. */
        boolean names(String read, String key) {
            return read.equals(form.apply(key));
        }
    }

    /** The family {@code typeName} states, or {@code fallback} where it reaches no identifier family. */
    private Family family(String typeName, Family fallback) {
        if (AliasChain.terminalDefinition(typeName, merged).orElse(null) instanceof IdentifierType identifiers) {
            Optional<RuntimeAtom<?, ?>> reader = atoms.atom(identifiers, Normalization.NONE);
            if (reader.isPresent()) {
                return new Family(typeName, reader.get(), identifiers.normalization());
            }
        }
        return fallback;
    }

    /**
     * The value {@code reference} reaches at a slot typed by a reference over {@code of}, a type that is no
     * constructor: a field's {@code ~}/{@code =} value, or a name a data document writes, judged as a value body's
     * names are. Refused, as {@link #check} refuses, with a message opening with {@code where}.
     */
    Object reach(String where, TypeRef reference, String of) {
        return judge(where, reference, SlotType.valueName(of, of));
    }

    /**
     * Judges one name by its slot, and returns what a {@code ValueRef} host receives: the value it reaches, or for a name
     * at a slot that names types nothing.
     */
    private Object judge(String where, TypeRef reference, SlotType slot) {
        List<String> written = segments(where, reference);
        String name = reference.name();
        String head = written.getFirst();
        // What the slot's `of` names decides which names it holds, judged here over the final namespace whatever
        // the read guessed: a constructor's values are types, and any other type's values are values.
        boolean namesTypes = KindMembers.namesTypes(slot.of(), merged::get);
        if (!merged.containsKey(head)) {
            throw new SchemaValidationException(where + " names '" + name + "', and '" + head + "' is no "
                    + (namesTypes && written.size() == 1
                            ? "type declared in this schema or its imports"
                            : "entry of this schema or its imports -- the first segment names the entry a value is "
                                    + "reached through, and a member is reached through its entry"));
        }
        // A schema map nested as an entry is entered by its members' names: each is an entry under its path, so the
        // walk goes on from the member a segment names, and a further segment selects in that member's value.
        int entered = 1;
        while (entered < written.size() && SchemaPaths.isNestedMap(merged.get(head))) {
            String member = head + '.' + Family.TYPE_NAME.read(where + " names '" + name + "'",
                    "which names the members of the schema map '" + head + "'", written.get(entered));
            if (!merged.containsKey(member)) {
                throw new SchemaValidationException(where + " names '" + name + "', and the schema map '" + head
                        + "' declares no '" + written.get(entered) + "'");
            }
            head = member;
            entered++;
        }
        List<String> segments = new ArrayList<>(written.size() - entered + 1);
        segments.add(head);
        segments.addAll(written.subList(entered, written.size()));
        String terminal = AliasChain.terminal(head, merged);
        Top referent = merged.get(terminal);
        if (referent == null) {
            throw new SchemaValidationException(where + " names '" + name + "', and the alias '" + head
                    + "' reaches no entry");
        }
        String entry = terminal.equals(head) ? "'" + head + "'" : "'" + head + "' (an alias of '" + terminal + "')";
        if (referent instanceof Extern extern && segments.size() > 1) {
            throw new SchemaValidationException(where + " names '" + name + "', and " + entry + " is "
                    + Externs.describe(extern) + ": no name walks through an extern into another schema's namespace, "
                    + "so '" + segments.get(1) + "' selects nothing ([TSON-SCHEMA] §5.12, §5.13)");
        }
        if (referent instanceof Extern extern && !namesTypes) {
            throw new SchemaValidationException(where + " wants " + a(slot.of()) + ", and " + entry + " is "
                    + Externs.describe(extern) + ", a type and no value -- a slot over '" + slot.of() + "' holds the "
                    + "name of a value ([TSON-SCHEMA] §5.12)");
        }
        if (ParametricEntry.isParametric(referent)) {
            throw new SchemaValidationException(where + " names '" + name + "', and " + entry + " is a "
                    + "parametric record, which denotes no value until it is applied (§5.10), so nothing is there "
                    + "to name");
        }
        if (namesTypes) {
            judgeMember(where, name, segments, slot, referent, entry);
            return null;
        }
        Typed wanted = new Typed(space, slot.of());
        Typed at = constructorOf(TsonSchemaLinker.constructorOf(terminal, referent, declared).orElseThrow(), referent,
                space);
        if (segments.size() == 1) {
            if (!at.isA(wanted)) {
                throw new SchemaValidationException(where + " wants " + a(wanted.name()) + ", and " + entry
                        + " is an entry whose body is built by '" + at.name() + "', which is no '" + wanted.name()
                        + "'");
            }
            return referent instanceof ValueEntry value ? value.value() : referent;
        }
        if (!(referent instanceof ValueEntry valueEntry)) {
            throw new SchemaValidationException(where + " names '" + name + "', and " + entry + " is a "
                    + "type: a type entry admits no further segment, so '" + segments.get(1) + "' selects in no value");
        }
        Object value = valueEntry.value();
        String absent = null;
        String reached = head;
        String naming = where + " names '" + name + "'";
        for (String segment : segments.subList(1, segments.size())) {
            Top body = at.body();
            switch (body) {
                case RecordBody record -> {
                    Family names = record.nameType().map(type -> family(type, Family.DEFAULT_NAME_TYPE))
                            .orElse(Family.DEFAULT_NAME_TYPE);
                    String declared = declaredField(record, names, names.read(naming,
                            "which names the fields of '" + reached + "'", segment));
                    if (declared == null) {
                        throw new SchemaValidationException(naming + ", and '" + reached
                                + "' is " + a(at.name()) + ", which has no field '" + segment + "' -- it declares "
                                + String.join(", ", record.fields().keySet()));
                    }
                    RecordField field = record.fields().get(declared);
                    Object holder = value;
                    if (value != null) {
                        value = value instanceof TsonValue tree ? present(tree.get(declared))
                                : fieldOf(value, declared, naming + ", and '" + reached + '.' + segment + "'");
                        if (value == null) {
                            absent = "'" + reached + "' is " + a(at.name()) + " whose field '" + declared + "' is "
                                    + "not present in the value";
                        }
                    }
                    if (field.sibling().isPresent()) {
                        String dependent = naming + ", and '" + reached + "." + segment + "' is a "
                                + "dependent field, typed by its sibling '" + field.sibling().get() + "'";
                        String unreached = absent == null ? null : where + " names '" + name + "', and " + absent
                                + ", so the name reaches no value";
                        at = at.of(dependentType(dependent, record, field.sibling().get(), holder, unreached));
                    } else {
                        at = at.of(field.typeExpr());
                    }
                }
                case MapBody ignored -> throw new SchemaValidationException(where + " names '" + name + "', and '"
                        + reached + "' is " + a(at.name()) + ", a map that is no namespace, so it is not entered by "
                        + "name -- a segment selects a key of a namespace value or a field of a record value");
                case NamespaceBody namespace -> {
                    Family keys = family(namespace.keyType().name(),
                            new Family(namespace.keyType().name(), Family.IDENTIFIER, Normalization.NFC));
                    String key = keys.read(naming, "which names the keys of '" + reached + "'", segment);
                    if (value != null) {
                        Optional<Object> found = keyed(value, keys, key, reached);
                        if (found.isEmpty()) {
                            throw new SchemaValidationException(where + " names '" + name + "', and '" + reached
                                    + "' has no key '" + segment + "' -- it holds " + keysOf(value, reached));
                        }
                        value = found.get();
                    }
                    at = at.of(namespace.valueType());
                }
                case ArrayBody ignored -> throw new SchemaValidationException(where + " names '" + name + "', and '"
                        + reached + "' is a list, whose elements have no names -- a segment selects a field of a "
                        + "record or a key of a map, never a position");
                case null, default -> throw new SchemaValidationException(where + " names '" + name + "', and '"
                        + reached + "' is " + a(at.name()) + ", which has no member selected by name -- a "
                        + "segment selects a field of a record or a key of a map");
            }
            reached = reached + '.' + segment;
        }
        if (!at.isA(wanted)) {
            throw new SchemaValidationException(where + " wants " + a(wanted.name()) + ", and '" + name + "' is "
                    + a(at.name()) + ", which is no '" + wanted.name() + "'");
        }
        if (absent != null) {
            throw new SchemaValidationException(where + " names '" + name + "', and " + absent + ", so the name "
                    + "reaches no value");
        }
        return value;
    }

    /**
     * A slot whose {@code of} is a constructor holds a type's name, its path from the root, and the name is a member
     * or refused ({@link KindMembers}): the referent's value is of the slot's {@code of}. A value entry is refused as a
     * value, however many segments name it, and a type admits no further segment.
     */
    private void judgeMember(String where, String name, List<String> segments, SlotType slot,
                             Top referent, String entry) {
        String wants = where + " wants the name of a type whose value is of '" + slot.of() + "' (a member of '"
                + slot.name() + "'), and ";
        if (segments.size() > 1 && referent instanceof ValueEntry value) {
            throw new SchemaValidationException(wants + "'" + name + "' reaches into " + entry + ", which is "
                    + aValueNoType(value) + " -- and what a further segment selects in a value is a value too");
        }
        if (segments.size() > 1) {
            throw new SchemaValidationException(wants + "'" + name + "' goes on past " + entry + ", a type, which "
                    + "admits no further segment");
        }
        if (space.externs().membership(name, slot.of()).orElseGet(() -> KindMembers.isMember(name, slot.of(),
                merged::get, named -> TsonSchemaLinker.constructorOf(named, merged.get(named), declared),
                merged::get))) {
            return;
        }
        if (referent instanceof ValueEntry value) {
            throw new SchemaValidationException(wants + entry + " is " + aValueNoType(value));
        }
        String terminal = AliasChain.terminal(name, merged);
        throw new SchemaValidationException(wants + entry + " is an entry whose body is built by '"
                + TsonSchemaLinker.constructorOf(terminal, referent, declared).orElse("nothing") + "', which is no '"
                + slot.of() + "'");
    }

    /**
     * The type a dependent field of {@code record} has in the value {@code holder}: the one its sibling {@code sibling}
     * names there ([TSON-SCHEMA] §5.2), by the read path's rules ({@link DependentFieldReader}). The sibling's value is
     * its pin wherever it is written, and otherwise the value {@code holder} holds, or its default where it holds none.
     * Refused, opening with {@code naming}, where the sibling holds nothing or names no type a value can be read
     * against; {@code holder} is null where an earlier segment reached no value, and a sibling with no pin or default
     * then has no type to go on with, so the name is refused as reaching no value, in {@code unreached}'s words.
     */
    private String dependentType(String naming, RecordBody record, String sibling, Object holder, String unreached) {
        RecordField declared = record.fields().get(sibling);
        if (declared == null) {
            throw new IllegalStateException(naming + ", which the record does not declare; the linker refuses one");
        }
        Object held = null;
        if (declared.role() == FieldRole.FIXED) {
            held = declared.value().map(Token::text).orElse(null);
        } else if (holder != null) {
            held = holder instanceof TsonValue tree ? present(tree.get(sibling)) : fieldOf(holder, sibling, naming);
        }
        if (held == null && declared.role() == FieldRole.DEFAULT) {
            held = declared.value().map(Token::text).orElse(null);
        }
        if (held == null && holder == null) {
            throw new SchemaValidationException(unreached);
        }
        io.ltr8.tson.schema.meta.TypeExpr typed = DependentFieldReader.typeIn(held);
        if (typed == null) {
            throw new SchemaValidationException(naming + ", which the value does not hold, so the name has no type "
                    + "to go on through");
        }
        return switch (typeNamed(typed, merged)) {
            case DependentFieldReader.TypeNamed.Entry entry -> entry.name();
            case DependentFieldReader.TypeNamed.InPlace inline -> throw new SchemaValidationException(naming
                    + ", which holds the type written in place '" + inline.type().text() + "', and a name goes on "
                    + "through a value's declared type alone (§5.12)");
            case DependentFieldReader.TypeNamed.None none -> throw new SchemaValidationException(naming
                    + ", which holds " + none.held() + " -- so the name has no type to go on through");
        };
    }

    /**
     * What a sibling holding {@code named} types its dependent field by in the namespace
     * {@code merged}: the read path's rule ({@link DependentFieldReader#typeNamed}), and a value entry naming no type
     * either.
     */
    static DependentFieldReader.TypeNamed typeNamed(io.ltr8.tson.schema.meta.TypeExpr named, Map<String, Top> merged) {
        DependentFieldReader.TypeNamed typed = DependentFieldReader.typeNamed(named, merged::get);
        if (typed instanceof DependentFieldReader.TypeNamed.Entry entry
                && AliasChain.terminalDefinition(entry.name(), merged).orElse(null) instanceof ValueEntry value) {
            return new DependentFieldReader.TypeNamed.None("'" + named.text() + "', " + aValueNoType(value));
        }
        return typed;
    }

    /** What a value entry is, where a type is wanted: a value, which nothing can be typed by (§4.1). */
    static String aValueNoType(ValueEntry value) {
        return "a value of the type '" + value.type() + "' -- a value and not a type, so nothing can be typed by it";
    }

    /**
     * The type {@code definition} is a value of: a value entry's type, and otherwise the constructor that built the
     * body, its tag where that names a constructor and the kernel constructor the body's class mirrors where not.
     */
    private static Typed constructorOf(String tag, Top definition, Space space) {
        if (definition instanceof ValueEntry value) {
            return new Typed(space, value.type());
        }
        Typed source = new Typed(space, tag);
        Top constructor = source.definition();
        if (constructor != null && space.isConstructor(tag, constructor)) {
            return source;
        }
        return new Typed(space, ValueReaderFactoryRegistry.constructorNameOf(definition));
    }

    /**
     * The value {@code host}, a record value the resolver's read bound, holds at its field {@code field}, or {@code
     * null} where the field is not present in it; {@code naming} says where, as a message opens. Read through the
     * descriptor that bound it ({@link DataBindContext#getDescriptor(Class)} of the host's class, in the context the
     * read bound it under), by the field's wire name: the component the binding wrote the field to, whatever the
     * component is called, and the value inside an {@code Optional} component. Only a FIXED field may have no
     * component (the bind agreement {@code RecordBindReader} enforces), and its value is the schema's, which the host
     * does not hold.
     */
    private Object fieldOf(Object host, String field, String naming) {
        if (values == null) {
            throw new IllegalStateException(naming + " is a field of a record value, and this schema was linked with no "
                    + "bind context to read it through");
        }
        DataClass bound;
        try {
            bound = values.getDescriptor(host.getClass());
        } catch (DataBindException e) {
            throw new IllegalStateException(naming + " is a field of a record value bound as "
                    + host.getClass().getName() + ", which the bind context does not describe", e);
        }
        if (!(bound instanceof DataClassRecord record)) {
            throw new IllegalStateException(naming + " is a field of a record value, and the value is bound as "
                    + host.getClass().getName() + ", which is no record");
        }
        Integer index = record.fieldIndex().get(field);
        if (index == null) {
            throw new UnsupportedOperationException(naming + " is a FIXED field, which " + host.getClass().getName()
                    + " holds no component for -- its value is the schema's, and this library does not yet name a "
                    + "value through one");
        }
        DataClassField component = record.fields()[index];
        return component.isPresent(host) ? component.get(host) : null;
    }

    /**
     * The map a value of a namespace type holds: a {@link Namespace}'s entries, or the map the read built for a value
     * of a namespace type held under a key of another or in a record value's field, as the host's component holds it.
     */
    private static Map<?, ?> asMap(Object value, String reached) {
        if (value instanceof Namespace<?> namespace) {
            return namespace.entries();
        }
        if (value instanceof Map<?, ?> map) {
            return map;
        }
        throw new IllegalStateException("'" + reached + "' is a value of a namespace type, read as a "
                + value.getClass().getName() + " rather than a map");
    }

    /** A tree's value at a key or field, {@code null} where the tree holds none. */
    private static Object present(TsonValue value) {
        return value.isMissing() ? null : value;
    }

    /** The field of {@code record} whose declared name is {@code read} under {@code names}, or null for none. */
    private static String declaredField(RecordBody record, Family names, String read) {
        if (record.fields().containsKey(read)) {
            return read;
        }
        for (String declared : record.fields().keySet()) {
            if (names.names(read, declared)) {
                return declared;
            }
        }
        return null;
    }

    /** The value under the key that is {@code key} under {@code keys} of a namespace value, bound or held as a tree. */
    private static Optional<Object> keyed(Object value, Family keys, String key, String reached) {
        if (value instanceof TsonMap tree) {
            for (TsonMap.Entry entry : tree.entries()) {
                if (entry.key().asString().filter(held -> keys.names(key, held)).isPresent()) {
                    return Optional.ofNullable(present(entry.value()));
                }
            }
            return Optional.empty();
        }
        if (value instanceof TsonValue tree) {
            return Optional.ofNullable(present(tree.get(key)));
        }
        return keyed(asMap(value, reached), keys, key);
    }

    /** The keys a namespace value holds, as a message lists them. */
    private static String keysOf(Object value, String reached) {
        if (value instanceof TsonMap tree) {
            return tree.entries().isEmpty() ? "none" : String.join(", ", tree.entries().stream()
                    .map(entry -> entry.key().asString().orElse(String.valueOf(entry.key()))).toList());
        }
        return keysOf(asMap(value, reached));
    }

    /** The value under the key that is {@code key} under {@code keys}: a {@code String} key directly, any by its text. */
    private static Optional<Object> keyed(Map<?, ?> map, Family keys, String key) {
        if (map.containsKey(key)) {
            return Optional.ofNullable(map.get(key));
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (keys.names(key, String.valueOf(entry.getKey()))) {
                return Optional.ofNullable(entry.getValue());
            }
        }
        return Optional.empty();
    }

    private static String keysOf(Map<?, ?> map) {
        return map.isEmpty() ? "none" : String.join(", ", map.keySet().stream().map(String::valueOf).toList());
    }

    /** A type named with its article, as a message says it: {@code a 'method'}, {@code an 'interface'}. */
    private static String a(String typeName) {
        return ("aeiou".indexOf(typeName.charAt(0)) >= 0 ? "an '" : "a '") + typeName + "'";
    }

    /** A slot as an RFC 6901 pointer into the body, as a diagnostic path is written. */
    static String pointer(List<String> steps) {
        StringBuilder pointer = new StringBuilder();
        for (String step : steps) {
            pointer.append('/').append(step.replace("~", "~0").replace("/", "~1"));
        }
        return pointer.toString();
    }
}
