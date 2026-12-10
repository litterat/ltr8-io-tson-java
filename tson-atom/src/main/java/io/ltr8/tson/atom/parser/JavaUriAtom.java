package io.ltr8.tson.atom.parser;

import io.ltr8.net.Iri;
import io.ltr8.net.JavaUriConversionException;
import io.ltr8.tson.atom.AtomType;
import java.net.URI;
import java.util.Optional;

/**
 * A URI or IRI family read into {@code java.net.URI}: the family judges the text, and the value it reads to is then
 * held as a {@code URI} by {@link Iri#toJavaUri}, or refused as a binding failure ({@link IllegalArgumentException})
 * where RFC 2396 cannot hold it. A host type's entry in its own right ({@code HostAtoms}), so it answers {@link
 * #boundTo} as a family does: {@code URI} itself, the {@link Iri} the family reads, and the text as written.
 *
 * @param family the family that judges the text
 */
record JavaUriAtom(AtomTypeParser<Iri> family) implements AtomType<URI> {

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
        return value.toString();
    }

    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return target == URI.class ? Optional.of(this) : family.boundTo(target);
    }
}
