/*
 * Copyright (c) 2020, Litterat Pty Ltd. All Rights Reserved.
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

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.bridge.PatternStringBridge;
import io.ltr8.test.data.SimplePatternImmutable;

public class PatternStringBridgeTest {

	// Pattern has no equals()/hashCode() override -- compare pattern() text, not instances.
	final static Pattern FIRST_PATTERN = Pattern.compile("[a-z]+");
	final static Pattern SECOND_PATTERN = Pattern.compile("[0-9]+");

	SimplePatternImmutable test = new SimplePatternImmutable(FIRST_PATTERN, SECOND_PATTERN);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().registerAtom(Pattern.class, new PatternStringBridge()).build();
	}

	@Test
	public void aPatternIsAnAtomBridgedToItsSourceText() throws Throwable {
		DataClass pattern = context.getDescriptor(Pattern.class);
		DataClassBridge bridge = pattern.bridge().orElseThrow();

		Assertions.assertInstanceOf(DataClassAtom.class, pattern);
		Assertions.assertEquals(String.class, pattern.dataClass());
		Assertions.assertEquals("[a-z]+", bridge.toData(FIRST_PATTERN));
		Assertions.assertEquals("[0-9]+", ((Pattern) bridge.toObject("[0-9]+")).pattern());
	}

	@Test
	public void eachFieldOfAPatternIsDescribedByTheRegisteredAtom() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(SimplePatternImmutable.class)).fields();
		DataClass pattern = context.getDescriptor(Pattern.class);

		Assertions.assertEquals(List.of("first", "second"), Arrays.stream(fields).map(DataClassField::name).toList());
		for (DataClassField field : fields) {
			Assertions.assertEquals(Pattern.class, field.type(), field.name());
			Assertions.assertSame(pattern, field.dataClass(), field.name());
		}
	}

	@Test
	public void eachFieldReadsAndTheConstructorTakesThePattern() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimplePatternImmutable.class);
		SimplePatternImmutable built = (SimplePatternImmutable) descriptor.constructor()
				.invoke(new Object[] { FIRST_PATTERN, SECOND_PATTERN });

		Assertions.assertSame(FIRST_PATTERN, descriptor.fields()[0].get(test));
		Assertions.assertSame(SECOND_PATTERN, descriptor.fields()[1].get(test));
		Assertions.assertSame(FIRST_PATTERN, built.first());
		Assertions.assertSame(SECOND_PATTERN, built.second());
	}
}
