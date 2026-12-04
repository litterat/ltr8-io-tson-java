package io.ltr8.tson.json.reader;

import io.ltr8.tson.base.diagnostics.TupleDiagnostics;
import io.ltr8.tson.json.JsonSchemaLocation;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.meta.EntryDisplayName;
import io.ltr8.tson.schema.meta.TupleBody;
import io.ltr8.tson.schema.meta.TypeExpr;
import io.ltr8.tson.schema.meta.Top;

/**
 * What a tuple's schema fixes, resolved once when the schema compiles: [TSON-JSON] §6.4's half that does not
 * depend on what the read builds -- the arity, each position's state and schema reader, and the diagnostics. A
 * mode's factory decides which reader each position is read at and hands both to {@link TupleReader}; bind mode
 * keeps the plan to build the same position again for a component's own tuple class ({@link BindTargets}).
 */
record TuplePlan(String displayName, JsonSchemaLocation schemaLocation, boolean[] voidable,
                 JsonTypeReader<?>[] schemaSlots, TupleDiagnostics rules, TypeExpr[] elementTypes) {

    static TuplePlan of(String name, Top definition, ValueReaderContext context) {
        TupleBody body = (TupleBody) definition;
        int arity = body.elements().size();
        boolean[] voidable = new boolean[arity];
        JsonTypeReader<?>[] slots = new JsonTypeReader<?>[arity];
        TypeExpr[] types = new TypeExpr[arity];
        for (int i = 0; i < arity; i++) {
            voidable[i] = body.elements().get(i).voidable();
            types[i] = body.elements().get(i).elementType();
            slots[i] = context.readers().resolve(body.elements().get(i).elementType());
        }
        String displayName = EntryDisplayName.of(name, context.linked());
        return new TuplePlan(displayName, context.locationOf(name), voidable, slots,
                new TupleDiagnostics(displayName, arity), types);
    }

    int arity() {
        return schemaSlots.length;
    }
}
