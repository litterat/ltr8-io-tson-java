package io.ltr8.tson.policy.schema;

import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A script by the name policy.tn states it by, its UAX #24 property value alias. */
final class Scripts {

    private Scripts() {
    }

    /** Each combination's scripts by alias, sorted, so two policies admitting one combination state it alike. */
    static List<List<String>> names(List<Set<UnicodeScript>> combinations) {
        return combinations.stream().map(scripts -> scripts.stream().map(Scripts::alias).sorted().toList()).toList();
    }

    /**
     * {@code Latin}, {@code Old_Italic}: the JDK's constant is the alias upper-cased, so each segment is title-cased
     * back, and {@code SignWriting} is the one alias with a capital inside a segment.
     */
    static String alias(UnicodeScript script) {
        if (script == UnicodeScript.SIGNWRITING) {
            return "SignWriting";
        }
        StringBuilder alias = new StringBuilder();
        for (String segment : script.name().split("_")) {
            if (!alias.isEmpty()) {
                alias.append('_');
            }
            alias.append(segment.charAt(0)).append(segment.substring(1).toLowerCase(Locale.ROOT));
        }
        return alias.toString();
    }
}
