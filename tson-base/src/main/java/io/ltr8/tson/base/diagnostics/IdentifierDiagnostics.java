package io.ltr8.tson.base.diagnostics;

import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.unicode.identifier.Violation;

/**
 * A name an identifier profile refuses, in TSON's words -- stated once, for the grammar, the identifier atom, a
 * profile's members and the restricted-character rule. The library's refusals hold nothing of the text they refused;
 * a name is schema or document data, which TSON quotes, and names the refused character by its code point because
 * much of what is refused is invisible. Why it is refused is the profile's {@link IdentifierProfile#explain}.
 */
public final class IdentifierDiagnostics {

    private IdentifierDiagnostics() {
    }

    /** {@code violation}, which {@code profile} found in {@code text}. */
    public static String violation(String text, Violation violation, IdentifierProfile profile) {
        return switch (violation.rule()) {
            case EMPTY -> "an identifier may not be empty";
            case NOT_NORMALIZED -> "'" + text + "' " + profile.explain(Violation.Rule.NOT_NORMALIZED, -1);
            default -> refused(text, violation.rule(), violation.codePoint(), violation.index(), profile);
        };
    }

    /**
     * {@code text} refused under {@code rule} at {@code index}, where {@code codePoint} stands: the text quoted, the
     * character by its code point, and why.
     */
    public static String refused(String text, Violation.Rule rule, int codePoint, int index,
                                 IdentifierProfile profile) {
        if (rule == Violation.Rule.EMPTY) {
            return "an identifier may not be empty";
        }
        return "'%s': U+%04X at index %d %s".formatted(text, codePoint, index, profile.explain(rule, codePoint));
    }
}
