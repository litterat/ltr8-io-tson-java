package io.ltr8.tson.internet;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConversionException;
import io.ltr8.internet.JavaUriConversionException;
import io.ltr8.tson.schema.atom.AtomType;
import java.net.URI;
import java.util.Optional;

/**
 * A URI or IRI family read into {@code java.net.URI}: the family judges the text, and the value it reads to is then
 * held as a {@code URI} by {@link Iri#toJavaUri}, or refused as a binding failure ({@link IllegalArgumentException})
 * where RFC 2396 cannot hold it. A host type's entry in its own right ({@link TsonInternet#LIBRARY} reads {@code URI}
 * through it), so it answers {@link #boundTo} as a family does: {@code URI} itself, the {@link Iri} the family reads,
 * and the text as written.
 *
 * <p>A {@code URI} is written as {@link Iri#fromJavaUri} reads it under the family's grammar, which is the text that
 * reads back to an equal {@code URI}, and one the grammar does not admit is a {@link
 * io.ltr8.tson.base.WriteException}.
 *
 * @param family  the family that judges the text
 * @param grammar the family's grammar
 */
record JavaUriAtom(AtomTypeParser<Iri> family, Iri.Grammar grammar) implements AtomType<URI> {

    @Override
    public URI read(String text) {
        try {
            return family.read(text).toJavaUri();
        } catch (JavaUriConversionException e) {
            throw new IllegalArgumentException("java.net.URI cannot hold it (" + e.reason() + ")", e);
        }
    }

    @Override
    public String write(URI value) {
        try {
            return Iri.fromJavaUri(value, grammar).text();
        } catch (IriConversionException e) {
            throw UriParser.unwritable(value.toString(), grammar, e.getCause());
        }
    }

    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return target == URI.class ? Optional.of(this) : family.boundTo(target);
    }
}
