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
package io.ltr8.test.bind;

import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;

/**
 * Bytes a piece of work allocates per run on this thread, from {@code ThreadMXBean.getCurrentThreadAllocatedBytes}:
 * exact, and counting every byte whether or not it outlives the next collection. The work runs compiled -- the same
 * loop runs it first until the JIT has had its say -- and the loop's own cost, an empty run's, is subtracted.
 *
 * <p>Whatever the work produces is stored in {@link #sink}, so nothing it allocates can be optimised away; a figure
 * compared against is measured the same way, never derived from an assumed object layout.
 */
final class Allocations {

	/** Where a measured run stores its result. */
	static volatile Object sink;

	private static final int ITERATIONS = 200_000;

	private static final int WARM_UP_ROUNDS = 5;

	private Allocations() {
	}

	static boolean supported() {
		return ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean
				&& bean.isThreadAllocatedMemoryEnabled();
	}

	/** The bytes one run of {@code work} allocates, rounded to the nearest byte. */
	static long perRun(Runnable work) {
		Runnable empty = () -> sink = null;
		for (int round = 0; round < WARM_UP_ROUNDS; round++) {
			allocatedBy(empty);
			allocatedBy(work);
		}
		long overhead = allocatedBy(empty);
		long measured = allocatedBy(work);
		return Math.round(Math.max(0, measured - overhead) / (double) ITERATIONS);
	}

	private static long allocatedBy(Runnable work) {
		ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
		long before = bean.getCurrentThreadAllocatedBytes();
		for (int i = 0; i < ITERATIONS; i++) {
			work.run();
		}
		return bean.getCurrentThreadAllocatedBytes() - before;
	}
}
