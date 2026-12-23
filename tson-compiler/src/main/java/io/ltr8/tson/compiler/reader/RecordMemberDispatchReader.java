package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.schema.atom.AtomParsers;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.base.diagnostics.RecordExtensionDiagnostics;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.compiler.stream.EventSkip;
import io.ltr8.tson.compiler.stream.FieldName;
import io.ltr8.tson.compiler.stream.RecordEnd;
import io.ltr8.tson.compiler.stream.RecordStart;
import io.ltr8.tson.compiler.stream.TokenEvent;
import io.ltr8.tson.schema.meta.FieldRole;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.identifier.Unicode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;

/**
 * A member-dispatched record position ([TSON-SCHEMA] §5.2): an ABSTRACT base declares one or more discriminator
 * fields, each
 * member of the family pins them, and a value here is placed by reading those fields rather than by carrying
 * a tag. The text encoding reads a sealed position exactly as [TSON-JSON] §6.1.5 has JSON read one -- the tag
 * is not required and MUST agree where written -- so the discriminator is a field the reference encoding
 * reads rather than one it declares and ignores.
 *
 * <p><b>The mapping is built when the schema compiles and never at read time.</b> Each member's pins are
 * decoded once, at the fields' declared types <em>in the base</em> -- the one set known before a member is
 * selected -- and keyed by what they compare as ({@link ValueIdentity}). §4.3 makes {@code 255} and {@code
 * 0xFF} one pin and §5.5 makes {@code 1} and {@code 1.0} one, and the same rule decides both sides: the
 * schema's token and the document's are decoded by the same parser before either is compared.
 *
 * <p><b>The scan is a lookahead and rewinds</b> ({@link TsonReadContext#lookingAhead}), because [TSON-DATA]
 * gives a record's fields no significant order: the selector may arrive after the fields it selects, so the
 * opening brace settles nothing. The selected member then re-reads the whole value, which re-verifies each
 * pin as an ordinary FIXED check and makes the dispatch read and the validation read agree by construction.
 *
 * <p>One reader for both modes, and named for the dispatch rather than the member -- {@link
 * RecordTagDispatchReader}'s own Javadoc has both reasons.
 */
final class RecordMemberDispatchReader implements TsonTypeReader<Object>, Subsumption.Applied {

    /** How this encoding spells a tag, for the {@code actual} of a rule whose message may not name it. */
    private static final String TAG = "!type annotation";

    /** One discriminator field of the base: the field name, and the parser its declared type gives. */
    private record Selector(String name, AtomType<?> parser) {
    }

    /**
     * Every written name that means the base -- its own, and any alias whose chain ends at it (§7.2's "after
     * alias flattening of both"). §8.1 admits a redundant tag at any typed position; a sealed base is
     * where that stops, and the refusal has to reach every spelling of it.
     */
    private final Set<String> selfNames;

    /** The base's entry name, which a resolution asks of the declarations that may join it. */
    private final String base;

    private final List<Selector> selectors;

    /** Each selector's name in the base's name form (§5.5), to the name as declared -- what the scan matches. */
    private final Map<String, String> selectorNames;
    private final Normalization nameForm;
    private final Map<List<Object>, String> members;
    private final Map<String, Set<String>> deeper;
    private final TsonTypeReaderResolver readerFor;
    private final RecordExtensionDiagnostics extension;
    private final String pinned;
    private final AtomVocabulary atoms;

    /**
     * <b>The selectors arrive already chosen</b> ({@code FamilySelectors}), each read off the base's own fields.
     * Taking the fields rather than a {@code RecordBody} is what keeps the choice of "which fields select" in that
     * one derivation.
     */
    RecordMemberDispatchReader(String base, Set<String> selfNames, String displayName,
                               SequencedMap<String, RecordField> selectorFields, Set<String> subtypes,
                               ValueReaderContext context, TsonTypeReaderResolver readerFor) {
        Namespace<Top> entries = context.linked().entries();
        this.atoms = context.atoms();
        this.base = base;
        this.selfNames = Set.copyOf(selfNames);
        this.readerFor = readerFor;
        this.selectors = selectorFields.entrySet().stream()
                .map(field -> selectorOf(field.getKey(), field.getValue(), entries, context.linked())).toList();
        // The family's members compose the base, so they share its name type.
        this.nameForm = selfNames.stream().map(context.linked()::nameForm)
                .filter(form -> form != Normalization.NFC).findFirst()
                .orElse(Normalization.NFC);
        this.selectorNames = new LinkedHashMap<>();
        selectors.forEach(selector -> selectorNames.put(nameForm.apply(selector.name()), selector.name()));
        this.members = new LinkedHashMap<>();
        this.deeper = new LinkedHashMap<>();
        for (String subtype : subtypes) {
            // Only a record is a member, and a subtype index holds no parametric record (§5.10).
            if (!(entries.get(subtype) instanceof RecordBody record)) {
                continue;
            }
            List<Object> key = pinsOf(record);
            if (key != null) {
                members.putIfAbsent(key, subtype);
            }
            Set<String> under = new LinkedHashSet<>();
            under.add(subtype);
            under.addAll(record.subtypes());
            deeper.put(subtype, Subsumption.admitting(under, context.namesMeaning()));
        }
        this.pinned = members.keySet().stream().map(RecordMemberDispatchReader::render)
                .reduce((a, b) -> a + " | " + b).orElse("(none)");
        this.extension = new RecordExtensionDiagnostics(displayName, String.join(" | ", subtypes));
    }

    private static Selector selectorOf(String name, RecordField field, Namespace<Top> entries,
                                       TsonSchema linked) {
        // A selector is an atom or an enum the linker judged; one written in place (a reference) is read by its body,
        // and has no entry an enum's form is recorded under.
        AtomType<?> parser = (switch (field.typeExpr()) {
            case io.ltr8.tson.schema.meta.TypeRef reference -> {
                String terminal = AliasChain.terminal(reference.name(), entries::get);
                yield AtomParsers.forRead(linked.registry().atoms(), entries.get(terminal), linked.enumForm(terminal));
            }
            case io.ltr8.tson.schema.meta.TypeInline inline ->
                    AtomParsers.forRead(linked.registry().atoms(), inline.of(), Normalization.NONE);
        }).orElseThrow(() -> new IllegalStateException("a discriminator typed '" + field.typeExpr().text()
                + "' reached a reader; the linker refuses a selector that is not an atom or an enum"));
        return new Selector(Unicode.nfc(name), parser);
    }

    /** One member's pins in the base's declaration order, or null where it does not pin them all. */
    private List<Object> pinsOf(RecordBody record) {
        List<Object> key = new ArrayList<>(selectors.size());
        for (Selector selector : selectors) {
            Optional<RecordField> field = record.fields().entrySet().stream()
                    .filter(f -> Unicode.nfc(f.getKey()).equals(selector.name())).map(Map.Entry::getValue).findFirst();
            if (field.isEmpty() || field.get().role() != FieldRole.FIXED
                    || field.get().value().isEmpty()) {
                return null; // the linker already refused this; the family is read without it
            }
            Token pin = field.get().value().get();
            Object value = decode(selector, pin.text());
            if (value == null) {
                return null;
            }
            key.add(value);
        }
        return key;
    }

    @Override
    public Object read(TsonReadContext ctx) {
        Optional<String> tag = EventSkip.typeRefAhead(ctx);
        if (tag.filter(selfNames::contains).isPresent()) {
            // §8.1 admits a redundant tag restating a position's own type, but that rule assumes a type with
            // direct instances. A sealed base has none, so naming it selects nothing -- and letting it through
            // would hand the member's reader a tag its own §7.2 guard must refuse, one position too late.
            ctx.report(extension.tagNamesTheBase(TAG, true));
            EventSkip.dataValue(ctx);
            return null;
        }
        Map<String, TokenEvent> found = TsonReadContext.lookingAhead(ctx, this::scan);
        List<Object> key = new ArrayList<>(selectors.size());
        for (Selector selector : selectors) {
            TokenEvent value = found.get(selector.name());
            if (value == null) {
                // Never a fallback to the tag: the selector is a REQUIRED field of the base, so a value
                // without it is invalid on §5.2's ordinary terms, and reading the tag instead would make one
                // family dispatch two ways.
                ctx.field(selector.name()).report(extension.discriminatorMissing(selector.name()));
                EventSkip.dataValue(ctx);
                return null;
            }
            Object decoded = decode(selector, value.text());
            if (decoded == null) {
                ctx.field(selector.name())
                        .report(extension.unmatchedDiscriminator(selector.name(), value.text(), pinned));
                EventSkip.dataValue(ctx);
                return null;
            }
            key.add(decoded);
        }
        String selected = members.get(key);
        if (selected == null) {
            // The one place a value is placed by its pins, so the one place a schema document's read stops for a
            // member its readers do not hold.
            ctx.pinsUnmatched(base, Set.copyOf(selectorNames.values()), (selector, pin) -> samePin(selector, pin, found));
            ctx.report(extension.unmatchedDiscriminator(named(), render(key), pinned));
            EventSkip.dataValue(ctx);
            return null;
        }
        if (tag.isPresent() && !deeper.getOrDefault(selected, Set.of()).contains(tag.get())) {
            ctx.report(extension.tagContradictsDiscriminator(TAG, tag.get(), selected));
            EventSkip.dataValue(ctx);
            return null;
        }
        // A deeper tag wins over the dispatched member ([TSON-JSON] §6.1.5's "deeper than one level"): the
        // pins are inherited and §5.8 forbids changing them, so a family dispatches one level by member and
        // every level below it by tag.
        return readerFor.resolve(tag.orElse(selected)).read(ctx);
    }

    /**
     * The selectors' tokens, read across the whole record and rewound. Values that are not tokens are left
     * out: a selector is typed by an atom or an enum ([TSON-SCHEMA] §5.2, checked at schema load), so one
     * token holds the whole value and anything else meets the selected member's own field rules instead.
     */
    private Map<String, TokenEvent> scan(TsonReadContext ctx) {
        Map<String, TokenEvent> found = new LinkedHashMap<>();
        EventSkip.annotationsAndTypeRef(ctx);
        if (!(ctx.peek() instanceof RecordStart)) {
            return found;
        }
        ctx.next();
        while (!(ctx.peek() instanceof RecordEnd)) {
            if (!(ctx.next() instanceof FieldName field)) {
                return found;
            }
            String selector = selectorNames.get(nameForm.apply(field.name()));
            // Past the selector's own annotations and tag, which a tree writer states: the member's field reads
            // and judges them.
            EventSkip.annotationsAndTypeRef(ctx);
            if (selector != null && ctx.peek() instanceof TokenEvent token) {
                found.putIfAbsent(selector, token);
            }
            EventSkip.coreValue(ctx);
        }
        return found;
    }

    /** Whether {@code pin}, written for the selector {@code name}, is the value {@code found} holds there. */
    private boolean samePin(String name, String pin, Map<String, TokenEvent> found) {
        for (Selector selector : selectors) {
            if (selector.name().equals(Unicode.nfc(name)) && found.get(selector.name()) != null) {
                Object written = decode(selector, pin);
                return written != null && written.equals(decode(selector, found.get(selector.name()).text()));
            }
        }
        return false;
    }

    private Object decode(Selector selector, String text) {
        try {
            return ValueIdentity.of(atoms, selector.parser().read(text));
        } catch (AtomTypeException notThisType) {
            return null;
        }
    }

    /** The selectors named as a document's author would read them back -- one field, or the tuple of them. */
    private String named() {
        return selectors.size() == 1 ? selectors.get(0).name()
                : "(" + selectors.stream().map(Selector::name).reduce((a, b) -> a + ", " + b).orElse("") + ")";
    }

    /** A pin, or a tuple of pins, rendered for a diagnostic. */
    private static String render(List<Object> key) {
        return key.size() == 1 ? pin(key.get(0))
                : "(" + key.stream().map(RecordMemberDispatchReader::pin).reduce((a, b) -> a + ", " + b).orElse("") + ")";
    }

    /** One pin as written: a reference by its text, any other value by its own spelling. */
    private static String pin(Object pin) {
        return pin instanceof io.ltr8.tson.schema.meta.TypeRef reference ? reference.text() : String.valueOf(pin);
    }
}
