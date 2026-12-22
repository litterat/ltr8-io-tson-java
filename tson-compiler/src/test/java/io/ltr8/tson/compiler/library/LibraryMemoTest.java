package io.ltr8.tson.compiler.library;

import io.ltr8.tson.schema.TsonLibrary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LibraryMemoTest {

    private static TsonLibrary library(String name) {
        return TsonLibrary.of("https://example.test/" + name + ".tn", "0".repeat(64), () -> "").build();
    }

    @Test
    void aListIsComputedOnceAndAnEqualListByIdentityFindsIt() {
        TsonLibrary a = library("a");
        TsonLibrary b = library("b");
        AtomicInteger computed = new AtomicInteger();
        LibraryMemo<Object> memo = new LibraryMemo<>(4, libraries -> {
            computed.incrementAndGet();
            return new Object();
        });

        Object first = memo.get(List.of(a, b));

        assertSame(first, memo.get(new ArrayList<>(List.of(a, b))));
        assertEquals(1, computed.get());
    }

    @Test
    void theListAskedForLeastRecentlyIsDroppedPastTheBound() {
        TsonLibrary a = library("a");
        TsonLibrary b = library("b");
        TsonLibrary c = library("c");
        LibraryMemo<Object> memo = new LibraryMemo<>(2, libraries -> new Object());
        Object held = memo.get(List.of(a));
        Object dropped = memo.get(List.of(b));

        memo.get(List.of(a));
        memo.get(List.of(c));

        assertEquals(2, memo.held());
        assertSame(held, memo.get(List.of(a)));
        assertNotSame(dropped, memo.get(List.of(b)));
    }

    @Test
    void aComputationThatThrowsIsNotHeld() {
        AtomicInteger computed = new AtomicInteger();
        LibraryMemo<Object> memo = new LibraryMemo<>(4, libraries -> {
            throw new IllegalStateException("refused " + computed.incrementAndGet());
        });
        List<TsonLibrary> list = List.of(library("a"));

        assertEquals("refused 1", assertThrows(IllegalStateException.class, () -> memo.get(list)).getMessage());
        assertEquals("refused 2", assertThrows(IllegalStateException.class, () -> memo.get(list)).getMessage());
        assertEquals(0, memo.held());
    }

    @Test
    void concurrentCallersForOneListShareOneComputation() throws Exception {
        AtomicInteger computed = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        LibraryMemo<Object> memo = new LibraryMemo<>(4, libraries -> {
            computed.incrementAndGet();
            entered.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new Object();
        });
        List<TsonLibrary> list = List.of(library("a"));
        ExecutorService threads = Executors.newFixedThreadPool(4);
        try {
            List<Future<Object>> results = new ArrayList<>();
            results.add(threads.submit(() -> memo.get(list)));
            entered.await();
            for (int i = 0; i < 3; i++) {
                results.add(threads.submit(() -> memo.get(list)));
            }
            release.countDown();
            Object first = results.getFirst().get(10, TimeUnit.SECONDS);
            for (Future<Object> result : results) {
                assertSame(first, result.get(10, TimeUnit.SECONDS));
            }
            assertEquals(1, computed.get());
        } finally {
            threads.shutdownNow();
        }
    }
}
