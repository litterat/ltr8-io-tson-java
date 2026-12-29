package io.ltr8.tson.schema.atom;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The reads and writes of every atom of a family beside its natural one, unbound, per atom class: a read of
 * {@code V} a handle of type {@code (C,CharSequence,int,int)V} and a write one of type {@code (C,StringBuilder,V)void},
 * for the atom class {@code C}. A family states its own ({@link #stated}); a caller's are registered on its type
 * constructor's builder ({@link AtomTypeConstructor.Builder}), on every class alike. The natural type's read and write
 * are the atom's own methods, which {@link RuntimeAtom} binds, so a table holding them would hold them twice. Each
 * atom's constructor binds its own class's to the atom, which runs no reflection. Immutable.
 *
 * <p>A family of one atom class has that class as {@code A}; a family of several has their common supertype, which
 * is what a registered read or write is handed, and every class's table takes a registration or none does.
 *
 * @param <A> the atom class, or the atom classes' common supertype
 */
public final class AtomMethods<A extends RuntimeAtom<?, ?>> {

    /** One atom class's table: its natural type and its other reads and writes. */
    private record Table(Class<?> naturalType, Map<Class<?>, MethodHandle> readers,
                         Map<Class<?>, MethodHandle> writers) {
    }

    /**
     * A table bound to one atom, its natural read and write apart: each read {@code (CharSequence,int,int)V}, each
     * write {@code (StringBuilder,V)void}.
     */
    record Bound(Class<?> naturalType, Map<Class<?>, MethodHandle> readers, Map<Class<?>, MethodHandle> writers) {
    }

    private final Class<A> atomClass;
    private final Map<Class<?>, Table> classes;

    private AtomMethods(Class<A> atomClass, Map<Class<?>, Table> classes) {
        this.atomClass = atomClass;
        this.classes = classes;
    }

    /**
     * A family's table, of no atom class yet: each is added with its natural type ({@link #atom}), then its other
     * reads and writes ({@link #reads}, {@link #writes}).
     */
    public static <A extends RuntimeAtom<?, ?>> AtomMethods<A> stated(Class<A> atomClass) {
        return new AtomMethods<>(atomClass, Map.of());
    }

    /**
     * These with {@code type}, an atom class of the family, whose natural type is {@code naturalType}: what its own
     * read returns, the read a position with no target in mind takes.
     *
     * @throws IllegalArgumentException where {@code type} is no {@code A}, or is here already
     */
    public AtomMethods<A> atom(Class<? extends A> type, Class<?> naturalType) {
        if (!atomClass.isAssignableFrom(type)) {
            throw new IllegalArgumentException(type.getName() + " is no " + atomClass.getName());
        }
        if (classes.containsKey(type) || naturalType.isPrimitive()) {
            throw new IllegalArgumentException(type.getName() + " is stated already, or its natural type "
                    + naturalType.getTypeName() + " is primitive");
        }
        Map<Class<?>, Table> more = new LinkedHashMap<>(classes);
        more.put(type, new Table(naturalType, Map.of(), Map.of()));
        return new AtomMethods<>(atomClass, Collections.unmodifiableMap(more));
    }

    /**
     * These with {@code read}, of type {@code (C,CharSequence,int,int)V} for a supertype {@code C} of {@code type},
     * as {@code type}'s read of {@code V}.
     *
     * @throws IllegalArgumentException where {@code type} is not here, {@code read} is of another shape, or
     *         {@code V} is read already, the natural type by the atom's own read
     */
    public AtomMethods<A> reads(Class<? extends A> type, MethodHandle read) {
        MethodType given = read.type();
        Class<?> value = given.returnType();
        if (value == void.class || given.parameterCount() != 4 || !given.parameterType(0).isAssignableFrom(type)
                || !given.dropParameterTypes(0, 1).equals(MethodType.methodType(value, CharSequence.class, int.class,
                int.class))) {
            throw new IllegalArgumentException("A read of " + type.getSimpleName() + " is a handle of type ("
                    + type.getSimpleName() + ",CharSequence,int,int)V; " + given + " is not");
        }
        return withOne(type, value, read.asType(given.changeParameterType(0, type)), true);
    }

    /**
     * These with {@code write}, of type {@code (C,StringBuilder,V)void} for a supertype {@code C} of {@code type},
     * as {@code type}'s write of {@code V}.
     *
     * @throws IllegalArgumentException where {@code type} is not here, {@code write} is of another shape, or
     *         {@code V} is written already, the natural type by the atom's own write
     */
    public AtomMethods<A> writes(Class<? extends A> type, MethodHandle write) {
        MethodType given = write.type();
        if (given.returnType() != void.class || given.parameterCount() != 3
                || !given.parameterType(0).isAssignableFrom(type) || given.parameterType(1) != StringBuilder.class) {
            throw new IllegalArgumentException("A write of " + type.getSimpleName() + " is a handle of type ("
                    + type.getSimpleName() + ",StringBuilder,V)void; " + given + " is not");
        }
        return withOne(type, given.parameterType(2), write.asType(given.changeParameterType(0, type)), false);
    }

    /**
     * The reads and writes of a family whose atoms hold a format object, each a handle straight onto the format's own
     * method: for a primitive, which a lambda would box. {@code accessor} is the atoms' public or {@code lookup}-reached
     * method of no arguments returning their {@code formatClass}; the format's methods are reached publicly.
     *
     * @throws IllegalArgumentException where {@code lookup} reaches no such accessor
     */
    public static Through through(MethodHandles.Lookup lookup, Class<?> atomClass, String accessor,
            Class<?> formatClass) {
        try {
            return new Through(lookup.findVirtual(atomClass, accessor, MethodType.methodType(formatClass)));
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(atomClass.getName() + " has no " + accessor + "() of "
                    + formatClass.getName() + " that the lookup reaches", e);
        }
    }

    /** A family's handles through its atoms' format ({@link #through}). */
    public static final class Through {

        /** {@code (C)F}: the atom's format. */
        private final MethodHandle format;

        private Through(MethodHandle format) {
            this.format = format;
        }

        /**
         * {@code (C,CharSequence,int,int)type}: the format's slice read {@code name} of the atom's format.
         *
         * @throws IllegalArgumentException where the format has no public such method
         */
        public MethodHandle read(String name, Class<?> type) {
            return onFormat(name, MethodType.methodType(type, CharSequence.class, int.class, int.class));
        }

        /**
         * {@code (C,StringBuilder,type)void}: the format's {@code write} of {@code type} to the atom's format.
         *
         * @throws IllegalArgumentException where the format has no public such method
         */
        public MethodHandle write(Class<?> type) {
            return onFormat("write", MethodType.methodType(void.class, StringBuilder.class, type));
        }

        private MethodHandle onFormat(String name, MethodType type) {
            Class<?> formatClass = format.type().returnType();
            try {
                return MethodHandles.filterArguments(MethodHandles.publicLookup().findVirtual(formatClass, name,
                        type), 0, format);
            } catch (ReflectiveOperationException e) {
                throw new IllegalArgumentException(formatClass.getName() + " has no public " + name + type, e);
            }
        }
    }

    /** The atom class, or the atom classes' common supertype: what a registered read or write is handed. */
    public Class<A> atomClass() {
        return atomClass;
    }

    /**
     * Refuses a family's table that has no class.
     *
     * @throws IllegalArgumentException where it has none
     */
    void requireComplete() {
        if (classes.isEmpty()) {
            throw new IllegalArgumentException(atomClass.getName() + " names no atom class");
        }
    }

    /** These with {@code read}, of type {@code (A,CharSequence,int,int)V}, as the read of {@code V} on every class. */
    AtomMethods<A> withReader(MethodHandle read) {
        return withEvery(read.type().returnType(), read, true);
    }

    /** These with {@code write}, of type {@code (A,StringBuilder,V)void}, as the write of {@code V} on every one. */
    AtomMethods<A> withWriter(MethodHandle write) {
        return withEvery(write.type().parameterType(2), write, false);
    }

    private AtomMethods<A> withEvery(Class<?> value, MethodHandle handle, boolean read) {
        Map<Class<?>, Table> more = new LinkedHashMap<>();
        classes.forEach((atom, table) -> {
            refuseNatural(value, atom, table.naturalType());
            more.put(atom, refusedBy(atom, () -> added(table, value,
                    handle.asType(handle.type().changeParameterType(0, atom)), read)));
        });
        return new AtomMethods<>(atomClass, Collections.unmodifiableMap(more));
    }

    private AtomMethods<A> withOne(Class<?> atom, Class<?> value, MethodHandle handle, boolean read) {
        Table table = classes.get(atom);
        if (table == null) {
            throw new IllegalArgumentException(atom.getName() + " is not stated here");
        }
        Map<Class<?>, Table> more = new LinkedHashMap<>(classes);
        more.put(atom, added(table, value, handle, read));
        return new AtomMethods<>(atomClass, Collections.unmodifiableMap(more));
    }

    private static Table added(Table table, Class<?> value, MethodHandle handle, boolean read) {
        Map<Class<?>, MethodHandle> handles = new LinkedHashMap<>(read ? table.readers() : table.writers());
        if (value == table.naturalType() || handles.putIfAbsent(value, handle) != null) {
            throw new IllegalArgumentException(value.getTypeName() + " is " + (read ? "read" : "written") + " already");
        }
        Map<Class<?>, MethodHandle> done = Collections.unmodifiableMap(handles);
        return read ? new Table(table.naturalType(), done, table.writers())
                : new Table(table.naturalType(), table.readers(), done);
    }

    Class<?> naturalType(Class<?> atom) {
        return tableOf(atom).naturalType();
    }

    /**
     * {@code atom}'s class's reads and writes beside its natural ones, bound to it.
     *
     * @throws IllegalArgumentException where its class is none of these
     */
    Bound bind(RuntimeAtom<?, ?> atom) {
        Table table = tableOf(atom.getClass());
        Map<Class<?>, MethodHandle> readers = new LinkedHashMap<>();
        Map<Class<?>, MethodHandle> writers = new LinkedHashMap<>();
        table.readers().forEach((type, read) -> readers.put(type, read.bindTo(atom)));
        table.writers().forEach((type, write) -> writers.put(type, write.bindTo(atom)));
        return new Bound(table.naturalType(), readers, writers);
    }

    private Table tableOf(Class<?> atom) {
        Table table = classes.get(atom);
        if (table == null) {
            throw new IllegalArgumentException(this + " are not " + atom.getName() + "'s");
        }
        return table;
    }

    /** A supertype of the natural type would capture the read and write a tree or an Object component asks for. */
    private void refuseNatural(Class<?> type, Class<?> atom, Class<?> natural) {
        if (type != natural && !type.isPrimitive() && type.isAssignableFrom(natural)) {
            throw new IllegalArgumentException(type.getTypeName() + " is a supertype of the natural type "
                    + natural.getTypeName() + whose(atom) + ", whose read and write a tree or an Object component "
                    + "asks for");
        }
    }

    private Table refusedBy(Class<?> atom, Supplier<Table> added) {
        try {
            return added.get();
        } catch (IllegalArgumentException refused) {
            if (classes.size() == 1) {
                throw refused;
            }
            throw new IllegalArgumentException(atom.getSimpleName() + " refuses it: " + refused.getMessage(),
                    refused);
        }
    }

    /** Which class's natural type, where a family has several. */
    private String whose(Class<?> atom) {
        return classes.size() == 1 ? "" : " of " + atom.getSimpleName();
    }

    @Override
    public String toString() {
        return "AtomMethods[" + atomClass.getName() + "]";
    }
}
