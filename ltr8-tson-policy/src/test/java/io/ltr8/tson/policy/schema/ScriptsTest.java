package io.ltr8.tson.policy.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.Character.UnicodeScript;
import org.junit.jupiter.api.Test;

class ScriptsTest {

    /** policy.tn states a script by its UAX #24 alias, never the JDK's upper-cased constant. */
    @Test
    void aScriptIsWrittenAsItsUnicodeAliasAndReadsBack() {
        assertEquals("Latin", Scripts.alias(UnicodeScript.LATIN));
        assertEquals("Old_Italic", Scripts.alias(UnicodeScript.OLD_ITALIC));
        assertEquals("SignWriting", Scripts.alias(UnicodeScript.SIGNWRITING));
        for (UnicodeScript script : UnicodeScript.values()) {
            assertEquals(script, UnicodeScript.forName(Scripts.alias(script)), script::name);
        }
    }
}
