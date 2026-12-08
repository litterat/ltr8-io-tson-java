package io.ltr8.tson.base.diagnostics;

import io.ltr8.unicode.identifier.ConfusableScope;

/**
 * [TSON-DATA] §8.2's look-alike rule in words -- stated once, for every scope it judges.
 *
 * <p><b>Not one family's rule</b>, which is why it sits beside {@link RecordDiagnostics} rather than inside it: a
 * record's field names, a map's keys, a set's elements and a schema's names are each a scope, so
 * {@link ArrayDiagnostics}, {@link MapDiagnostics}, the schemaless record reader and the linker all end their
 * refusal with this one clause.
 */
public final class ConfusableDiagnostics {

    private ConfusableDiagnostics() {
    }

    /** The clause naming both names of {@code collision}, the second as the offender, and the fix. */
    public static String readAlike(ConfusableScope.Collision collision) {
        return "'" + collision.second() + "' is confusable with '" + collision.first() + "' -- the two are different "
                + "names that read alike (UTS #39), so one of them must be renamed";
    }
}
