package io.ltr8.tson.base;

/**
 * A document asked for more than this processor's {@link io.ltr8.tson.base.policy.LimitsPolicy LimitsPolicy}
 * will spend -- [TSON-DATA] §9.1.
 *
 * <p><b>Not a parse error, and deliberately not a subclass of one.</b> {@code ParseException} says the
 * document is malformed, which is a verdict every processor reaching the same bytes would repeat; this says
 * only that <em>this</em> deployment declined, and another with a higher limit would read the same document
 * without complaint. Keeping the two apart in the type is what lets a facade route them to different {@link
 * Diagnostic.Code}s ({@link Diagnostic#ofLimitExceeded} against
 * {@code TsonDiagnostics.ofBaseSyntaxError}) rather than reporting a configured bound as a syntax
 * failure.
 *
 * <p><b>{@link #getMessage()} states what went wrong, never where</b> -- the same division {@code ParseException} makes, for
 * the same reason: the location is {@link #position()} , and a message
 * repeating it makes every renderer print it twice.
 */
public final class LimitExceededException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient SourcePosition position;
    private final int limit;
    private final String expected;
    private final String actual;

    /** A nesting depth past {@code limit}, refused at {@code position}. */
    public LimitExceededException(String message, int limit, SourcePosition position) {
        this(message, limit, "at most " + limit + " levels of nesting", "more than " + limit, position);
    }

    /**
     * A refusal past {@code limit}, whose {@code expected} and {@code actual} are fragments in {@code
     * AtomTypeException}'s vocabulary. {@code position} is null where the refusing code cannot know it, a library
     * reading an atom's text; the reader that handed it the text states it with {@link #at}.
     */
    public LimitExceededException(String message, int limit, String expected, String actual,
            SourcePosition position) {
        super(message);
        this.limit = limit;
        this.expected = expected;
        this.actual = actual;
        this.position = position;
    }

    /** This refusal at {@code position}, or this one itself where it already has a position. */
    public LimitExceededException at(SourcePosition position) {
        return this.position != null ? this : new LimitExceededException(getMessage(), limit, expected, actual,
                position);
    }

    /** Where the document crossed the limit, or null where nothing that refused it knew. */
    public SourcePosition position() {
        return position;
    }

    /** The bound that was crossed, so a caller can say what to raise without re-reading the policy. */
    public int limit() {
        return limit;
    }

    /** The bound, as a {@code Diagnostic}'s {@code expected} states it. */
    public String expected() {
        return expected;
    }

    /** What the document reached, as a {@code Diagnostic}'s {@code actual} states it. */
    public String actual() {
        return actual;
    }

    /**
     * The message plus its location -- what a stack trace prints, and the only place the two are joined.
     *
     * <p><b>Line and column, spelled here rather than delegated to the position.</b> Delegating would let
     * each encoding use its own reference vocabulary -- JSON says {@code position} where this says
     * {@code column}, matching JEP 540 -- but {@code Position}'s {@code toString()} is load-bearing
     * elsewhere and must stay the record default, so there is nothing to delegate to. A stack trace saying
     * {@code column} of a JSON document names the right number under a neighbouring format's word for it.
     */
    @Override
    public String toString() {
        return position == null ? super.toString()
                : super.toString() + " at line " + position.line() + ", column " + position.column();
    }
}
