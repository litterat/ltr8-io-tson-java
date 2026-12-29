package io.ltr8.tson.schema;

import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.unicode.identifier.Normalization;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * One declaration of a linked schema ({@link TsonSchema#entries}): its value, and what a merge, a resolution or a link
 * established about it that the value's Java shape cannot hold. An imported entry is carried as its own schema linked
 * it, so every fact here is the declaring schema's.
 *
 * <p>Apart from {@code value}, nothing here is a field of any constructor's record, so binding a value never fills it
 * and resolved output writes none of it ([TSON-SCHEMA] §8.1).
 *
 * @param value        the entry's value, as resolved and linked
 * @param facts        where and how it was written ({@link EntryFacts})
 * @param origin       the canonical identity ([TSON-DATA] §2.2.1) of the schema declaring it; empty for an entry of
 *                     a schema assembled by hand, which is that schema's own
 * @param restatements the fields it restates over a source its closed chain does not reach, for an importer's
 *                     resolution
 * @param enumForm     where it is an enum whose name type's {@code normalization} is not {@code NONE} ([TSON-SCHEMA]
 *                     §5.5), that form, which its readers match members in; {@code NONE} otherwise
 * @param nameType     where it is a record stating a {@code name_type} (§5.2), the value that type resolves to, which
 *                     its readers judge field names by
 * @param runtime      where its value is an atom whose record class a library constructs, the atom of that value,
 *                     which its readers read through
 */
public record Entry(Top value, EntryFacts facts, Optional<String> origin, List<Restatement> restatements,
                    Normalization enumForm, Optional<Top> nameType, Optional<RuntimeAtom<?, ?>> runtime) {

    public Entry {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(origin, "origin");
        restatements = List.copyOf(restatements);
        Objects.requireNonNull(enumForm, "enumForm");
        Objects.requireNonNull(nameType, "nameType");
        Objects.requireNonNull(runtime, "runtime");
        if (runtime.isPresent() && runtime.get().definition() != value) {
            throw new IllegalArgumentException("an entry's atom is its value's: " + runtime.get() + " is not of "
                    + value);
        }
    }

    /** An entry of a schema assembled by hand: its value, and nothing a resolution or a link would record. */
    public static Entry of(Top value) {
        return new Entry(value, EntryFacts.NONE, Optional.empty(), List.of(), Normalization.NONE, Optional.empty(),
                Optional.empty());
    }

    /**
     * A schema's entries holding {@code values}, each its own ({@link #of}), in order, the key annotations of an
     * {@link io.ltr8.bind.annotation.AnnotatedMap} kept.
     */
    public static Namespace<Entry> namespaceOf(Map<String, ? extends Top> values) {
        return Namespace.<Top>of(KernelNames.SCHEMA, values).mapValues(Entry::of);
    }

    /** Where it was declared: absent where no source text was read. */
    public Optional<SourcePosition> position() {
        return facts.position();
    }

    /**
     * The constructor its value applies: the tag its facts record, and otherwise the one its Java class is the body
     * of ({@link EntryFacts#constructorOf(Top)}).
     */
    public String constructor() {
        return facts.constructor().orElseGet(() -> EntryFacts.constructorOf(value));
    }

    /** This entry holding {@code value}, and its atom only where it is the atom of that very value. */
    public Entry withValue(Top value) {
        return new Entry(value, facts, origin, restatements, enumForm, nameType,
                runtime.filter(atom -> atom.definition() == value));
    }

    public Entry withFacts(EntryFacts facts) {
        return new Entry(value, facts, origin, restatements, enumForm, nameType, runtime);
    }

    public Entry withOrigin(String origin) {
        return new Entry(value, facts, Optional.of(origin), restatements, enumForm, nameType, runtime);
    }

    public Entry withRestatements(List<Restatement> restatements) {
        return new Entry(value, facts, origin, restatements, enumForm, nameType, runtime);
    }

    public Entry withEnumForm(Normalization enumForm) {
        return new Entry(value, facts, origin, restatements, enumForm, nameType, runtime);
    }

    public Entry withNameType(Optional<Top> nameType) {
        return new Entry(value, facts, origin, restatements, enumForm, nameType, runtime);
    }

    public Entry withRuntime(Optional<RuntimeAtom<?, ?>> runtime) {
        return new Entry(value, facts, origin, restatements, enumForm, nameType, runtime);
    }
}
