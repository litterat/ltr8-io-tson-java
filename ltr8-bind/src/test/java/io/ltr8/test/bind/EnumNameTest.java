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

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * An enum is an atom bridged to the text of a constant's {@code name()}, whatever its {@code toString()} says and
 * whether or not the constant has a body of its own.
 */
class EnumNameTest {

	private static final List<Enum<?>> CONSTANTS = List.of(Plain.ONE, Plain.TWO, Shouted.QUIET, Bodied.PLAIN,
			Bodied.BODIED);

	private final DataBindContext context = DataBindContext.builder().build();

	@Test
	void anEnumIsAnAtomBridgedToText() {
		assertAll(CONSTANTS.stream().map(constant -> () -> {
			DataClass descriptor = context.getDescriptor(constant.getDeclaringClass());
			assertInstanceOf(DataClassAtom.class, descriptor);
			assertEquals(String.class, descriptor.dataClass());
		}));
	}

	@Test
	void eachConstantIsWrittenByItsName() {
		assertAll(CONSTANTS.stream().map(constant -> () -> assertEquals(constant.name(),
				bridge(constant.getDeclaringClass()).toData(constant), constant.getDeclaringClass().getName())));
	}

	@Test
	void eachNameReadsBackItsConstant() {
		assertAll(CONSTANTS.stream().map(constant -> () -> assertSame(constant,
				bridge(constant.getDeclaringClass()).toObject(constant.name()))));
	}

	private DataClassBridge bridge(Class<?> type) throws DataBindException {
		return context.getDescriptor(type).bridge().orElseThrow();
	}

	public enum Plain {
		ONE, TWO
	}

	public enum Shouted {
		QUIET;

		@Override
		public String toString() {
			return "quiet!";
		}
	}

	public enum Bodied {
		PLAIN,
		BODIED {
			@Override
			public String toString() {
				return "with a body";
			}
		}
	}
}
