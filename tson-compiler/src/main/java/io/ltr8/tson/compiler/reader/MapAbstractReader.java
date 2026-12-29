package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.base.diagnostics.MapDiagnostics;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.identifier.ConfusableScope;
import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.compiler.stream.*;
import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.meta.MapBody;

import java.util.Optional;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Everything {@link MapTreeReader} and {@link MapBindReader} share verbatim: resolving the key/value
 * types' own readers once at construction, confirming a map-shaped value's own {@code MapStart} (or
 * {@code EmptyBraceEvent}, zero entries, matching {@code TsonObjectReader.toMap}'s own treatment of
 * {@code {}}), and decoding entries one at a time straight off the event stream -- validating {@code
 * min_items}/{@code max_items} against the final count (known only once {@code MapEnd} arrives),
 * rejecting the void sentinel {@code _} in key position and admitting it in value position (§2.9) --
 * handing each decoded key/value pair to a {@link BiConsumer} rather than assembling a result itself, the
 * same reasoning {@link ArrayAbstractReader#readInto} documents for arrays.
 *
 * <p><b>{@code {}} is a zero-entry map here, size rules included.</b> [TSON-DATA] §2.8 defers an empty
 * brace to the resolver and says it resolves to "the empty container of that type" once a schema supplies
 * one, so at a map position it is a map holding nothing -- and a map holding nothing is exactly what {@code
 * min_items: 1} forbids. The count is therefore validated in {@link #expectMapShape}, the one funnel every
 * map reader passes through, rather than in {@link #readInto}, which a {@code {}} never reaches.
 *
 * <p>Unlike {@link ArrayAbstractReader}, there's no {@code unique_items} concept here at all -- {@link MapBody}
 * carries no {@code unique_items}. It does carry {@code voidable}, governing the <b>value</b> ({@code {K => V?}}):
 * an entry's value may be the void sentinel where it is set and is {@code FIELD_REQUIRED} otherwise, which is the
 * array element's own rule (see {@link #decodedValue}). The key is the opposite and unconditional -- §2.9 forbids the
 * sentinel there whatever the declaration says, checked in {@link #readInto} before the key is decoded at all.
 *
 * <p><b>A repeated key is a validation error</b> ({@code DUPLICATE_MAP_KEY}), reported at the repeat's
 * own position and then decoded like any other entry so the sink still ends up "last value wins".
 * [TSON-DATA] §2.6 makes a duplicate key MUST NOT, with the diagnostic at the repeated occurrence -- a
 * repeated key states an entry for nothing, which needs no schema to see, and last-value-wins survives only
 * as the recovery under the error.
 * Keys compare by their decoded value, so two spellings of one key ({@code 0xFF} and {@code 255}) are
 * the same key, which is what the sink's own {@code put} would have collapsed silently. That exercises
 * [TSON-SCHEMA] §7.7's typed equality wherever a key type is declared, and §2.6's own decoded-value layer
 * ("a processor that decodes values compares decoded values") where no type is.
 *
 * <p><b>A key's own path segment is read from a bare peek, not a fully-decoded value</b> -- an
 * annotated key ({@code @foo "mykey" => ...}, a rare shape in practice) reports its path segment as
 * the raw leading annotation event rather than the key's own eventual text; a deliberate, accepted
 * narrowing for this pass rather than adding a "peek past annotations without consuming" capability
 * for a cosmetic-only purpose.
 */
abstract class MapAbstractReader<T> implements TsonTypeReader<T> {

    enum Shape { ENTRIES, EMPTY, MISMATCH }

    final String name;

    /** What to call this entry in a message -- see {@link ArrayAbstractReader#displayName}. */
    final String displayName;

    final MapBody body;
    final AtomVocabulary atoms;
    final TsonTypeReader<?> keyParser;

    /** {@link #keyParser} as the entry loop reads it ({@link AtomTypeReader#identifying}). */
    private final TsonTypeReader<?> keyRead;

    /** Whether {@link #keyRead} hands back keys beside their identity, which {@link ValueIdentity#value} strips. */
    private final boolean identified;

    /** The atom of the keys, which compares them; null where they are no atom. */
    private final RuntimeAtom<?, ?> keyAtom;
    final TsonTypeReader<?> valueParser;
    final SchemaLocation schemaLocation;

    /** This map's rules, shared with the JSON reader ([TSON-JSON] §9.4). */
    final MapDiagnostics rules;

    /**
     * Whether the key type is an identifier family, which makes the keys one naming scope ([TSON-SCHEMA]
     * §11.4): no two may read alike ([TSON-DATA] §8.2). Each key's own per-name rules are its reader's.
     */
    final boolean keysAreNames;

    /** How a TSON text document spells absence ([TSON-DATA] §2.9), for a key's or entry value's state rule. */
    private static final String VOID = "_";

    MapAbstractReader(String name, String displayName, MapBody body, AtomVocabulary atoms,
                      TsonTypeReaderResolver resolver, SchemaLocation schemaLocation, boolean keysAreNames) {
        this(name, displayName, body, atoms, resolver.resolve(body.keyType().name()),
                resolver.resolve(body.valueType()), schemaLocation, keysAreNames);
    }

    /**
     * Takes the key and value readers already built, so a subclass can wrap what the schema resolved before
     * handing them over -- object-binding mode does this when the bound map's own key or value type is a
     * boxed {@code Annotated<T>}. Wrapping here rather than inside {@link #readInto} keeps the entry loop,
     * which both modes share, free of anything only one of them needs.
     */
    MapAbstractReader(String name, String displayName, MapBody body, AtomVocabulary atoms, TsonTypeReader<?> keyParser,
                      TsonTypeReader<?> valueParser, SchemaLocation schemaLocation, boolean keysAreNames) {
        this.name = name;
        this.displayName = displayName;
        this.body = body;
        this.atoms = atoms;
        this.keyParser = keyParser;
        this.keyRead = AtomTypeReader.identifying(keyParser);
        this.identified = keyRead != keyParser;
        this.keyAtom = AtomTypeReader.atomAt(keyParser);
        this.valueParser = valueParser;
        this.schemaLocation = schemaLocation;
        this.rules = new MapDiagnostics(displayName);
        this.keysAreNames = keysAreNames;
    }

    /**
     * Whether {@code body}'s key type is an identifier family: its alias chain ends at an entry whose body
     * the {@code identifier_type} constructor made, the kernel's {@code meta.identifier}, a schema's own, or a
     * refinement of either.
     */
    static boolean keysAreNames(MapBody body, ValueReaderContext context) {
        return AliasChain.terminalDefinition(body.keyType().name(), context.linked()::value)
                .map(key -> key instanceof IdentifierType)
                .orElse(false);
    }

    /**
     * Consumes leading annotations/type-ref, then checks for {@code MapStart} ({@link Shape#ENTRIES},
     * entries to loop over follow) or {@code EmptyBraceEvent} ({@link Shape#EMPTY}, nothing more to
     * read). Reports {@code TYPE_MISMATCH} and discards whatever was actually there on a shape
     * mismatch ({@link Shape#MISMATCH}) -- see {@link RecordAbstractReader#dataFields} for the
     * identical "caller must stop" contract.
     */
    final Shape expectMapShape(TsonReadContext ctx) {
        EventSkip.annotationsAndTypeRef(ctx);
        TsonEvent e = ctx.peek();
        if (e instanceof MapStart) {
            ctx.next();
            return Shape.ENTRIES;
        }
        if (e instanceof EmptyBraceEvent) {
            ctx.next();
            // A map with zero entries, so its size faces min_items/max_items exactly as a stated entry list
            // does. Checked here rather than in each subclass's own empty branch, because that is where it
            // went missing: only readInto validated size, and {} never reaches readInto.
            validateSize(0, ctx);
            return Shape.EMPTY;
        }
        ctx.report(rules.notAMap(TypeTagCheck.describe(e)));
        EventSkip.coreValue(ctx);
        return Shape.MISMATCH;
    }

    /**
     * Decodes every entry up to {@code MapEnd} (the cursor assumed already positioned right after
     * {@code MapStart} -- see {@link #expectMapShape}), handing each key/value pair to {@code sink};
     * {@code min_items}/{@code max_items} are validated against the final count once {@code MapEnd}
     * arrives. Keeps decoding every remaining entry after one fails, so sibling entries' own problems
     * still surface in the same pass.
     *
     * <p>A key equal to one already decoded is reported ({@code DUPLICATE_MAP_KEY}) at its own position
     * and its entry then read normally -- the continuation policy this reader stack applies everywhere,
     * and what leaves the sink holding the last value for the key either way. A key whose own decoding
     * reported is left out of {@code seen} entirely: it is not a key the document stated, so a second
     * equally-undecodable key would otherwise be reported a second time as a repeat of the first.
     *
     * <p>Where {@link #keysAreNames}, a key reading alike with an earlier one is reported ({@code
     * CONFUSABLE_NAMES}) at its own position, as §8.2 places a refused pair, and its entry read normally. A key
     * whose reading reported -- its policy refusal included -- is no name of the scope, for the reason it is
     * not in {@code seen}. The scope is built only for such a map, and only where the read's identifier policy
     * applies skeleton distinctness.
     */
    final void readInto(TsonReadContext ctx, BiConsumer<Object, Object> sink) {
        int count = 0;
        Set<Object> seen = new HashSet<>();
        ConfusableScope names = keysAreNames && ctx.identifierPolicy().appliesSkeletonDistinctness()
                ? ctx.identifierPolicy().unicode().confusableScope() : null;
        while (!(ctx.peek() instanceof MapEnd)) {
            TsonEvent keyPeek = ctx.peek();
            if (keyPeek instanceof VoidEvent) {
                ctx.next(); // the absent key itself
                ctx.report(rules.voidKey(VOID));
                ctx.next(); // MapArrow
                EventSkip.dataValue(ctx); // no meaningful key to associate the value with -- discard it
                count++;
                continue;
            }
            String keySegment = keySegmentFor(keyPeek);
            int before = ctx.reported();
            Object key = keyRead.read(ctx.field(keySegment));
            Object identity = null;
            if (key != null) {
                identity = ValueIdentity.of(keyAtom, atoms, key);
                key = identified ? ValueIdentity.value(key) : key;
            }
            if (!(keyPeek instanceof TokenEvent) && key != null) {
                // An annotated key is known once read: the steps that follow carry it rather than the placeholder.
                keySegment = ValueIdentity.nameOf(key) instanceof String name ? name : String.valueOf(key);
            }
            if (ctx.reported() == before) {
                if (!seen.add(identity)) {
                    ctx.field(keySegment).report(rules.duplicateKey(keySegment));
                } else if (names != null && ValueIdentity.nameOf(key) instanceof String name) {
                    Optional<ConfusableScope.Collision> collision = names.add(name);
                    if (collision.isPresent()) {
                        ctx.field(keySegment).report(rules.confusableKeys(collision.get()));
                    }
                }
            }
            ctx.next(); // MapArrow
            sink.accept(key, decodedValue(keySegment, ctx));
            count++;
        }
        ctx.next(); // MapEnd
        validateSize(count, ctx);
    }

    /**
     * The entry's value, or nothing where the document wrote {@code _} there -- permitted under {@code
     * {K => V?}} ({@code voidable}) and {@code FIELD_REQUIRED} otherwise, the same two answers
     * {@link ArrayAbstractReader#defaultOrRequire} gives an element. Either way the entry is present with an
     * void value ([TSON-DATA] §2.9) and counts toward the size bounds. Answered here rather than by the
     * value's own reader, which is right to refuse the sentinel: {@code _} is a value of no atom type, so
     * absence is the container's question, exactly as {@link ArrayAbstractReader#readInto} asks it of an
     * element before reaching for the element parser.
     *
     * <p>{@code null} is what both subclasses already turn into their own no-value form ({@link
     * MapTreeReader} a {@code TsonVoid}, {@link MapBindReader} a null map value), which is also what a
     * soft-failed value read hands them in collecting mode -- the same conflation an absent array element
     * carries, and for the same reason: what went wrong is the diagnostic's to say, not the value's.
     */
    private Object decodedValue(String keySegment, TsonReadContext ctx) {
        if (ctx.peek() instanceof VoidEvent) {
            ctx.next(); // consumed whether or not the value is voidable, so the entry keeps its place either way
            if (!body.voidable()) {
                ctx.field(keySegment).report(rules.voidEntryValue(keySegment, VOID));
            }
            return null;
        }
        return valueParser.read(ctx.field(keySegment));
    }

    /** A map key's own path segment: its scalar text, or {@code ?} for a key with no single text form -- the same fallback {@code SchemalessTreeReader.keySegment} uses. A raw event's {@code toString()} has no business in an RFC 6901 path. */
    private static String keySegmentFor(TsonEvent e) {
        if (e instanceof TokenEvent token) {
            return token.text();
        }
        return "?";
    }

    /**
     * §5.3's {@code min_items}/{@code max_items}, per value.
     *
     * <p>Tested rather than {@code ifPresent}-ed: this runs on every map a document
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
                ctx.report(rules.tooFewEntries(min, size));
            }
        }
        if (maxItems.isPresent()) {
            long max = maxItems.get();
            if (size > max) {
                ctx.report(rules.tooManyEntries(max, size));
            }
        }
    }
}
