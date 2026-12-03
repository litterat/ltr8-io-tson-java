package io.ltr8.tson.schema;

import java.util.Optional;

/**
 * Resolves a {@code !!import} target to an already-registered {@link TsonSchema}, keyed by
 * canonical identity ({@code [TSON-DATA] §2.2.1}) rather than the raw URI a document wrote -- the
 * same identity {@link TsonSchemaRegistry#register} keys its own entries under, so a loader and the
 * registry it's attached to always agree on what "the same schema" means. Returns a linked schema because
 * {@link TsonSchemaRegistry} only ever stores linked schemas -- there's no other kind of thing a lookup by identity
 * could find.
 *
 * <p>A {@link TsonSchemaRegistry} is one. The linker takes the registry itself, since the schema it links links back to
 * it ({@link TsonSchema#registry()}), and so does a JSON processor, which reads under the registry's config.
 */
@FunctionalInterface
public interface TsonSchemaLoader {

    Optional<TsonSchema> load(String canonicalIdentity);
}
