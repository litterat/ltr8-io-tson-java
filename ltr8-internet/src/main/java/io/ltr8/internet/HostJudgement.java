package io.ltr8.internet;

import io.ltr8.internet.HostSyntaxException.Reason;

/**
 * A host refused, worded: what {@link HostName#judge} leaves where it is asked for words, and {@link Host}'s reading
 * answers given {@link #WORDS} for its refusal. Only a refusal that is worded builds one; the others answer the
 * reason and index alone.
 *
 * @param idnaViolation the IDNA2008 rule broken, or null
 * @param suggestsFix   whether the detail ends with the fix {@code HostName.suggestion} names, which is found only
 *                      for the exception, since finding it judges the text again
 */
record HostJudgement(Reason reason, int index, String detail, Idna.Violation idnaViolation, boolean suggestsFix) {

    /** The refusal that asks {@link Host}'s reading for its words. */
    static final Object WORDS = new Object();

    HostJudgement at(int moved) {
        return new HostJudgement(reason, moved, detail, idnaViolation, suggestsFix);
    }

    /** The detail as the exception carries it: with the fix where there is one, {@code text} the text refused. */
    String detail(String text) {
        return suggestsFix ? detail + HostName.suggestion(text) : detail;
    }
}
