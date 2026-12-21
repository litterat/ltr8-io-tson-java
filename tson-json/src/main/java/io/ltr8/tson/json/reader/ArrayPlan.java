package io.ltr8.tson.json.reader;

import io.ltr8.tson.base.diagnostics.ArrayDiagnostics;
import io.ltr8.tson.json.JsonSchemaLocation;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.meta.EntryDisplayName;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;

import java.util.Optional;

/**
 * What an array or set's schema fixes, resolved once when the schema compiles: [TSON-JSON] §6.3's half that does
 * not depend on what the read builds. A mode's factory builds one, decides which reader the elements are read at,
 * and hands both to {@link ArrayReader}; bind mode keeps the plan to build the same position again for a
 * component's own collection class ({@link BindTargets}).
 *
 * <p><b>Sets share the wire form and differ only in what they refuse.</b> A set-typed position is the same JSON
 * array; duplicates under the element type's equality contract are validation errors at the repeated occurrence
 * ([TSON-SCHEMA] §7.5), and element order on the wire is meaningless. The resolved body's own {@code unique_items}
 * decides whether the duplicate check runs -- refinement never adds or removes a field, so there is no second shape.
 *
 * <p><b>Unique names are a naming scope.</b> Where the elements are unique -- a set, or any array marked so -- and
 * their type is an identifier family
 * ({@link #elementsAreNames}), no two may read alike ([TSON-SCHEMA] §11.4), as an identifier-keyed map's keys.
 */
record ArrayPlan(String displayName, JsonSchemaLocation schemaLocation, boolean voidableElements, boolean unique,
                 Optional<Long> minItems, Optional<Long> maxItems, JsonTypeReader<?> schemaElement,
                 ArrayDiagnostics rules, boolean elementsAreNames, AtomVocabulary atoms) {

    static ArrayPlan of(String name, Top definition, ValueReaderContext context) {
        ArrayBody body = (ArrayBody) definition;
        String displayName = EntryDisplayName.of(name, context.linked());
        return new ArrayPlan(displayName, context.locationOf(name),
                body.voidable(), body.uniqueItems(), body.minItems(), body.maxItems(),
                context.readers().resolve(body.elementType()), new ArrayDiagnostics(displayName),
                // A type written in place is a container, a tuple, a choice, a reference or a record, never an identifier
                // family.
                body.uniqueItems() && body.elementType() instanceof TypeRef element
                        && AliasChain.landed(context.linked(), element.name())
                        .map(terminal -> terminal.definition() instanceof IdentifierType)
                        .orElse(false),
                context.atoms());
    }
}
