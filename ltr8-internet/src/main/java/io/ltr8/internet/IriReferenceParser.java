package io.ltr8.internet;

import io.ltr8.internet.IriConstraintException.Constraint;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a reference under one grammar and judges it against the options: from {@link Iri#uriParser()} or
 * {@link Iri#iriParser()}. Immutable, and safe to share between threads.
 *
 * <p>A reference is judged in the order {@link Constraint} declares: it must have a scheme where
 * {@code allowRelative} is false; its scheme must be one of {@code schemes} where that list is set, so a
 * reference with no scheme is outside every list; and it must have no fragment where {@code allowFragment} is false,
 * an empty one included. A scheme is compared without ASCII case, as RFC 3986 §3.1 compares one.
 *
 * <p>The caller decides what a parse builds: {@code parse(text, value, refusal)} takes the function that makes the
 * value from the boundaries of the reference's components and the one that answers a refusal, and {@code reader}
 * binds the two once. {@link #parse(CharSequence)} is that form with {@link Iri#of} and
 * {@link IriRefusal#throwing}. {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function:
 * they state what the grammar and the options admit. The options are judged on the boundaries, so a refused
 * reference is never built.
 *
 * <p>Text is any {@link CharSequence}, read in place by {@code charAt}, taken whole or as a range
 * {@code [from, to)}, or a range of octets in a {@code byte[]}, read as UTF-8. It must not change during a call, and
 * only a value built from it outlives the call.
 */
public final class IriReferenceParser {

    /** The parser of every URI-reference: no option set. */
    public static final IriReferenceParser URI_REFERENCE = Iri.uriParser().build();

    /** The parser of every IRI-reference: no option set. */
    public static final IriReferenceParser IRI_REFERENCE = Iri.iriParser().build();

    private static final IriValue<Optional<Iri>> PRESENT = (text, from, to, schemeEnd, userinfoEnd, hostFrom,
            hostTo, hostKind, portAt, pathFrom, queryAt, fragmentAt) -> Optional.of(Iri.of(text, from, to, schemeEnd,
            userinfoEnd, hostFrom, hostTo, hostKind, portAt, pathFrom, queryAt, fragmentAt));
    private static final IriValue<Boolean> ADMITTED = (text, from, to, schemeEnd, userinfoEnd, hostFrom, hostTo,
            hostKind, portAt, pathFrom, queryAt, fragmentAt) -> Boolean.TRUE;

    private final Iri.Grammar grammar;
    private final List<String> schemes;
    private final List<String> foldedSchemes;
    private final boolean allowRelative;
    private final boolean allowFragment;
    private final IriRefusal<Iri> throwing;

    private IriReferenceParser(Builder builder) {
        this.grammar = builder.grammar;
        this.schemes = builder.schemes == null ? List.of() : builder.schemes;
        this.foldedSchemes = schemes.stream().map(IriReferenceParser::asciiLowercase).toList();
        this.allowRelative = builder.allowRelative;
        this.allowFragment = builder.allowFragment;
        this.throwing = IriRefusal.throwing(grammar);
    }

    /**
     * The reference {@code text} is, if the options admit it.
     *
     * @throws IriSyntaxException if the text is not a reference under the grammar
     * @throws IriConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public Iri parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The reference {@code text} is over {@code [from, to)}, if the options admit it.
     *
     * @throws IriSyntaxException if the text is not a reference under the grammar
     * @throws IriConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public Iri parse(CharSequence text, int from, int to) {
        return IriGrammar.read(text, from, to, this, Iri.NEW, throwing);
    }

    /** The reference {@code text} is, or empty where it is not one or an option refuses it. */
    public Optional<Iri> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /** The reference {@code text} is over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<Iri> tryParse(CharSequence text, int from, int to) {
        return IriGrammar.read(text, from, to, this, PRESENT, Answer.empty());
    }

    /** Whether {@link #parse} would return a reference; allocates nothing. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a reference; allocates nothing. */
    public boolean isValid(CharSequence text, int from, int to) {
        return IriGrammar.read(text, from, to, this, ADMITTED, Answer.REFUSED);
    }

    /**
     * What {@code value} makes of the reference {@code text} is, if the grammar and the options admit it, and
     * otherwise what {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built.
     * The options are judged before {@code value} is called, and whatever either function returns or throws is the
     * parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, IriValue<T> value, IriRefusal<T> refusal) {
        return parse(text, 0, AddressGrammar.length(text), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, IriValue, IriRefusal)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, IriValue<T> value, IriRefusal<T> refusal) {
        return IriGrammar.read(text, from, to, this, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, IriValue, IriRefusal)} of the octets of {@code text} over {@code [from, to)}, read
     * in place as UTF-8. An index or a boundary a function is handed counts octets into {@code text}, and the
     * functions are handed the octets as a {@link CharSequence} whose every character is the octet of its value.
     * Octets that are not well-formed UTF-8 are no {@code ucschar}, and are refused as
     * {@link IriSyntaxException.Reason#NOT_UCSCHAR} under the IRI grammar.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, IriValue<T> value, IriRefusal<T> refusal) {
        return IriGrammar.read(text, from, to, this, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * This parser with {@code value} and {@code refusal} bound to it, for a caller that reads many texts with the
     * same two functions.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> IriReader<T> reader(IriValue<T> value, IriRefusal<T> refusal) {
        return new IriReader<>(this, value, refusal);
    }

    /** The first option {@code value} breaks, or empty where every one admits it; the grammar is not judged. */
    public Optional<Constraint> violation(Iri value) {
        Objects.requireNonNull(value, "value");
        String scheme = value.scheme().orElse("");
        return Optional.ofNullable(judge(scheme, 0, value.scheme().isPresent() ? scheme.length() : -1,
                value.fragment().isPresent()));
    }

    public Iri.Grammar grammar() {
        return grammar;
    }

    /** The schemes admitted, as given; empty where every scheme is, no parser holding an empty list. */
    public List<String> schemes() {
        return schemes;
    }

    public boolean allowRelative() {
        return allowRelative;
    }

    public boolean allowFragment() {
        return allowFragment;
    }

    /** The first option a reference breaks, its scheme {@code [from, schemeEnd)} of {@code text} or absent at -1. */
    Constraint judge(Object text, int from, int schemeEnd, boolean hasFragment) {
        if (!allowRelative && schemeEnd < 0) {
            return Constraint.ALLOW_RELATIVE;
        }
        if (!foldedSchemes.isEmpty() && (schemeEnd < 0 || !admitsScheme(text, from, schemeEnd))) {
            return Constraint.SCHEMES;
        }
        return !allowFragment && hasFragment ? Constraint.ALLOW_FRAGMENT : null;
    }

    private boolean admitsScheme(Object text, int from, int to) {
        for (int i = 0; i < foldedSchemes.size(); i++) {
            if (foldsTo(text, from, to, foldedSchemes.get(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code [from, to)} folds as {@link #asciiLowercase} folds to {@code folded}: {@code equalsIgnoreCase}
     * would also fold beyond ASCII, and admit the scheme {@code s} where {@code ſ} is given.
     */
    private static boolean foldsTo(Object text, int from, int to, String folded) {
        if (to - from != folded.length()) {
            return false;
        }
        for (int i = from; i < to; i++) {
            char c = Octets.at(text, i);
            if ((c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c) != folded.charAt(i - from)) {
                return false;
            }
        }
        return true;
    }

    private static String asciiLowercase(String text) {
        StringBuilder folded = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            folded.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return folded.toString();
    }

    /** The options of an {@link IriReferenceParser}, each at its default until given; one given twice is the second. */
    public static final class Builder {

        private final Iri.Grammar grammar;
        /** Null where unset. */
        private List<String> schemes;
        private boolean allowRelative = true;
        private boolean allowFragment = true;

        Builder(Iri.Grammar grammar) {
            this.grammar = grammar;
        }

        /**
         * The schemes a reference must have one of; unset, every reference is admitted. A list is the set it holds,
         * so an empty one admits none and is refused.
         */
        public Builder schemes(Collection<String> schemes) {
            this.schemes = List.copyOf(schemes);
            return this;
        }

        /** Whether a relative reference (RFC 3986 §4.2), one with no scheme, is admitted; true by default. */
        public Builder allowRelative(boolean allow) {
            allowRelative = allow;
            return this;
        }

        /** Whether a reference with a fragment is admitted; true by default. */
        public Builder allowFragment(boolean allow) {
            allowFragment = allow;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException where {@code schemes} is empty, which would admit nothing
         */
        public IriReferenceParser build() {
            if (schemes != null && schemes.isEmpty()) {
                throw new IllegalArgumentException("schemes is empty, so the parser would admit nothing");
            }
            return new IriReferenceParser(this);
        }
    }
}
