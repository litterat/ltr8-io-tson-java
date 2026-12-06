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
package io.ltr8.bind.examples.mapper;

import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.test.data.NestedSealedRecord.Branch;
import io.ltr8.test.data.NestedSealedRecord.Shape;
import io.ltr8.test.data.NestedSealedRecord.ShapeList;

/** A read of a flattened sealed union refuses a name of a class of the union's type that it does not list. */
class NestedSealedUnionMapperTest {

	private final DataBindContext context = DataBindContext.builder().build();

	/** Neither a sealed branch nor the root is listed, so each is refused by name before it is described. */
	@Test
	void aSealedUnionAdmitsNoClassOfItsTypeThatItDoesNotList() {
		Assertions.assertAll(Stream.of(Branch.class, Shape.class).map(unlisted -> () -> {
			String refusal = "'" + unlisted.getName() + "' is not a member of union " + Shape.class.getName();
			Object[] array = { new Object[] { new Object[] { unlisted.getName(), new Object[] { 3 } } },
					new Object[0] };
			Map<String, Object> map = Map.of("list", new Object[] { Map.of("type", unlisted.getName(), "a", 3) },
					"array", new Object[0]);
			Assertions.assertAll(
					() -> Assertions.assertEquals(refusal, Assertions.assertThrows(DataBindException.class,
							() -> new ArrayMapper(context).toObject(ShapeList.class, array)).getMessage()),
					() -> Assertions.assertEquals(refusal, Assertions.assertThrows(DataBindException.class,
							() -> new MapMapper(context).toObject(ShapeList.class, map)).getMessage()));
		}));
	}
}
