/**
 * The kernel's type constructors: one per definition class of meta.tn's atoms, each giving the
 * {@link io.ltr8.tson.schema.atom.RuntimeAtom} held in a definition's place.
 *
 * <p>Exported, and every atom class public, because a constructor's reads and writes are found by a public lookup,
 * and a caller registers its own on the constructor class it names in {@code TsonKernel.builder()}.
 * {@link io.ltr8.tson.schema.atom.constructor.KernelAtoms} is the kernel's own atoms read with no registry.
 */
package io.ltr8.tson.schema.atom.constructor;
