package io.ltr8.net;

import io.ltr8.net.HostSyntaxException.Reason;

/**
 * A host refused, as a value: what {@link HostName#judge} and {@link Host#judge} answer instead of throwing, so the
 * forms that do not throw build no exception, and the throwing ones build it from this.
 *
 * @param idnaViolation the IDNA2008 rule broken, or null
 */
record HostRefusal(Reason reason, int index, String detail, Idna.Violation idnaViolation) {

    HostRefusal(Reason reason, int index, String detail) {
        this(reason, index, detail, null);
    }

    HostSyntaxException exception(String text) {
        return new HostSyntaxException(reason, index, detail, idnaViolation, text);
    }
}
