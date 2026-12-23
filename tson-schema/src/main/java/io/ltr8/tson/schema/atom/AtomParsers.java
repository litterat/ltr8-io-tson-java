package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.atom.parser.BooleanParser;
import io.ltr8.tson.schema.atom.parser.EnumParser;
import io.ltr8.tson.schema.atom.parser.TypeRefParser;
import io.ltr8.tson.schema.atom.parser.ValueRefParser;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Top;
import java.util.List;
import java.util.Optional;

/**
 * A resolved atom body to the {@link AtomType} that parses tokens against it -- the answer to "does this
 * token satisfy this type?" for a caller that holds a schema-model body and the vocabulary it reads in, a linked
 * schema's registry's ({@code TsonSchemaRegistry.atoms()}).
 *
 * <p><b>Distinct from {@link AtomVocabulary#forName}, which answers a different question.</b> That maps
 * a <em>name</em> ({@code int32}) to a parser with the constraints §5 fixes for it; this maps a
 * <em>body</em> ({@code IntegerType(size: {bits: 32, signed: true})}) to a parser carrying whatever
 * constraints the schema actually resolved -- so a user's own {@code !integer ^ { max: 100 }} is parsed
 * against its own maximum, which no name-keyed table could know about.
 *
 * <p><b>And distinct from the reader stack's own factories</b>, which take a name and a
 * {@code ValueReaderContext} because they build a {@code TsonTypeReader} that pulls
 * events and reports diagnostics. Nothing here reads a stream: the token is already in hand. That is what
 * lets a phase running before compilation -- {@code TsonSchemaLinker}, checking a field's {@code ~}/{@code =}
 * value against the field's declared type -- ask the question at all.
 *
 * <p><b>An empty result means "not a scalar type", never "unsupported".</b> A record, container or choice body
 * has no token-level answer to give, and neither does {@code void}. A caller is expected to
 * have its own handling for one rather than to treat the absence as a failure.
 */
public final class AtomParsers {

    private static final AtomVocabulary KERNEL = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private AtomParsers() {
    }

    /**
     * The parser for an entry with body {@code body}, or empty if that entry is not a scalar type.
     *
     * <p><b>{@code void} yields nothing.</b> It is the type with no value, so no token is one.
     */
    public static Optional<AtomType<?>> forType(AtomVocabulary atoms, Top body) {
        return forType(atoms, body, Normalization.NONE);
    }

    /** {@link #forType(AtomVocabulary, Top)} in {@link TsonKernel#LIBRARY}'s atoms alone, for a kernel constant. */
    public static Optional<AtomType<?>> forType(Top body) {
        return forType(KERNEL, body);
    }

    /**
     * {@link #forType(AtomVocabulary, Top)}, with the form an enum matches its members in: its name type's {@code
     * normalization} ([TSON-SCHEMA] §5.5), which the body does not carry -- {@code enum_type.name_type} names an
     * entry the governing meta may hold, which only linking sees, so the caller supplies what linking recorded
     * ({@code TsonSchema.enumForms}). Ignored for every other body.
     *
     * <p>A reference that names values is this library's gap here, an {@link UnsupportedOperationException}: these
     * callers judge a value a schema writes (an application's argument, a discriminator's pin) by its token before the
     * schema links, and such a reference's value is judged by what its name reaches, which only the schema's own link
     * can follow -- the linker judges a field's {@code ~}/{@code =} there itself.
     */
    public static Optional<AtomType<?>> forType(AtomVocabulary atoms, Top body, Normalization enumForm) {
        if (body instanceof RefBody reference && !reference.namesTypes()) {
            throw new UnsupportedOperationException("a value a schema writes at a reference-typed position ('meta.ref<"
                    + reference.of().text()
                    + ">') is not yet judged: a reference's value is judged by what its name reaches");
        }
        return forRead(atoms, body, enumForm);
    }

    /**
     * How a value read at a position typed by {@code body} reads in a schema document's value -- a constructor's or
     * a value entry's payload -- where that differs from a data document's ({@link #forRead}): a reference that names
     * types reads the type-name grammar alone ({@link TypeRefParser#namesOnly}), and one that names values its qualified
     * name alone ({@link ValueRefParser#namesOnly}). A name there resolves in the schema being resolved, which the
     * closure the reference was linked over does not hold, so the read records it and the schema's link judges it
     * ([TSON-SCHEMA] §4.2, §5.12).
     * Empty for every other body, which reads alike in both.
     */
    public static Optional<AtomType<?>> inSchemaDocument(Top body) {
        return switch (body) {
            case RefBody reference -> Optional.of(reference.namesTypes() ? TypeRefParser.namesOnly(reference)
                    : ValueRefParser.namesOnly(reference));
            default -> Optional.empty();
        };
    }

    /**
     * {@link #forRead} for the entry {@code name} declares: {@code boolean}, an enum of {@code true} and {@code false},
     * reads the host value its members stand for, a {@code Boolean}, through the vocabulary's own parser, so it reads
     * alike with a schema and without one; every other entry reads as its body does.
     */
    public static Optional<AtomType<?>> forEntry(AtomVocabulary atoms, String name, Top body,
            Normalization enumForm) {
        if (body instanceof EnumBody && BooleanParser.TYPENAME.equals(name)) {
            return Optional.of(BooleanParser.INSTANCE);
        }
        return forRead(atoms, body, enumForm);
    }

    /**
     * {@link #forType(AtomVocabulary, Top, Normalization)} for a position a data document is read at, where a
     * reference that names values is read too: its closure is the reading document's.
     */
    public static Optional<AtomType<?>> forRead(AtomVocabulary atoms, Top body, Normalization enumForm) {
        return body instanceof EnumBody enumeration
                ? Optional.of(new EnumParser(enumeration, enumForm))
                : atoms.forBody(body);
    }
}
