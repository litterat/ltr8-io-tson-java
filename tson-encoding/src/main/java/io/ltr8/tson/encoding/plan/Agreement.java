package io.ltr8.tson.encoding.plan;

import java.util.List;
import java.util.Objects;

/**
 * Whether a host class can carry what a schema type reads ({@link Agreements}), told apart without a {@code catch}.
 * A bind compile turns each into what it raises today, at the moment it raises it: a disagreement fails the compile
 * as a {@code BindMismatchException}; a position not judged is left to the read, where a value the class cannot take
 * is a {@code BIND_MISMATCH}. No answer is a gap of this library's, so none travels as {@code NOT_IMPLEMENTED}.
 */
public sealed interface Agreement {

    /** The class carries every value the type reads, as far as the position and every position below it go. */
    Agreement AGREES = new Agrees();

    /** The class carries what the type reads. */
    record Agrees() implements Agreement {
    }

    /**
     * The class cannot carry what the type reads, for {@code reasons}: each a sentence naming the position, the class
     * and the fix, in the order the positions are met.
     */
    record Disagrees(List<String> reasons) implements Agreement {

        public Disagrees {
            reasons = List.copyOf(reasons);
            if (reasons.isEmpty()) {
                throw new IllegalArgumentException("a disagreement has a reason");
            }
        }
    }

    /**
     * No claim either way: the compile leaves the position to the read, for {@code reason}. Never read as agreement.
     */
    record NotJudged(String reason) implements Agreement {

        public NotJudged {
            Objects.requireNonNull(reason, "reason");
        }
    }
}
