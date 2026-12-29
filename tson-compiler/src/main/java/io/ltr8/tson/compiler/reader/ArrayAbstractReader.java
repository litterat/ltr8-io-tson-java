package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.base.diagnostics.ArrayDiagnostics;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.identifier.ConfusableScope;
import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.compiler.stream.*;
import io.ltr8.tson.schema.meta.EntryDisplayName;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.unicode.IdentifierType;

import java.util.Optional;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Everything {@link ArrayTreeReader} and {@link ArrayBindReader} share verbatim: resolving the
 * element type's own reader once at construction, confirming an array-shaped value's own
 * {@code ArrayStart}, and decoding elements one at a time straight off the event stream --
 * validating {@code min_items}/{@code max_items} (against the final count, known only once {@code
 * ArrayEnd} arrives -- a stream has no up-front length the way an already-built element list did),
 * tolerating (or rejecting) a void element per {@code voidable}, and rejecting a duplicate
 * *decoded* element when {@code unique_items} says to -- handing each decoded element to a {@link
 * Consumer} rather than assembling a result itself, since how a decoded element gets stored (a plain
 * {@code List.add}, or a {@code ltr8-bind} {@code DataClassArray}'s own {@code put()} {@link
 * java.lang.invoke.MethodHandle}) differs completely between the two subclasses. Array elements have
 * no default/fixed-value concept at all ({@code voidable} is the element's one fact, where a record field
 * carries a role and a value), so there's nothing here
 * resembling {@link RecordAbstractReader}'s own precomputed-default machinery.
 *
 * <p>{@code ordered} is deliberately never validated here -- there's nothing to check about a
 * single array value's own ordering in isolation, only meaningful when *comparing* two arrays.
 *
 * <p><b>{@code max_items} is checked once, at {@code ArrayEnd}, not as soon as the count is
 * exceeded</b> -- a deliberate simplification for this pass; a genuinely oversized array still gets
 * fully read (and every element validated) before the violation is reported, rather than failing
 * fast the instant the limit is crossed. Correctness is unaffected either way; only how much of an
 * already-too-large array gets read before reporting it.
 */
abstract class ArrayAbstractReader<T> implements TsonTypeReader<T> {

    final String name;

    /**
     * What to call this entry in a message -- {@link #name} where the author wrote it, the form they wrote
     * where they did not, and {@code null} for a form with no spelling, such as a set an application expanded
     * to (see {@link EntryDisplayName#authored}). Separate from {@code name}, which stays the entry's real name:
     * that is what a type-ref resolves against and what a tree node carries.
     */
    final String displayName;

    final ArrayBody body;
    final AtomVocabulary atoms;
    final TsonTypeReader<?> elementParser;

    /** {@link #elementParser} as a set reads it ({@link AtomTypeReader#identifying}). */
    private final TsonTypeReader<?> elementRead;

    /** Whether {@link #elementRead} hands back values beside their identity, which {@link ValueIdentity#value} strips. */
    private final boolean identified;

    /** The atom of the elements, which compares them; null where they are no atom. */
    private final RuntimeAtom<?, ?> elementAtom;
    final SchemaLocation schemaLocation;

    /** This array's rules, shared with the JSON reader ([TSON-JSON] §9.4). */
    final ArrayDiagnostics rules;

    /**
     * Whether this array's elements are unique names -- {@link #elementsAreNames} -- and so one look-alike scope.
     */
    final boolean elementsAreNames;

    ArrayAbstractReader(String name, String displayName, ArrayBody body, AtomVocabulary atoms,
                        TsonTypeReaderResolver resolver, SchemaLocation schemaLocation, boolean elementsAreNames) {
        this(name, displayName, body, atoms, resolver.resolve(body.elementType()), schemaLocation,
                elementsAreNames);
    }

    /**
     * Takes the element reader already built, so a subclass can wrap what the schema resolved -- object-
     * binding mode does this when the bound element type is a boxed {@code Annotated<T>}. Wrapping here
     * rather than in the element loop keeps that loop, which both modes share, free of anything only one of
     * them needs.
     */
    ArrayAbstractReader(String name, String displayName, ArrayBody body, AtomVocabulary atoms,
                        TsonTypeReader<?> elementParser, SchemaLocation schemaLocation, boolean elementsAreNames) {
        this.name = name;
        this.displayName = displayName;
        this.body = body;
        this.atoms = atoms;
        this.elementParser = elementParser;
        this.elementRead = body.uniqueItems() ? AtomTypeReader.identifying(elementParser) : elementParser;
        this.identified = elementRead != elementParser;
        this.elementAtom = AtomTypeReader.atomAt(elementParser);
        this.schemaLocation = schemaLocation;
        this.rules = new ArrayDiagnostics(displayName);
        this.elementsAreNames = elementsAreNames;
    }

    /**
     * Whether {@code body}'s elements are unique names: {@code unique_items} holds -- a set, or any array marked so
     * -- and its element type is an identifier family, so the elements are one naming scope as an identifier-keyed
     * map's keys are ([TSON-SCHEMA] §11.4). Uniqueness is what says two elements name two things, so an array that
     * admits repetition is not one.
     */
    static boolean elementsAreNames(ArrayBody body, ValueReaderContext context) {
        // A type written in place is a container, a tuple, a choice, a reference or a record, never an identifier family.
        return body.uniqueItems() && body.elementType() instanceof io.ltr8.tson.schema.meta.TypeRef element
                && AliasChain.terminalDefinition(element.name(), context.linked()::value)
                .map(definition -> definition instanceof IdentifierType)
                .orElse(false);
    }

    /**
     * Consumes leading annotations/type-ref, then checks for {@code ArrayStart}, consuming it on
     * success and returning {@code true}. On a shape mismatch, reports {@code TYPE_MISMATCH},
     * discards whatever was actually there (see {@link RecordAbstractReader#dataFields} for the
     * identical "caller must stop, not also report every element missing" contract), and returns
     * {@code false}.
     */
    final boolean expectArrayStart(TsonReadContext ctx) {
        EventSkip.annotationsAndTypeRef(ctx);
        if (ctx.peek() instanceof ArrayStart) {
            ctx.next();
            return true;
        }
        TsonEvent e = ctx.peek();
        ctx.report(rules.notAnArray(TypeTagCheck.describe(e)));
        EventSkip.coreValue(ctx);
        return false;
    }

    /**
     * Decodes every element up to {@code ArrayEnd} (the cursor assumed already positioned right
     * after {@code ArrayStart} -- see {@link #expectArrayStart}), handing each to {@code sink};
     * {@code min_items}/{@code max_items} are validated against the final count once {@code
     * ArrayEnd} arrives. Keeps decoding every remaining element after one fails (a {@code null}
     * placeholder is handed to {@code sink} for that element, never skipped) so later elements' own
     * {@link TsonReadContext#index} positions stay accurate against the original data.
     *
     * <p>A {@code null} element -- absent, or one whose reading refused it -- is no member of a set's duplicate
     * check, there being no value to compare. Where {@link #elementsAreNames}, an element reading alike with an
     * earlier one is reported ({@code CONFUSABLE_NAMES}) at its own index, as §8.2 places a refused pair; a
     * duplicate is the duplicate it is and nothing else. The scope is built only for such a set, and only where
     * the read's identifier policy applies skeleton distinctness.
     */
    final void readInto(TsonReadContext ctx, Consumer<Object> sink) {
        Set<Object> seen = body.uniqueItems() ? new LinkedHashSet<>() : null;
        ConfusableScope names = elementsAreNames && ctx.identifierPolicy().appliesSkeletonDistinctness()
                ? ctx.identifierPolicy().unicode().confusableScope() : null;
        int index = 0;
        while (!(ctx.peek() instanceof ArrayEnd)) {
            Object decoded = ctx.peek() instanceof VoidEvent ? defaultOrRequire(index, ctx)
                    : elementRead.read(ctx.index(index));
            if (seen != null && decoded != null) {
                Object identity = ValueIdentity.of(elementAtom, atoms, decoded);
                if (identified) {
                    decoded = ValueIdentity.value(decoded);
                }
                if (!seen.add(identity)) {
                    ctx.index(index).report(rules.repeatedElement(Rendered.value(decoded)));
                } else if (names != null && ValueIdentity.nameOf(decoded) instanceof String name) {
                    Optional<ConfusableScope.Collision> collision = names.add(name);
                    if (collision.isPresent()) {
                        ctx.index(index).report(rules.confusableElements(collision.get()));
                    }
                }
            }
            sink.accept(decoded);
            index++;
        }
        ctx.next(); // ArrayEnd
        validateSize(index, ctx);
    }
    /** How a TSON text document spells absence ([TSON-DATA] §2.9), for the `actual` of an element-state rule. */
    private static final String VOID = "_";

    private Object defaultOrRequire(int index, TsonReadContext ctx) {
        ctx.next(); // consume the VoidEvent whether or not the element is voidable
        if (!body.voidable()) {
            ctx.index(index).report(rules.voidElement(index, VOID));
        }
        return null;
    }

    /**
     * §5.3's {@code min_items}/{@code max_items}, per value.
     *
     * <p>Tested rather than {@code ifPresent}-ed: this runs on every array a document
     * carries, and a lambda capturing {@code size}, {@code ctx} and this reader allocates whether or not
     * the bound is set -- which for the overwhelming majority of positions, whose type states neither
     * bound, is pure cost. A bound above what a Java collection can hold compares as any other: a {@code
     * max_items} past {@link Integer#MAX_VALUE} is never reached, and a {@code min_items} past it is met by no
     * value read.
     */
    private void validateSize(int size, TsonReadContext ctx) {
        Optional<Long> minItems = body.minItems();
        Optional<Long> maxItems = body.maxItems();
        if (minItems.isPresent()) {
            long min = minItems.get();
            if (size < min) {
                ctx.report(rules.tooFewElements(min, size));
            }
        }
        if (maxItems.isPresent()) {
            long max = maxItems.get();
            if (size > max) {
                ctx.report(rules.tooManyElements(max, size));
            }
        }
    }
}
