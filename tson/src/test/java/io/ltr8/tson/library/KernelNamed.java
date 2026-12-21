package io.ltr8.tson.library;

import io.ltr8.bind.annotation.Typename;

/** A class declaring a name the kernel declares. */
@Typename(name = "meta.record")
public record KernelNamed(long x) {
}
