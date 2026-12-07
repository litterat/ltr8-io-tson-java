/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.iregex;

/**
 * Runs a task on a thread of 256 KB of stack, a quarter of a common default, so that a test of stack depth fails here
 * with a {@link StackOverflowError} rather than passing on whatever stack the test runner gives.
 */
final class SmallStack {

    static final long SIZE = 256 * 1024;

    private SmallStack() {
    }

    /** Runs {@code task}, rethrowing what it throws, an {@link Error} included. */
    static void run(Runnable task) {
        Throwable[] thrown = new Throwable[1];
        Thread thread = new Thread(null, () -> {
            try {
                task.run();
            } catch (Throwable t) {
                thrown[0] = t;
            }
        }, "small-stack", SIZE);
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        if (thrown[0] instanceof Error error) {
            throw error;
        }
        if (thrown[0] instanceof RuntimeException exception) {
            throw exception;
        }
        if (thrown[0] != null) {
            throw new IllegalStateException(thrown[0]);
        }
    }
}
