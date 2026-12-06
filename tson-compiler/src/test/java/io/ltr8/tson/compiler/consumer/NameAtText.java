package io.ltr8.tson.compiler.consumer;

import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.meta.TypeRef;

/**
 * A vocabulary record that declares a {@link TypeRef} at a {@code text}-typed field -- the binding mistake
 * {@code ValuesByNameTest} refuses at compile: at an atom-typed position a token is a literal, never a reference.
 */
@Typename(name = "name_at_text")
public record NameAtText(TypeRef a) {
}
