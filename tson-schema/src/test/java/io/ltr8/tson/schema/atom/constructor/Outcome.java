package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import java.lang.invoke.MethodHandle;

/**
 * What a read gives, as one line a table of expectations states: the value's class and text, or the refusal's class,
 * message, {@code expected} and, for a limit, the limit.
 */
final class Outcome {

    /** A read that may refuse. */
    @FunctionalInterface
    interface Read {
        Object get() throws Throwable;
    }

    private Outcome() {
    }

    static String of(Read read) {
        Object value;
        try {
            value = read.get();
        } catch (AtomTypeException refused) {
            return refused.getClass().getSimpleName() + ": " + refused.getMessage() + " | " + refused.expected();
        } catch (LimitExceededException refused) {
            return refused.getClass().getSimpleName() + ": " + refused.getMessage() + " | " + refused.expected()
                    + " | " + refused.limit();
        } catch (RuntimeException refused) {
            return refused.getClass().getSimpleName() + ": " + refused.getMessage();
        } catch (Throwable broken) {
            throw new AssertionError(broken);
        }
        return value == null ? "null" : value.getClass().getSimpleName() + " " + value;
    }

    /** {@code read} invoked on {@code text}. */
    static String of(MethodHandle read, String text) {
        return of(() -> read.invoke((CharSequence) text));
    }
}
