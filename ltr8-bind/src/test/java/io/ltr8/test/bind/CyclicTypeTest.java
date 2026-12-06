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

import io.ltr8.bind.annotation.Tuple;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassTuple;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * The cycles {@link RecursiveModelTest} leaves out: one closing through a list's element, a direct reference, and a
 * tuple's own element, and a cyclic class reached first from a class that is not on its cycle. Each cyclic edge
 * yields the descriptor the context caches.
 */
class CyclicTypeTest {

	public record Listed(String name, List<Listed> children) {
	}

	public record Direct(String name, Direct next) {
	}

	@Tuple
	public record Chain(String head, Chain tail) {
	}

	public record HoldsListed(Listed root) {
	}

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void aCycleThroughAListElementResolves() throws DataBindException {
		DataClassRecord listed = (DataClassRecord) context.getDescriptor(Listed.class);

		assertSame(listed, ((DataClassArray) listed.fields()[1].dataClass()).arrayDataClass());
	}

	@Test
	void aRecordReferringToItselfDirectlyResolves() throws DataBindException {
		DataClassRecord direct = (DataClassRecord) context.getDescriptor(Direct.class);

		assertSame(direct, direct.fields()[1].dataClass());
	}

	@Test
	void aTupleWhoseElementIsItselfResolves() throws DataBindException {
		DataClassTuple chain = (DataClassTuple) context.getDescriptor(Chain.class);

		assertSame(chain, chain.elements()[1].dataClass());
	}

	@Test
	void aCyclicClassReachedFirstFromOffItsCycleResolvesToTheCachedDescriptor() throws DataBindException {
		DataClassRecord holder = (DataClassRecord) context.getDescriptor(HoldsListed.class);
		DataClassRecord listed = (DataClassRecord) holder.fields()[0].dataClass();

		assertSame(context.getDescriptor(Listed.class), listed);
		assertSame(listed, ((DataClassArray) listed.fields()[1].dataClass()).arrayDataClass());
	}
}
