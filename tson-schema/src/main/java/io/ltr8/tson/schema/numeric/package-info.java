/**
 * The {@code numeric} namespace in the schema model, the kernel's members of it and numeric.tn's: {@link
 * io.ltr8.tson.schema.numeric.IntegerType} ({@code numeric.integer_type}) and its {@link
 * io.ltr8.tson.schema.numeric.IntegerSize}, declared by the kernel, and {@link
 * io.ltr8.tson.schema.numeric.DecimalType}, {@link io.ltr8.tson.schema.numeric.FloatType}, {@link
 * io.ltr8.tson.schema.numeric.RationalType} and {@link io.ltr8.tson.schema.numeric.ComplexType}, which numeric.tn
 * adds. Each is a constraint record of the kernel's {@code *_type} shape; the host values they read to are the JDK's
 * and {@code ltr8-number}'s ({@code io.ltr8.number}).
 *
 * <p>The kernel's classes here are bound by their entry's path, {@code numeric.integer_type} to {@code IntegerType},
 * as every kernel name binds into the package of the namespace that declares it; numeric.tn's by the name each
 * declares, as its library states them.
 */
package io.ltr8.tson.schema.numeric;
