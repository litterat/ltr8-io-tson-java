package io.ltr8.tson.json.reader;

import io.ltr8.tson.encoding.atom.AtomReads;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.base.diagnostics.MapDiagnostics;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.tson.json.JsonSchemaLocation;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.EntryDisplayName;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.meta.MapBody;
import io.ltr8.tson.schema.meta.Top;

import java.lang.invoke.MethodHandle;
import java.util.Optional;

/**
 * What a map's schema fixes, resolved once when the schema compiles: [TSON-JSON] §6.4's half that does not depend
 * on what the read builds -- which of the two forms the map takes, the entry value's state and reader, whether
 * entry order is part of the value, the size facets, and the diagnostics. A mode's factory decides the readers
 * and hands them to the form's loop ({@link MapObjectReader}, {@link MapPairsReader}); bind mode keeps the plan
 * to build the same position again for a component's own map class ({@link BindTargets}).
 *
 * <p><b>The form is selected by the schema -- by {@code K}, never by inspecting the value -- and it is therefore
 * selected once, here.</b> That is §4.1's rule taken literally: an object is one syntax for a record and a map
 * both, so a decoder that decided per value would be reading speculatively.
 * <ul>
 *   <li><b>Object form</b> -- when {@code K} resolves to a type whose parsing contract reads token content: every
 *       atom family, every enum, and {@code meta.identifier}. A JSON object, each member name a key token faced to
 *       {@code K}'s own contract ({@link #keyAtom}).</li>
 *   <li><b>Pairs form</b> -- when {@code K} is anything else, the compound keys [TSON-DATA] §2.6 admits. A JSON
 *       array of two-element arrays, each key read at {@code K}'s reader ({@link #schemaKey}), and so without a
 *       discrimination class ([TSON-SCHEMA] §5.4, §8.3).</li>
 * </ul>
 *
 * <p><b>The three mean nothing at a map position</b> (§3.2): keys are data, not names, so {@code "$import"} under
 * {@code {text => text}} is an ordinary key. §8.3.1's escape is for a map standing as a choice variant, and
 * belongs to the choice reader.
 *
 * <p>{@code namespace} is the namespace type a value read here is a value of, which a component holding a {@code
 * Namespace} wraps the map in ({@link BindTargets}); null for a map that is no namespace.
 */
record MapPlan(String displayName, JsonSchemaLocation schemaLocation, boolean voidableValues, boolean ordered,
               Optional<Long> minItems, Optional<Long> maxItems, RuntimeAtom<?, ?> keyAtom,
               JsonTypeReader<?> schemaKey, JsonTypeReader<?> schemaValue, MapDiagnostics rules,
               IdentifierProfile keyProfile, String namespace, AtomVocabulary atoms) {

    static MapPlan of(String name, Top definition, ValueReaderContext context) {
        MapBody body = (MapBody) definition;
        // The name the author wrote, or, for an entry no source was read for, its form: `{text => int32}`.
        String displayName = EntryDisplayName.of(name, context.linked());
        AliasChain.Landed key = landed(context.linked(), body.keyType().name());
        RuntimeAtom<?, ?> keyAtom = scalarKeyAtom(key).orElse(null);
        String terminal = context.linked().terminal(name);
        return new MapPlan(displayName, context.locationOf(name),
                body.voidable(), body.ordered(), body.minItems(), body.maxItems(), keyAtom,
                keyAtom == null ? context.readers().resolve(body.keyType().name()) : null,
                context.readers().resolve(body.valueType()), new MapDiagnostics(displayName),
                keyProfile(context.linked(), body.keyType().name()),
                context.linked().namespace(terminal).isPresent() ? terminal : null, context.atoms());
    }

    /**
     * Whether the keys are names: {@code K} is an identifier family, so each key meets §8.2's per-name rules
     * under {@link #keyProfile} and the key set is one naming scope ([TSON-SCHEMA] §11.4). Such a map always
     * takes the object form, an identifier being an atom.
     */
    boolean keysAreNames() {
        return keyProfile != null;
    }

    /** {@code K}'s identifier profile when it is an identifier family, else {@code null}. */
    private static IdentifierProfile keyProfile(TsonSchema linked, String keyTypeName) {
        return AliasChain.landed(linked, keyTypeName)
                .map(terminal -> terminal.definition() instanceof IdentifierType identifier
                        ? identifier.profile() : null)
                .orElse(null);
    }

    /** Whether this map takes the object form. */
    boolean objectForm() {
        return keyAtom != null;
    }

    /**
     * Whether {@code body} takes the object form -- [TSON-SCHEMA] §5.4 asks the same question to give a map its
     * discrimination class, so a map in pairs form has none.
     */
    static boolean isObjectForm(TsonSchema linked, MapBody body) {
        return scalarKeyAtom(landed(linked, body.keyType().name())).isPresent();
    }

    /**
     * {@code K}'s own atom when {@code K} is a type a single scalar token denotes -- §6.4's test for the object
     * form, and the same line [TSON-SCHEMA] §5.2 draws for value modifiers. Empty for every other {@code K}, which
     * takes the pairs form. The kernel's {@code value} and {@code void} fall to pairs by having no atom rather than
     * by being listed: neither has a content grammar for a key token to face.
     */
    private static Optional<RuntimeAtom<?, ?>> scalarKeyAtom(AliasChain.Landed key) {
        // A key type that is an extern is the target's, its atom and its enum's form the foreign schema's (§5.13).
        return key.definition() instanceof Atom ? AtomReads.atomOf(key.name(), key.definition(), key.in())
                : Optional.empty();
    }

    /**
     * A {@link MapObjectReader}'s key read as {@code target}, or null for the atom's natural one.
     *
     * @throws AtomBindException where the key's atom reads nothing that reaches {@code target}
     */
    MethodHandle keyRead(Class<?> target) throws AtomBindException {
        return AtomReads.bound(keyAtom, target);
    }

    private static AliasChain.Landed landed(TsonSchema linked, String keyTypeName) {
        return AliasChain.landed(linked, keyTypeName).orElseThrow(() ->
                new IllegalStateException("'" + keyTypeName + "' does not resolve -- linking should have refused it"));
    }
}
