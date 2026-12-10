package io.ltr8.internet;

import java.util.regex.Pattern;

/**
 * The pattern an engine matched an address with before {@link Mailbox}, kept as it was written: the oracle
 * {@link MailboxEquivalenceTest} holds the scanner to.
 */
final class LegacyMailboxPattern {

    private static final String ATEXT = "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final Pattern ADDR_SPEC = Pattern.compile(
            ATEXT + "(?:\\." + ATEXT + ")*@" + ATEXT + "(?:\\." + ATEXT + ")*");

    private LegacyMailboxPattern() {
    }

    static boolean matches(String text) {
        return ADDR_SPEC.matcher(text).matches();
    }
}
