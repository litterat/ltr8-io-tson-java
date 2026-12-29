package io.ltr8.tson.numeric;

import java.math.BigInteger;

/** A caller's own integer value, which no integer atom reads or writes by a method. */
record WrappedInteger(BigInteger value) {
}
