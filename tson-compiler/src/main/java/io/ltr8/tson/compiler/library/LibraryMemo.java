package io.ltr8.tson.compiler.library;

import io.ltr8.tson.schema.TsonLibrary;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * A value that is a function of a list of libraries alone, computed once per list and shared by every caller asking
 * for that list. It holds the {@code capacity} lists asked for most recently and drops the least recently asked:
 * libraries are values a caller may build and drop, and an entry holds its libraries, so an unbounded memo would keep
 * every list a process ever asked for. A dropped list costs its next caller a computation, never a different answer.
 *
 * <p>Concurrent callers for one list wait for one computation; callers for different lists do not wait for each
 * other. A computation that throws is not held: each caller asking afterwards computes again, and meets the same
 * failure the same way.
 */
public final class LibraryMemo<V> {

    private final Function<List<TsonLibrary>, V> compute;

    /** Guarded by itself; access-ordered, so the eldest entry is the one asked for least recently. */
    private final Map<Key, Slot<V>> slots;

    public LibraryMemo(int capacity, Function<List<TsonLibrary>, V> compute) {
        if (capacity < 1) {
            throw new IllegalArgumentException("a memo holds at least one list, not " + capacity);
        }
        this.compute = Objects.requireNonNull(compute, "compute");
        this.slots = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Key, Slot<V>> eldest) {
                return size() > capacity;
            }
        };
    }

    /** The value for {@code libraries}, in their order, computed on the first call for that list. */
    public V get(List<TsonLibrary> libraries) {
        Key key = new Key(List.copyOf(libraries));
        Slot<V> slot;
        synchronized (slots) {
            slot = slots.computeIfAbsent(key, k -> new Slot<>());
        }
        // The slot's own monitor, never the map's, is held across the computation: a link takes tens of milliseconds,
        // and a caller for another list must not wait for it.
        synchronized (slot) {
            if (slot.value == null) {
                boolean computed = false;
                try {
                    slot.value = Objects.requireNonNull(compute.apply(key.libraries), "computed");
                    computed = true;
                } finally {
                    if (!computed) {
                        synchronized (slots) {
                            slots.remove(key, slot);
                        }
                    }
                }
            }
            return slot.value;
        }
    }

    int held() {
        synchronized (slots) {
            return slots.size();
        }
    }

    private static final class Slot<V> {
        /** Guarded by the slot. */
        private V value;
    }

    /**
     * A list compared library by library by identity, whatever equality {@link TsonLibrary} has: two libraries
     * stating one id can differ in their text's supplier, their parsers and the classes they bind, and a value
     * computed from one is not the other's.
     */
    private record Key(List<TsonLibrary> libraries) {

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key key) || key.libraries.size() != libraries.size()) {
                return false;
            }
            for (int i = 0; i < libraries.size(); i++) {
                if (key.libraries.get(i) != libraries.get(i)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            int hash = 1;
            for (TsonLibrary library : libraries) {
                hash = 31 * hash + System.identityHashCode(library);
            }
            return hash;
        }
    }
}
