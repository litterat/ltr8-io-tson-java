package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.atom.parser.BooleanParser;
import io.ltr8.tson.schema.atom.parser.EnumParser;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.unicode.identifier.Normalization;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A resolved atom body to the {@link CompiledAtom} a processor holds for it -- the answer to "does this token satisfy
 * this type?" for a caller holding a schema-model body, in the vocabulary its schema reads in. Each is built on the
 * first ask and held for as long as this is.
 *
 * <p><b>Distinct from {@link AtomVocabulary#forName}, which answers a different question.</b> That maps a
 * <em>name</em> ({@code int32}) to a parser with the constraints §5 fixes for it; this maps a <em>body</em> ({@code
 * IntegerType(size: {bits: 32, signed: true})}) to one carrying whatever constraints the schema actually resolved --
 * so a user's own {@code !integer ^ { max: 100 }} is parsed against its own maximum, which no name-keyed table could
 * know about.
 *
 * <p><b>And distinct from the reader stack's own factories</b>, which build a reader that pulls events and reports
 * diagnostics. Nothing here reads a stream: the token is already in hand. That is what lets a phase running before
 * compilation -- {@code TsonSchemaLinker}, checking a field's {@code ~}/{@code =} value against the field's declared
 * type -- ask the question at all.
 *
 * <p><b>Held by the body object, never by its value.</b> A {@link RefBody}'s equality leaves out the index its parser
 * judges with, which linking computes over each schema's own closure, so two equal references are two parsers. A
 * holder's lifetime is therefore what bounds it: a linked schema holds one for its own bodies, a link one for the
 * bodies it checks.
 *
 * <p><b>An empty result means "not a scalar type", never "unsupported".</b> A record, container or choice body has no
 * token-level answer to give, and neither does {@code void}, whose reading depends on a sentinel no token is. A
 * caller is expected to have its own handling for one rather than to treat the absence as a failure.
 *
 * <p>A hit takes no lock: a race on a miss builds twice and keeps the first.
 */
public final class CompiledAtoms {

    private final AtomVocabulary vocabulary;
    private final Map<Key, CompiledAtom> held = new ConcurrentHashMap<>();

    public CompiledAtoms(AtomVocabulary vocabulary) {
        this.vocabulary = vocabulary;
    }

    /** The vocabulary each atom is compiled in. */
    public AtomVocabulary vocabulary() {
        return vocabulary;
    }

    /**
     * The atom an entry with body {@code body} is, or empty if that entry is not a scalar type.
     *
     * <p><b>{@code void} yields nothing.</b> It is the type with no value, so no token is one.
     */
    public Optional<CompiledAtom> forType(Top body) {
        return forType(body, Normalization.NONE);
    }

    /**
     * {@link #forType(Top)}, with the form an enum matches its members in: its name type's {@code normalization}
     * ([TSON-SCHEMA] §5.5), which the body does not carry -- {@code enum_type.name_type} names an entry the governing
     * meta may hold, which only linking sees, so the caller supplies what linking recorded ({@code
     * TsonSchema.enumForms}). Ignored for every other body.
     *
     * <p>A reference that names values is this library's gap here, an {@link UnsupportedOperationException}: these
     * callers judge a value a schema writes (an application's argument, a discriminator's pin) by its token before the
     * schema links, and such a reference's value is judged by what its name reaches, which only the schema's own link
     * can follow -- the linker judges a field's {@code ~}/{@code =} there itself.
     */
    public Optional<CompiledAtom> forType(Top body, Normalization enumForm) {
        if (body instanceof RefBody reference && !reference.namesTypes()) {
            throw new UnsupportedOperationException("a value a schema writes at a reference-typed position ('meta.ref<"
                    + reference.of().text()
                    + ">') is not yet judged: a reference's value is judged by what its name reaches");
        }
        return forRead(body, enumForm);
    }

    /**
     * {@link #forRead} for the entry {@code name} declares: {@code boolean}, an enum of {@code true} and {@code false},
     * reads the host value its members stand for, a {@code Boolean}, through the vocabulary's own parser, so it reads
     * alike with a schema and without one; every other entry reads as its body does.
     */
    public Optional<CompiledAtom> forEntry(String name, Top body, Normalization enumForm) {
        if (body instanceof EnumBody enumeration && BooleanParser.TYPENAME.equals(name)) {
            return Optional.of(compiled(new Key(enumeration, Normalization.NONE, true)));
        }
        return forRead(body, enumForm);
    }

    /**
     * {@link #forType(Top, Normalization)} for a position a data document is read at, where a reference that names
     * values is read too: its closure is the reading document's.
     */
    public Optional<CompiledAtom> forRead(Top body, Normalization enumForm) {
        if (body instanceof EnumBody enumeration) {
            return Optional.of(compiled(new Key(enumeration, enumForm, false)));
        }
        return vocabulary.familyOf(body).isEmpty() ? Optional.empty()
                : Optional.of(compiled(new Key((Atom) body, Normalization.NONE, false)));
    }

    private CompiledAtom compiled(Key key) {
        CompiledAtom cached = held.get(key);
        if (cached != null) {
            return cached;
        }
        CompiledAtom fresh = build(key);
        CompiledAtom raced = held.putIfAbsent(key, fresh);
        return raced != null ? raced : fresh;
    }

    private CompiledAtom build(Key key) {
        if (key.body instanceof EnumBody enumeration) {
            return CompiledAtom.of(enumeration,
                    key.hostValue ? BooleanParser.INSTANCE : new EnumParser(enumeration, key.enumForm));
        }
        return CompiledAtom.of(vocabulary.family(key.body.getClass()).orElseThrow(), key.body);
    }

    /**
     * A body by identity, with what else its parser depends on: an enum's form, and whether it reads {@code boolean}'s
     * host value.
     */
    private record Key(Atom body, Normalization enumForm, boolean hostValue) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && body == key.body && enumForm == key.enumForm
                    && hostValue == key.hostValue;
        }

        @Override
        public int hashCode() {
            return (System.identityHashCode(body) * 31 + enumForm.hashCode()) * 2 + (hostValue ? 1 : 0);
        }
    }
}
