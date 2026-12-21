package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.compiler.TsonCompiledVocabulary;
import io.ltr8.tson.schema.meta.Top;

/**
 * Finds the {@link ValueReaderFactory} that builds a reader for a resolved body. {@link ValueReaderFactoryRegistry}
 * is the one real implementation -- a fixed table covering the kernel's own closed constructor vocabulary and the
 * atom families, one instance per mode ({@link ValueReaderFactoryRegistry#tree}/{@link
 * ValueReaderFactoryRegistry#bind}). A compile dispatches each entry's own resolved body to its factory through one
 * such set; {@link TsonCompiledVocabulary} stands a body no factory backs in as a gap. Internal to {@code
 * tson-compiler} -- a consumer picks a read mode by which {@code TsonCompiledSchemaRegistry} they hold, never by
 * naming this type.
 */
public interface ValueReaderFactoryResolver {
    ValueReaderFactory resolve(Top body);
}
