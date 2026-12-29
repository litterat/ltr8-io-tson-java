package io.ltr8.tson.schema.atom;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

/**
 * The lossless-widening order over Java types: {@code A} reaches {@code B} where a value of {@code A} becomes one of
 * {@code B} by primitive widenings that lose nothing, then at most one boxing or a {@code long}'s {@link BigInteger},
 * then a {@code BigInteger}'s {@link BigDecimal}, then reference widening. Every integer is exactly a decimal, so an
 * integral type reaches {@code BigDecimal}; a {@code float} or {@code double} does not, since NaN and the infinities
 * are none. Unboxing is never a step, so no reference type reaches a primitive one.
 *
 * <p>{@code MethodHandle.asType} also performs the widenings this order excludes, so the order alone decides a pair,
 * and {@code asType} only carries out a pair the order has approved.
 */
final class Widening {

    /**
     * Each primitive type's lossless widenings, transitively and nearest first. Built from the direct steps rather than
     * JLS 5.1.2's table: {@code int} to {@code float}, and {@code long} to {@code float} or {@code double}, are
     * widenings there that round, and are not steps here.
     */
    private static final Map<Class<?>, List<Class<?>>> WIDER = closure(Map.of(
            boolean.class, List.of(),
            byte.class, List.of(short.class),
            short.class, List.of(int.class),
            char.class, List.of(int.class),
            int.class, List.of(long.class, double.class),
            long.class, List.of(),
            float.class, List.of(double.class),
            double.class, List.of()));

    private static final Map<Class<?>, Class<?>> BOX = Map.of(
            boolean.class, Boolean.class,
            byte.class, Byte.class,
            short.class, Short.class,
            char.class, Character.class,
            int.class, Integer.class,
            long.class, Long.class,
            float.class, Float.class,
            double.class, Double.class);

    /** A {@code long} as the {@link BigInteger} of its value, the one step to a reference type that is no box. */
    private static final MethodHandle BIG_INTEGER;

    /** A {@code BigInteger} as the {@link BigDecimal} of its value, at scale zero. */
    private static final MethodHandle BIG_DECIMAL;

    static {
        try {
            BIG_INTEGER = MethodHandles.publicLookup().findStatic(BigInteger.class, "valueOf",
                    MethodType.methodType(BigInteger.class, long.class));
            BIG_DECIMAL = MethodHandles.publicLookup().findConstructor(BigDecimal.class,
                    MethodType.methodType(void.class, BigInteger.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Widening() {
    }

    /**
     * The read of {@code target} among {@code offered}, each keyed by the type it returns: the read of {@code target},
     * or else of the one offered type nearest below it, answering {@code target}. A read's parameters are kept as
     * they are.
     *
     * @return a handle of the offered read's parameters, returning exactly {@code target}
     * @throws AtomBindException where no read reaches {@code target}, or two or more nearest ones tie
     */
    static MethodHandle reader(Map<Class<?>, MethodHandle> offered, Class<?> target) throws AtomBindException {
        MethodHandle exact = offered.get(target);
        if (exact != null) {
            return exact;
        }
        return returning(offered.get(nearest(offered.keySet(), target, "reader", "reaches", "reads",
                Widening::reaches)), target);
    }

    /**
     * The write of {@code type} among {@code offered}, each keyed by the type of its parameter 1, which follows the
     * sink: the write of {@code type}, or else of the one offered type nearest above it, or of the primitive
     * {@code type} is the box of.
     *
     * @return a handle of the offered write's parameters, its parameter 1 exactly {@code type}
     * @throws AtomBindException where no write takes {@code type}, or two or more nearest ones tie
     */
    static MethodHandle writer(Map<Class<?>, MethodHandle> offered, Class<?> type) throws AtomBindException {
        MethodHandle exact = offered.get(type);
        if (exact != null) {
            return exact;
        }
        // Unboxing is a last step, taken only where no write is reached by widening: as a step of the order it would
        // have a box and its primitive each cover the other, and neither be nearest.
        Class<?> primitive = unboxed(type);
        if (primitive != null && offered.containsKey(primitive)
                && offered.keySet().stream().noneMatch(write -> reaches(type, write))) {
            return taking(offered.get(primitive), type);
        }
        Class<?> chosen = nearest(offered.keySet(), type, "writer", "takes", "writes",
                (write, from) -> reaches(from, write));
        return taking(offered.get(chosen), type);
    }

    private static boolean reaches(Class<?> from, Class<?> to) {
        if (from == to) {
            return true;
        }
        if (!from.isPrimitive()) {
            return !to.isPrimitive() && (to.isAssignableFrom(from) || from == BigInteger.class && decimal(to));
        }
        if (to.isPrimitive()) {
            return WIDER.get(from).contains(to);
        }
        return boxedThrough(from, to) != null || bigInteger(from, to);
    }

    /** Whether the primitive {@code from} reaches {@code to} as a {@link BigInteger}: an integral type up to long. */
    private static boolean bigInteger(Class<?> from, Class<?> to) {
        return reaches(BigInteger.class, to) && (from == long.class || WIDER.get(from).contains(long.class));
    }

    /** Whether {@code to} holds a {@link BigDecimal} and no {@link BigInteger}, so a {@code BigInteger} converts. */
    private static boolean decimal(Class<?> to) {
        return to.isAssignableFrom(BigDecimal.class) && !to.isAssignableFrom(BigInteger.class);
    }

    /** {@code handle} answering {@code to}, where its return type reaches {@code to}. */
    private static MethodHandle returning(MethodHandle handle, Class<?> to) {
        Class<?> from = handle.type().returnType();
        if (from.isPrimitive() && !to.isPrimitive()) {
            Class<?> boxed = boxedThrough(from, to);
            handle = boxed != null ? handle.asType(handle.type().changeReturnType(boxed))
                    : MethodHandles.filterReturnValue(handle.asType(handle.type().changeReturnType(long.class)),
                            BIG_INTEGER);
        }
        if (handle.type().returnType() == BigInteger.class && decimal(to)) {
            handle = MethodHandles.filterReturnValue(handle, BIG_DECIMAL);
        }
        return handle.asType(handle.type().changeReturnType(to));
    }

    /** The primitive {@code type} is the box of, or {@code null} where it is none. */
    private static Class<?> unboxed(Class<?> type) {
        for (Map.Entry<Class<?>, Class<?>> entry : BOX.entrySet()) {
            if (entry.getValue() == type) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * The write {@code handle} taking {@code from} as its value, its parameter 1, where {@code from} reaches that
     * parameter's type, or is that primitive's box.
     */
    private static MethodHandle taking(MethodHandle handle, Class<?> from) {
        Class<?> to = handle.type().parameterType(1);
        if (decimal(to) && (from == BigInteger.class || from.isPrimitive() && boxedThrough(from, to) == null)) {
            handle = MethodHandles.filterArguments(handle.asType(handle.type().changeParameterType(1,
                    BigDecimal.class)), 1, BIG_DECIMAL);
            to = BigInteger.class;
        }
        if (from.isPrimitive() && !to.isPrimitive()) {
            Class<?> boxed = boxedThrough(from, to);
            handle = boxed != null ? handle.asType(handle.type().changeParameterType(1, boxed))
                    : MethodHandles.filterArguments(handle.asType(handle.type().changeParameterType(1,
                            BigInteger.class)), 1, BIG_INTEGER);
        }
        return handle.asType(handle.type().changeParameterType(1, from));
    }

    /**
     * The one candidate, an offered type that {@code covers} {@code wanted}, that covers no other candidate: on the
     * read side the greatest offered type below the target, on the write side the least above it. An offered
     * {@code wanted} is always that one, since the order is antisymmetric, so exact needs no case of its own.
     */
    private static Class<?> nearest(Collection<Class<?>> offered, Class<?> wanted, String kind, String verb,
            String offers, BiPredicate<Class<?>, Class<?>> covers) throws AtomBindException {
        List<Class<?>> candidates = offered.stream().filter(type -> covers.test(type, wanted)).toList();
        List<Class<?>> nearest = candidates.stream()
                .filter(type -> candidates.stream().noneMatch(other -> other != type && covers.test(type, other)))
                .toList();
        if (nearest.size() == 1) {
            return nearest.getFirst();
        }
        String offeredTypes = offered.isEmpty() ? "nothing" : names(List.copyOf(offered));
        if (nearest.isEmpty()) {
            throw new AtomBindException(String.format("No %s %s %s: the format %s %s", kind, verb,
                    wanted.getTypeName(), offers, offeredTypes));
        }
        throw new AtomBindException(String.format("The %ss of %s tie for %s: the format %s %s", kind,
                names(nearest), wanted.getTypeName(), offers, offeredTypes));
    }

    private static String names(List<Class<?>> types) {
        return types.stream().map(Class::getTypeName).collect(Collectors.joining(", "));
    }

    /**
     * The nearest primitive type {@code from} widens to whose box reaches the reference type {@code to}, or
     * {@code null} where none does. {@code asType} boxes a primitive only to its own box, so a path such as
     * {@code int} to {@code Long} widens to {@code long} first.
     */
    private static Class<?> boxedThrough(Class<?> from, Class<?> to) {
        if (to.isAssignableFrom(BOX.get(from))) {
            return from;
        }
        for (Class<?> wider : WIDER.get(from)) {
            if (to.isAssignableFrom(BOX.get(wider))) {
                return wider;
            }
        }
        return null;
    }

    private static Map<Class<?>, List<Class<?>>> closure(Map<Class<?>, List<Class<?>>> steps) {
        Map<Class<?>, List<Class<?>>> closed = new HashMap<>();
        for (Class<?> start : steps.keySet()) {
            List<Class<?>> reached = new ArrayList<>(steps.get(start));
            for (int i = 0; i < reached.size(); i++) {
                for (Class<?> next : steps.get(reached.get(i))) {
                    if (!reached.contains(next)) {
                        reached.add(next);
                    }
                }
            }
            closed.put(start, List.copyOf(reached));
        }
        return Map.copyOf(closed);
    }
}
