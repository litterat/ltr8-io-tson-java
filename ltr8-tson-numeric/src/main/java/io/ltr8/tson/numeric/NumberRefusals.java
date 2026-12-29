package io.ltr8.tson.numeric;

import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;

/** The sentences every numeric family refuses a value's length, its bounds and its step in. */
final class NumberRefusals {

    /** The subject of a live parser's write refusal, which names no value. */
    static final String WRITTEN = "the value written";

    private NumberRefusals() {
    }

    /** {@code subject}'s refusal by {@code constraint}, whose figure is {@code bound}. */
    static AtomValidationException bound(String subject, Constraint constraint, Object bound) {
        return switch (constraint) {
            case MIN -> new AtomValidationException(subject + " is less than the minimum " + bound, ">= " + bound);
            case EXCLUSIVE_MIN -> new AtomValidationException(subject + " must be strictly greater than " + bound,
                    "> " + bound);
            case MAX -> new AtomValidationException(subject + " is greater than the maximum " + bound, "<= " + bound);
            case EXCLUSIVE_MAX -> new AtomValidationException(subject + " must be strictly less than " + bound,
                    "< " + bound);
            case MULTIPLE_OF -> new AtomValidationException(subject + " is not a multiple of " + bound,
                    "a multiple of " + bound);
            case MIN_LENGTH, MAX_LENGTH, REFUSE_OVERFLOW, MAX_INTEGER_DIGITS, REFUSE_SUBNORMAL, REFUSE_NEGATIVE_ZERO,
                    SIZE -> throw new IllegalStateException(constraint + " is no bound");
        };
    }

    /** A text past the most a policy may state, the only length a family's format is given. */
    static RuntimeException length(String family, Constraint constraint, long bound) {
        return constraint == Constraint.MAX_LENGTH ? LengthRefusal.of("number", bound)
                : new IllegalStateException(constraint + " refused " + family + " with no such option");
    }
}
