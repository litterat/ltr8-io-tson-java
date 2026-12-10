package io.ltr8.internet;

import io.ltr8.internet.HostSyntaxException.Reason;

/**
 * A host refused, as a value: what {@link HostName#judge} and {@link Host#judge} answer instead of throwing, so the
 * forms that do not throw build no exception, and the throwing ones build it from this.
 *
 * @param idnaViolation the IDNA2008 rule broken, or null
 * @param suggestsFix   whether the detail ends with the fix {@code HostName.suggestion} names, which is found only
 *                      for the exception, since finding it judges the text again
 */
record HostRefusal(Reason reason, int index, String detail, Idna.Violation idnaViolation, boolean suggestsFix) {

    HostRefusal(Reason reason, int index, String detail) {
        this(reason, index, detail, null, false);
    }

    HostRefusal(Reason reason, int index, String detail, Idna.Violation idnaViolation) {
        this(reason, index, detail, idnaViolation, false);
    }

    HostSyntaxException exception(String text) {
        return new HostSyntaxException(reason, index, suggestsFix ? detail + HostName.suggestion(text) : detail,
                idnaViolation, text);
    }
}
