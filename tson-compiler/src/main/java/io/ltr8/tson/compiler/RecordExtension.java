package io.ltr8.tson.compiler;

import io.ltr8.tson.schema.atom.AtomParsers;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.CompiledAtom;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.EntryFacts;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.EntryDisplayName;
import io.ltr8.tson.schema.meta.FamilySelectors;
import io.ltr8.tson.schema.meta.FieldGroup;
import io.ltr8.tson.schema.meta.FieldRole;
import io.ltr8.tson.schema.meta.ParametricEntry;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordExtensionType;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.compiler.reader.ValueIdentity;
import io.ltr8.tson.compiler.resolver.AliasChain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;

/**
 * What each {@code record.extension} member obliges, checked over the linked closure ([TSON-SCHEMA] §5.2, §5.8,
 * §5.9). The peer of {@link ChoiceDisjointness}, and a checker rather than a derivation: the fact is written by
 * the author's mark and lowered by the resolver, and what is left is whether the rest of the closure agrees with
 * it.
 *
 * <p><b>Why here and not at resolution.</b> Every rule below needs a namespace the declaration does not have.
 * FINAL constrains whoever composes onto it, which may be another schema; the family rules range over {@code
 * subtypes}, which nothing populates until linking; and a discriminator field's type has to be followed to the
 * end of its alias chain. What <em>is</em> local is settled before: two marks on one declaration, or a mark before
 * anything but a record definition, is a parse error (§12.1).
 *
 * <p><b>A selector implies {@code abstract}, and states the dispatch by itself.</b> A field written
 * {@code =?} says its members pin it, so the record is the base they are selected from and has no values of
 * its own -- which the declaration must say, since instantiability is not derivable from a field. Whether the
 * family is tag-dispatched or member-dispatched is *not* a second mark: it is whether any field carries the
 * spelling, read off the body the way {@code choice.disjoint} is.
 *
 * <p><b>Extending a family is a declaration.</b> A family's members are open across schemas (§3.3.4), so a
 * member changes what every position typed by its base does, in every schema that imports it; and a member is
 * something a read reports, a tag names (§6.1.5) and a binding maps, all by name. An application at a use site
 * whose record in place would be a member is refused before linking ({@code ParametricMaterialiser}), so every
 * member this checks is a declaration.
 */
final class RecordExtension {

    /**
     * One problem, and the entry it is reported against: one this schema declares, or {@code ""}, the schema itself,
     * for what its imports brought together.
     */
    record Violation(String entry, String message) {
    }

    private RecordExtension() {
    }

    /**
     * Every violation the closure shows, in a stable order. {@code localNames} is what this schema may be
     * blamed for: an imported entry was judged when its own schema linked, and reporting it here would stamp
     * this schema's identity on another document's mistake.
     *
     * <p><b>Every family in the closure is judged</b>, not only one with a part declared here. Two schemas
     * that each link cleanly can each add a member to one imported family, and a schema importing both holds a
     * family neither did: its merge is what put the two members together, so a collision between them is this
     * schema's, reported against the schema itself ({@code ""}) and naming where each member came from. A
     * collision inside one import cannot reach here, since that import was refused when it linked.
     */
    static List<Violation> check(CompiledAtoms atoms, Map<String, Top> merged, Map<String, EntryFacts> facts,
                                 Map<String, ApplyBody> applications, Set<String> localNames,
                                 Map<String, String> origins, Map<String, Normalization> enumForms) {
        List<Violation> violations = new ArrayList<>();
        for (String name : localNames) {
            Top def = merged.get(name);
            if (def instanceof RecordBody record) {
                checkDeclaration(atoms, name, def, record, merged, facts,
                        appliesParametric(name, merged, applications), violations);
            }
        }
        for (Map.Entry<String, Top> entry : merged.entrySet()) {
            Top def = entry.getValue();
            if (def instanceof RecordBody && FamilySelectors.dispatchesOnMembers(def)) {
                checkFamily(atoms, entry.getKey(), def, merged, facts, applications, localNames, origins, enumForms,
                        violations);
            }
        }
        return violations;
    }

    // ── The declaration's own obligations ────────────────────────────────

    private static void checkDeclaration(CompiledAtoms atoms, String name, Top def, RecordBody record,
                                          Map<String, Top> merged, Map<String, EntryFacts> facts,
                                          boolean appliesParametric, List<Violation> violations) {
        checkNothingComposesOntoFinal(name, def, merged, facts, violations);

        // The *names* this declaration states, never fields resolved from its members: which fields a family
        // dispatches on is the base's own statement (§5.2). It needs no inherited-selector exemption either: a
        // member states no discriminators of its own. A parametric record's are judged at its declaration (§5.10):
        // a selector's type names no parameter, so every application states the same selectors, and an application
        // declared under a name repeats its head's verdict.
        List<String> declared = record.discriminators();
        if (declared.isEmpty() || record.extension() != RecordExtensionType.ABSTRACT || appliesParametric) {
            return;
        }
        SequencedMap<String, RecordField> selectors = FamilySelectors.of(def);
        for (String selector : declared) {
            RecordField field = selectors.get(selector);
            if (field != null) {
                checkDiscriminatorField(atoms, name, selector, field, record.groups(), merged, facts, violations);
            }
        }
    }

    /** Whether {@code name} is a declared application of a parametric record, past its head's alias hops. */
    private static boolean appliesParametric(String name, Map<String, Top> merged,
                                             Map<String, ApplyBody> applications) {
        ApplyBody application = applications.get(name);
        return application != null && ParametricEntry.isParametric(
                merged.get(AliasChain.terminal(application.head().name(), merged)));
    }

    /**
     * §5.9's subtraction leaves the chain empty and adds no IS-A edge, which is the only thing FINAL
     * constrains, so a subtracted record is not refused here: the one operation §5.9 admits against a final type
     * names no parent at all.
     */
    private static void checkNothingComposesOntoFinal(String name, Top def,
                                                      Map<String, Top> merged,
                                                      Map<String, EntryFacts> facts,
                                                      List<Violation> violations) {
        for (String supertype : TypeChain.supertypesOf(def)) {
            Top target = merged.get(AliasChain.terminal(supertype, merged));
            if (target instanceof RecordBody parent
                    && parent.extension() == RecordExtensionType.FINAL) {
                violations.add(new Violation(name, "'" + name + "' names '" + supertype + "' as a supertype, "
                        + "but '" + supertype + "' is final and admits none -- composition is refused, in the "
                        + "declaring schema and in any that imports it. Subtraction is not: §5.9 empties the chain "
                        + "and adds no IS-A edge, which is the only thing final constrains (§5.2, §5.9)"));
            }
        }
    }

    /**
     * §5.2's own rule for a field carrying a value, applied to a field that carries none. The base declares
     * the discriminator unpinned -- a restatement never changing a pin (§5.8), it cannot pin what its subtypes
     * each pin differently -- so nothing else asks whether its type could hold a pin at all, and a family whose
     * selector is a record would be discovered only by the subtypes failing one at a time.
     */
    private static void checkDiscriminatorField(CompiledAtoms atoms, String name, String fieldName, RecordField field,
            List<FieldGroup> groups, Map<String, Top> merged, Map<String, EntryFacts> facts,
                    List<Violation> violations) {
        // Group membership is checked first and alone: §5.11 forces a member optional, so the state rule
        // would fire too and report the symptom beside the cause. One mistake, one verdict.
        if (groups.stream().anyMatch(group -> group.hasMember(fieldName))) {
            violations.add(new Violation(name, "'" + name + "': discriminator field '" + fieldName
                    + "' is a member of a field group, whose members are mutually exclusive and uniformly "
                    + "optional (§5.11) -- so a conforming value may leave it out, and a selector that may be "
                    + "absent selects nothing. Declare it beside the group instead"));
        } else if (field.optional() || field.voidable() || field.role() != FieldRole.FREE) {
            violations.add(new Violation(name, "'" + name + "': discriminator field '" + fieldName
                    + "' is " + field.describe() + ", and must be required -- an optional selector leaves a value "
                    + "with nothing to dispatch on, and a pinned or defaulted one fixes in the base what each "
                    + "subtype has to state differently (§5.2, §5.8)"));
        }
        Optional<AtomType<?>> parser = parserFor(atoms, field, merged, facts);
        if (parser.isEmpty()) {
            violations.add(new Violation(name, "'" + name + "': discriminator field '" + fieldName
                    + "' is declared '" + field.type().text() + "', which is not an atom or an enum -- a "
                    + "subtype pins it with a bare token (§12.1), so a type no token denotes has no pin to be "
                    + "told apart by (§5.2)"));
        }
    }

    // ── The family's obligations, over the closure ───────────────────────

    private static void checkFamily(CompiledAtoms atoms, String base, Top def, Map<String, Top> merged,
            Map<String, EntryFacts> facts,
            Map<String, ApplyBody> applications, Set<String> localNames, Map<String, String> origins,
            Map<String, Normalization> enumForms, List<Violation> violations) {
        // The same derivation the dispatchers read, never a second filter over the fields: a check that
        // decided "which fields select" differently from the read could pass a family no reader can place.
        SequencedMap<String, RecordField> selectors = FamilySelectors.of(def);
        if (selectors.isEmpty()
                || selectors.values().stream().anyMatch(f -> parserFor(atoms, f, merged, facts).isEmpty())) {
            return; // already reported against the base, and a pin has nothing to be read at
        }
        Map<List<Object>, String> seen = new LinkedHashMap<>();
        for (String subtype : new LinkedHashSet<>(TypeChain.subtypesOf(def))) {
            Top sub = merged.get(subtype);
            // Only a record is a member.
            if (!(sub instanceof RecordBody record)) {
                continue;
            }
            List<Object> pins = pinsOf(atoms, base, subtype, selectors, record, merged, facts, localNames, enumForms,
                    violations);
            if (pins == null) {
                continue;
            }
            String collision = seen.putIfAbsent(pins, subtype);
            if (collision != null) {
                boolean merge = !localNames.contains(subtype) && !localNames.contains(collision);
                String blamed = localNames.contains(subtype) ? subtype : localNames.contains(collision) ? collision : "";
                violations.add(new Violation(blamed, "'" + shown(subtype, merged, facts, applications) + "' and '"
                        + shown(collision, merged, facts, applications)
                        + "' pin the discriminator" + (selectors.size() > 1 ? "s" : "") + " of '" + base
                        + "' to the same "
                        + describe(selectors, pins) + " -- two subtypes a value cannot tell apart, so the "
                        + "family's mapping is not a function. "
                        + (merge ? "Each is declared by a schema this one imports ('" + origins.get(subtype)
                                + "' and '" + origins.get(collision) + "'), and importing both is what puts them in "
                                + "one family. " : "")
                        + "Pins are compared as values and not as tokens, so `= 255` and `= 0xFF` are one pin "
                        + "(§4.3) and `= 1` and `= 1.0` are one (§5.5)"));
            }
        }
    }

    /**
     * A member named the way the author wrote it, the rule a reader's own messages follow: its declared name,
     * and for an entry with no source position the form or the application its key records.
     */
    private static String shown(String name, Map<String, Top> merged, Map<String, EntryFacts> facts,
                                Map<String, ApplyBody> applications) {
        Top definition = merged.get(name);
        return definition == null ? name : EntryDisplayName.of(name, definition,
                facts.getOrDefault(name, EntryFacts.NONE), Optional.ofNullable(applications.get(name)),
                merged::get, other -> facts.getOrDefault(other, EntryFacts.NONE),
                other -> Optional.ofNullable(applications.get(other)));
    }

    /**
     * One subtype's pins in the base's declaration order, or {@code null} where the subtype does not pin them
     * all -- reported, and left out of the distinctness comparison, a partial tuple being no key.
     *
     * <p><b>Read at the base's declared type</b>, which [TSON-JSON] §6.1.5 makes the dispatch rule: the base's
     * types are the one set known before a subtype is selected, so distinctness has to be judged in the same
     * terms a decoder will compare in. A subtype narrowing the field narrows a subset of that type.
     */
    private static List<Object> pinsOf(CompiledAtoms atoms, String base, String subtype,
                                       SequencedMap<String, RecordField> selectors,
                                       RecordBody record, Map<String, Top> merged,
                                       Map<String, EntryFacts> facts, Set<String> localNames,
                                       Map<String, Normalization> enumForms,
                                       List<Violation> violations) {
        List<Object> pins = new ArrayList<>(selectors.size());
        for (Map.Entry<String, RecordField> selector : selectors.entrySet()) {
            RecordField pinned = record.fields().get(selector.getKey());
            if (pinned == null || pinned.role() != FieldRole.FIXED || pinned.value().isEmpty()) {
                if (localNames.contains(subtype)) {
                    violations.add(new Violation(subtype, "'" + subtype + "' is a subtype of the sealed '"
                            + base + "' but does not pin its discriminator '" + selector.getKey() + "' -- every "
                            + "member of a sealed family states its own value for each selector, with `= `, "
                            + "and it is those values a position typed '" + base + "' dispatches on. "
                            + (pinned == null ? "The field is not restated here."
                                    : "It is " + pinned.describe() + " here, and a default is omissible so it "
                                            + "cannot dispatch.") + " (§5.2, §5.8)"));
                }
                return null;
            }
            Object value = decode(atoms, selector.getValue(), pinned.value().get(), merged, facts, enumForms);
            if (value == null) {
                return null; // the pin is not a value of the declared type -- checkFieldValue's verdict
            }
            pins.add(ValueIdentity.of(atoms.vocabulary(), value));
        }
        return pins;
    }

    private static Object decode(CompiledAtoms atoms, RecordField selector, Token pin, Map<String, Top> merged,
                                 Map<String, EntryFacts> facts, Map<String, Normalization> enumForms) {
        Optional<AtomType<?>> parser = parserFor(atoms, selector, merged, facts, enumForms);
        try {
            return parser.get().read(pin.text());
        } catch (AtomTypeException notThisType) {
            return null;
        }
    }

    /** The parser for a field's type at the end of its alias chain, empty where nothing reads a token. */
    private static Optional<AtomType<?>> parserFor(CompiledAtoms atoms, RecordField field, Map<String, Top> merged,
            Map<String, EntryFacts> facts) {
        return parserFor(atoms, field, merged, facts, Map.of());
    }

    /** {@link #parserFor(CompiledAtoms, RecordField, Map, Map)}, an enum selector matching in its name type's form. */
    private static Optional<AtomType<?>> parserFor(CompiledAtoms atoms, RecordField field, Map<String, Top> merged,
            Map<String, EntryFacts> facts, Map<String, Normalization> enumForms) {
        String terminal;
        Top target;
        switch (field.type()) {
            case TypeRef reference -> {
                terminal = AliasChain.terminal(reference.name(), merged);
                target = merged.get(terminal);
            }
            // A type written in place is read by its own body; only a reference among them reads a token.
            case TypeInline inline -> {
                terminal = "";
                target = inline.of();
            }
            default -> {
                return Optional.empty(); // a dependent field, or an application a resolution has not closed
            }
        }
        if (target == null || ParametricEntry.isParametric(target) || target instanceof Alias) {
            return Optional.empty();
        }
        if (target instanceof RefBody reference && !reference.namesTypes()) {
            // A value's name: the pins compare by the name, and what each reaches is checkFieldValue's to judge.
            return AtomParsers.inSchemaDocument(reference);
        }
        return atoms.forType(target, enumForms.getOrDefault(terminal, Normalization.NONE)).map(CompiledAtom::parser);
    }

    /** The colliding pin, named the way an author reads it: one value, or the tuple the selectors form. */
    private static String describe(SequencedMap<String, RecordField> selectors, List<Object> pins) {
        if (selectors.size() == 1) {
            return "value " + pins.get(0);
        }
        StringBuilder rendered = new StringBuilder("combination (");
        int i = 0;
        for (String selector : selectors.keySet()) {
            rendered.append(i == 0 ? "" : ", ").append(selector).append(": ").append(pins.get(i));
            i++;
        }
        return rendered.append(")").toString();
    }
}
