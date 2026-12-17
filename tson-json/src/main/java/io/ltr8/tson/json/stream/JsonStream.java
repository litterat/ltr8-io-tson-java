package io.ltr8.tson.json.stream;

import io.ltr8.tson.base.io.ByteSource;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.tson.base.ParseException;
import io.ltr8.tson.json.JsonPosition;
import io.ltr8.tson.json.lexer.JsonLexer;
import io.ltr8.tson.json.lexer.JsonTokenType;

import java.util.NoSuchElementException;

/**
 * RFC 8259's structural grammar over a {@link JsonLexer}, as a lazy pull-based {@link JsonEventSource}.
 *
 * <p>The only thing in this module that walks source text: it reduces tokens into {@link JsonEvent}s
 * and holds nothing but a frame stack, so memory held at any point is proportional to nesting depth
 * rather than to document size. The layers above -- the tree, the binding reader, and the
 * schema-directed decode of [TSON-JSON] §5-§8 -- consume events and hold no grammar of their own.
 *
 * <p><b>No token lookahead at all.</b> JSON's grammar is LL(1) on already-lexed tokens and never needs
 * a pushback: after <code>{</code> the next token is either <code>}</code> or a member name and
 * consuming it decides which; after a value it is either a separator or a closer. That is a real
 * difference from {@code TsonDataStream}, which spends two tokens of lookahead on the
 * record-versus-map brace idiom -- an ambiguity JSON does not have because it does not draw the
 * distinction at all. The one event of lookahead {@link #peek()} offers is a produced event held back,
 * not a token.
 *
 * <p><b>Grammar only, per §3.1's layering.</b> Three things this deliberately does not do:
 *
 * <ul>
 * <li><b>It does not dedupe member names.</b> §3.1 makes a repeat an error whose <em>category</em>
 *     follows the position's type -- a resolver error at record positions, a validation error where
 *     only the declared key type relates the pair -- which is a fact no grammar layer holds. The tree
 *     applies the rule where JEP 540 does, and the schema-directed decode applies it with a category.
 * <li><b>It does not interpret a value.</b> A number is its source lexeme (§5.3), a string is its
 *     decoded content, and {@code null} is a JSON value rather than the void sentinel -- §7 turns it
 *     into one, at a typed position, which this layer has none of.
 * <li><b>It gives no member name a meaning.</b> §3.2's three annotation members mean something where an object
 *     is read as a record or an annotation object, which is a question about the position's type.
 * </ul>
 *
 * <p><b>Nesting depth is bounded here</b> ([TSON-JSON] §10.1), because this is the one place every
 * container is opened -- so a refusal lands before any consumer descends, which matters because every
 * consumer of this stream recurses where the stream itself iterates. The bound arrives as an {@code
 * int} rather than as a policy object because a stream needs one number, not a policy -- but the number
 * and the refusal are the processor's, not this encoding's: §10.1 makes the bound [TSON-DATA] §9.1's
 * policy "in JSON clothing, and the same policy applies with the same defaults", so this counts against
 * {@link LimitsPolicy}'s own default and refuses with {@link LimitExceededException}, the same
 * type the text encoding refuses with. A second default or a second exception would be a second answer to
 * one question.
 *
 * <p>Not thread-safe; single-use over one source.
 */
public final class JsonStream implements JsonEventSource {

    private final JsonLexer lexer;
    private final int maxDepth;
    private final int maxNumericLiteralLength;

    /** §8.2's token surface, or {@code null} where a read named none -- see {@link #checkTokenPolicy}. */
    private TokenPolicy tokenPolicy;
    private DiagnosticsReceiver tokenPolicyReceiver;

    /**
     * One entry per open container, deepest last: {@code true} for an object, {@code false} for an
     * array. That single bit is the whole of a frame -- JSON containers carry no other state, where a
     * TSON frame has to remember whether a brace resolved to a record or a map and how far its own
     * lookahead reached. Grown on demand rather than sized from {@link #maxDepth}, which a caller may
     * legitimately set far above any depth the document reaches.
     */
    private boolean[] frames = new boolean[16];
    private int depth;

    private State state = State.ROOT_VALUE;

    /** The event {@link #peek()} produced and {@link #next()} has not yet handed out. */
    private JsonEvent lookahead;

    /** Where the grammar is, between events. */
    private enum State {
        /** The document's one value is due. */
        ROOT_VALUE,
        /** Just after <code>{</code>: a member name or <code>}</code>. */
        OBJECT_FIRST_MEMBER,
        /** Just after a member separator: a member name, and no <code>}</code> -- JSON has no trailing comma. */
        OBJECT_MEMBER,
        /** A member's value is due, its name and {@code :} consumed. */
        OBJECT_VALUE,
        /** A member's value is complete: {@code ,} or <code>}</code>. */
        OBJECT_SEPARATOR,
        /** Just after {@code [}: a value or {@code ]}. */
        ARRAY_FIRST_ELEMENT,
        /** Just after an element separator: a value, and no {@code ]}. */
        ARRAY_ELEMENT,
        /** An element is complete: {@code ,} or {@code ]}. */
        ARRAY_SEPARATOR,
        /** The root value is complete; only end of input may follow. */
        DOCUMENT_END,
        /** {@link JsonEvent.EndOfDocument} has been produced. */
        DONE
    }





    /**
     * A stream reading under {@code policy}: its limits bound what this will spend (§10.1), and its token
     * policy is applied to every token it hands out.
     *
     * <p><b>One policy rather than a depth and a surface</b>, because a deployment states one -- and because
     * a bare {@code int} beside a {@code TokenPolicy} is how a caller comes to pass a bound from one
     * policy and a token surface from another.
     *
     * <p>[TSON-JSON] §9.4 puts the token policy on "map keys and string values"; this checks every token
     * a JSON document carries -- strings, numbers, and member names -- because at this layer nothing knows
     * which of those a member name will turn out to be. A member name read as a <em>field</em> name meets
     * the identifier policy as well, where the position that decides it is known; a token policy stricter
     * than that one therefore subsumes it, exactly as on the TSON side.
     *
     * <p><b>Built in rather than wrapped.</b> {@code TsonDataStream} does the same: a wrapper is a second
     * place to forget to apply the rule. Both streams produce each token exactly once, which is the
     * property the check needs and the reason it cannot live in the read context, which rewinds.
     *
     * <p>At {@code unrestricted()} -- the default, and every ordinary read -- it is a field read and a
     * branch.
     *
     * <p><b>The only public constructor.</b> A stream reads under a policy and reports through a receiver; both
     * are always true, so neither is defaulted here. A caller with nothing particular to say forms
     * {@code ProcessorPolicy.defaults()} and {@code DiagnosticsReceiver.throwing()} where they can be seen,
     * rather than picking them up from an overload that hides which defaults it chose.
     */
    public JsonStream(ByteSource source, ProcessorPolicy policy, DiagnosticsReceiver receiver) {
        this(new JsonLexer(source), policy.limits());
        this.tokenPolicy = policy.tokenPolicy();
        this.tokenPolicyReceiver = receiver;
    }


    /**
     * What the public constructor delegates to, assigning the lexer and the depth bound. The bound is read
     * off the policy rather than taken as a number, so there is no way to hand this stream a depth that no
     * {@code LimitsPolicy} would have accepted -- that record refuses a bound below one, and it refuses it
     * once for every encoding.
     */
    private JsonStream(JsonLexer lexer, LimitsPolicy limits) {
        this.lexer = lexer;
        this.maxDepth = limits.maxDepth();
        this.maxNumericLiteralLength = limits.maxNumericLiteralLength();
    }

    // ── The event source ─────────────────────────────────────────────────

    @Override
    public boolean hasNext() {
        return lookahead != null || state != State.DONE;
    }

    @Override
    public JsonEvent peek() {
        if (lookahead == null) {
            lookahead = advance();
        }
        return lookahead;
    }

    @Override
    public JsonEvent next() {
        JsonEvent event;
        if (lookahead != null) {
            event = lookahead;
            lookahead = null;
        } else {
            event = advance();
        }
        checkTokenPolicy(event);
        return event;
    }

    /**
     * [TSON-DATA] §8.2's token surface, applied as an event leaves this stream.
     *
     * <p>Every event carrying text: a string, a number's lexeme, a member name. A number's digits are ASCII
     * so it never trips, and it is checked anyway rather than exempted -- a rule with an exception nobody
     * can state is a rule someone will get wrong when the exception stops holding.
     *
     * <p>Applied on the way out rather than on the way in, so an event held back by {@link #peek()} is
     * checked once, when it is finally taken.
     */
    private void checkTokenPolicy(JsonEvent event) {
        if (tokenPolicy == null || !tokenPolicy.checksScripts()) {
            return;
        }
        String text = switch (event) {
            case JsonEvent.StringValue string -> string.value();
            case JsonEvent.NumberValue number -> number.literal();
            case JsonEvent.MemberName name -> name.name();
            default -> null;
        };
        if (text != null) {
            tokenPolicy.violation(text).ifPresent(why ->
                    tokenPolicyReceiver.report(Diagnostic.ofRestrictedToken(text, why, event.position())));
        }
    }

    /** The next event, produced by consuming as many tokens as the grammar needs -- one, at every step. */
    private JsonEvent advance() {
        return switch (state) {
            case ROOT_VALUE, OBJECT_VALUE, ARRAY_FIRST_ELEMENT, ARRAY_ELEMENT -> value();
            case OBJECT_FIRST_MEMBER, OBJECT_MEMBER -> member();
            case OBJECT_SEPARATOR -> objectSeparator();
            case ARRAY_SEPARATOR -> arraySeparator();
            case DOCUMENT_END -> endOfDocument();
            case DONE -> throw new NoSuchElementException("the document's events are exhausted");
        };
    }

    // ── Values ───────────────────────────────────────────────────────────

    /**
     * One value, at whichever position is due -- and, for {@code [} and <code>{</code>, only its opening
     * event: the container's contents are the states that follow.
     *
     * <p>{@link State#ARRAY_FIRST_ELEMENT} is the one value position that may instead be a closer, an
     * empty array being the only container whose emptiness is decided where a value would stand.
     */
    private JsonEvent value() {
        JsonTokenType token = lexer.nextToken();
        JsonPosition at = lexer.start();

        if (token == JsonTokenType.END_ARRAY && state == State.ARRAY_FIRST_ELEMENT) {
            return closeArray(at);
        }

        return switch (token) {
            case BEGIN_OBJECT -> {
                push(true, at);
                state = State.OBJECT_FIRST_MEMBER;
                yield new JsonEvent.ObjectStart(at);
            }
            case BEGIN_ARRAY -> {
                push(false, at);
                state = State.ARRAY_FIRST_ELEMENT;
                yield new JsonEvent.ArrayStart(at);
            }
            case STRING -> completed(new JsonEvent.StringValue(lexer.text(), at));
            case NUMBER -> completed(new JsonEvent.NumberValue(number(lexer.text(), at), at));
            case TRUE -> completed(new JsonEvent.BooleanValue(true, at));
            case FALSE -> completed(new JsonEvent.BooleanValue(false, at));
            case NULL -> completed(new JsonEvent.NullValue(at));
            default -> throw unexpected(token, at, switch (state) {
                case ROOT_VALUE -> "a JSON document is one value";
                case OBJECT_VALUE -> "a member's value is due";
                case ARRAY_FIRST_ELEMENT -> "an element or ']' is due";
                default -> "an element is due";
            });
        };
    }

    /** A member name and the {@code :} after it, leaving the member's own value due. */
    private JsonEvent member() {
        JsonTokenType token = lexer.nextToken();
        JsonPosition at = lexer.start();

        if (token == JsonTokenType.END_OBJECT && state == State.OBJECT_FIRST_MEMBER) {
            return closeObject(at);
        }
        if (token != JsonTokenType.STRING) {
            // The two cases worth telling apart: a `}` after a separator is the trailing comma RFC 8259
            // does not admit, and everything else is a member name that is not a quoted string.
            throw unexpected(token, at, token == JsonTokenType.END_OBJECT
                    ? "a member name is due -- JSON admits no trailing comma"
                    : "a member name is due, and a member name is a quoted string");
        }

        JsonEvent.MemberName name = new JsonEvent.MemberName(lexer.text(), at);
        JsonTokenType separator = lexer.nextToken();
        if (separator != JsonTokenType.NAME_SEPARATOR) {
            throw unexpected(separator, lexer.start(), "':' separates a member name from its value");
        }
        state = State.OBJECT_VALUE;
        return name;
    }

    // ── Separators and closers ───────────────────────────────────────────

    private JsonEvent objectSeparator() {
        JsonTokenType token = lexer.nextToken();
        JsonPosition at = lexer.start();
        return switch (token) {
            case VALUE_SEPARATOR -> {
                state = State.OBJECT_MEMBER;
                yield advance();
            }
            case END_OBJECT -> closeObject(at);
            default -> throw unexpected(token, at, "',' or '}' follows a member's value");
        };
    }

    private JsonEvent arraySeparator() {
        JsonTokenType token = lexer.nextToken();
        JsonPosition at = lexer.start();
        return switch (token) {
            case VALUE_SEPARATOR -> {
                state = State.ARRAY_ELEMENT;
                yield advance();
            }
            case END_ARRAY -> closeArray(at);
            default -> throw unexpected(token, at, "',' or ']' follows an element");
        };
    }

    private JsonEvent closeObject(JsonPosition at) {
        pop();
        return completed(new JsonEvent.ObjectEnd(at));
    }

    private JsonEvent closeArray(JsonPosition at) {
        pop();
        return completed(new JsonEvent.ArrayEnd(at));
    }

    /**
     * Marks the value just produced complete and moves to whatever follows one at this depth: a
     * separator inside a container, or the end of the document at the root.
     */
    private JsonEvent completed(JsonEvent event) {
        state = depth == 0
                ? State.DOCUMENT_END
                : inObject() ? State.OBJECT_SEPARATOR : State.ARRAY_SEPARATOR;
        return event;
    }

    /**
     * The pull past the root value, which is what rejects trailing content -- {@code "[1] junk"} is
     * refused here and nowhere else.
     */
    private JsonEvent endOfDocument() {
        JsonTokenType token = lexer.nextToken();
        if (token != JsonTokenType.EOF) {
            throw unexpected(token, lexer.start(), "a JSON document is one value, and this one is complete");
        }
        state = State.DONE;
        return new JsonEvent.EndOfDocument(lexer.start());
    }

    /** {@code text}, refused past §10.1's numeric literal length: a JSON number is ASCII, a code point a char. */
    private String number(String text, JsonPosition at) {
        if (text.length() > maxNumericLiteralLength) {
            throw new LimitExceededException("a number longer than this processor reads (%d code points)"
                    .formatted(maxNumericLiteralLength), maxNumericLiteralLength,
                    "at most " + maxNumericLiteralLength + " code points",
                    "more than " + maxNumericLiteralLength + " code points", at);
        }
        return text;
    }

    // ── The frame stack, and §10.1's depth bound ─────────────────────────

    private void push(boolean object, JsonPosition at) {
        if (depth == maxDepth) {
            throw new LimitExceededException(
                    "the document nests deeper than this processor reads (%d)".formatted(maxDepth), maxDepth, at);
        }
        if (depth == frames.length) {
            boolean[] grown = new boolean[frames.length * 2];
            System.arraycopy(frames, 0, grown, 0, frames.length);
            frames = grown;
        }
        frames[depth++] = object;
    }

    private void pop() {
        depth--;
    }

    /** Whether the innermost open container is an object. Never called at depth zero. */
    private boolean inObject() {
        return frames[depth - 1];
    }

    // ── Errors ───────────────────────────────────────────────────────────

    /**
     * Names the <b>construct the position admits</b> rather than the token class that was found --
     * "a member name is due" tells an author what to write where "expected STRING" tells them what a
     * lexer calls the thing they did write. {@code TsonSchemaParser} makes the same choice.
     */
    private static ParseException unexpected(JsonTokenType found, JsonPosition at, String expected) {
        return new ParseException("%s, and %s is not one".formatted(expected, describe(found)), at);
    }

    private static String describe(JsonTokenType type) {
        return switch (type) {
            case BEGIN_OBJECT -> "'{'";
            case END_OBJECT -> "'}'";
            case BEGIN_ARRAY -> "'['";
            case END_ARRAY -> "']'";
            case NAME_SEPARATOR -> "':'";
            case VALUE_SEPARATOR -> "','";
            case STRING -> "a string";
            case NUMBER -> "a number";
            case TRUE -> "'true'";
            case FALSE -> "'false'";
            case NULL -> "'null'";
            case EOF -> "the end of the document";
        };
    }
}
