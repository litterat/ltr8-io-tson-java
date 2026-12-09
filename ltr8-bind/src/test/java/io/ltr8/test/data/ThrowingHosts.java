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
package io.ltr8.test.data;

import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Tuple;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Host classes of each kind a descriptor calls into, each throwing {@link #UNCHECKED} or, undeclared, {@link #CHECKED}
 * where a value it is given or holds is spelled {@code "unchecked"} or {@code "checked"}, after an operation's prefix
 * where several share one value ({@code "size-checked"}).
 */
public final class ThrowingHosts {

	private ThrowingHosts() {
	}

	public static final IllegalStateException UNCHECKED = new IllegalStateException("host failed");
	public static final IOException CHECKED = new IOException("host failed, checked");

	/** A capacity a container's constructor throws {@link #UNCHECKED} for. */
	public static final int UNCHECKED_SIZE = 1001;

	/** A capacity a container's constructor throws {@link #CHECKED} for. */
	public static final int CHECKED_SIZE = 1002;

	/** Throws what {@code value} names, if it names either, after {@code prefix}. */
	static void throwIfAsked(String prefix, Object value) {
		if ((prefix + "unchecked").equals(value)) {
			throw UNCHECKED;
		}
		if ((prefix + "checked").equals(value)) {
			throw Protocols.<RuntimeException>sneaky(CHECKED);
		}
	}

	static void throwIfAsked(int size) {
		throwIfAsked("", size == UNCHECKED_SIZE ? "unchecked" : size == CHECKED_SIZE ? "checked" : null);
	}

	/** The canonical constructor throws for its value, and the accessor for its value after {@code "read-"}. */
	public record Rec(String value) {

		public Rec {
			throwIfAsked("", value);
		}

		@Override
		public String value() {
			throwIfAsked("read-", value);
			return value;
		}
	}

	/** {@link Rec}'s rules, as a tuple. */
	@Tuple
	public record Tup(String value) {

		public Tup {
			throwIfAsked("", value);
		}

		@Override
		public String value() {
			throwIfAsked("read-", value);
			return value;
		}
	}

	/** The no-argument constructor throws for {@link #onCreate}, which a test sets and clears. */
	@Record
	public static class Bean {

		public static volatile String onCreate;

		private String value;

		public Bean() {
			throwIfAsked("", onCreate);
		}

		public String getValue() {
			return value;
		}

		public void setValue(String value) {
			this.value = value;
		}
	}

	/** Throws for a capacity, for an element added, and for its first element after an operation's prefix. */
	public static class Strings extends ArrayList<String> {

		public Strings(int capacity) {
			super(0);
			throwIfAsked(capacity);
		}

		private void throwIfFirst(String prefix) {
			if (!isEmpty()) {
				throwIfAsked(prefix, super.get(0));
			}
		}

		@Override
		public int size() {
			throwIfFirst("size-");
			return super.size();
		}

		@Override
		public String get(int index) {
			throwIfFirst("get-");
			return super.get(index);
		}

		@Override
		public Iterator<String> iterator() {
			throwIfFirst("iterator-");
			return super.iterator();
		}

		@Override
		public boolean add(String element) {
			throwIfAsked("", element);
			return super.add(element);
		}
	}

	/** Throws for a capacity, for a key put, and for a key it holds named after an operation's prefix. */
	public static class Dictionary extends HashMap<String, String> {

		public Dictionary(int capacity) {
			throwIfAsked(capacity);
		}

		private void throwIfHeld(String prefix) {
			for (String key : keySet()) {
				throwIfAsked(prefix, key);
			}
		}

		@Override
		public int size() {
			throwIfHeld("size-");
			return super.size();
		}

		@Override
		public Set<Map.Entry<String, String>> entrySet() {
			throwIfHeld("iterator-");
			return super.entrySet();
		}

		@Override
		public String put(String key, String value) {
			throwIfAsked("", key);
			return super.put(key, value);
		}
	}

	/**
	 * Members over which a test builds an annotated box's descriptor by hand, since {@link Annotated} itself throws
	 * nothing: each throws for the value it is given or holds.
	 */
	public static final class Boxes {

		private Boxes() {
		}

		public static Annotated<Object> box(Object value, Annotations annotations) {
			throwIfAsked("", value);
			return new Annotated<>(value, annotations);
		}

		public static Object value(Annotated<?> box) {
			throwIfAsked("value-", box.value());
			return box.value();
		}

		public static Annotations annotations(Annotated<?> box) {
			throwIfAsked("annotations-", box.value());
			return box.annotations();
		}
	}
}
