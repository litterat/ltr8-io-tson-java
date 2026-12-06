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
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.SimpleUUIDImmutable;
import io.ltr8.test.data.UUIDBridge;

public class UUIDBridgeTest {

	final static UUID FIRST_UUID = UUID.randomUUID();
	final static UUID SECOND_UUID = UUID.randomUUID();

	SimpleUUIDImmutable test = new SimpleUUIDImmutable(FIRST_UUID, SECOND_UUID);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().registerAtom(UUID.class, new UUIDBridge()).build();
	}

	@Test
	public void theRegisteredAtomIsBridgedToTheBridgesDataForm() throws Throwable {
		DataClass uuid = context.getDescriptor(UUID.class);
		DataClassBridge bridge = uuid.bridge().orElseThrow();

		Assertions.assertInstanceOf(DataClassAtom.class, uuid);
		Assertions.assertEquals(String.class, uuid.dataClass());
		Assertions.assertEquals(FIRST_UUID.toString(), bridge.toData(FIRST_UUID));
		Assertions.assertEquals(FIRST_UUID, bridge.toObject(FIRST_UUID.toString()));
	}

	@Test
	public void eachFieldOfTheAtomIsDescribedByTheRegisteredAtom() throws Throwable {
		DataClassField[] fields = ((DataClassRecord) context.getDescriptor(SimpleUUIDImmutable.class)).fields();
		DataClass uuid = context.getDescriptor(UUID.class);

		Assertions.assertEquals(List.of("first", "second"), Arrays.stream(fields).map(DataClassField::name).toList());
		for (DataClassField field : fields) {
			Assertions.assertEquals(UUID.class, field.type(), field.name());
			Assertions.assertSame(uuid, field.dataClass(), field.name());
		}
	}

	@Test
	public void eachFieldReadsAndTheConstructorTakesTheAtomNotItsDataForm() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(SimpleUUIDImmutable.class);
		SimpleUUIDImmutable built = (SimpleUUIDImmutable) descriptor.constructor()
				.invoke(new Object[] { FIRST_UUID, SECOND_UUID });

		Assertions.assertEquals(List.of(FIRST_UUID, SECOND_UUID),
				Arrays.stream(descriptor.fields()).map(field -> field.get(test)).toList());
		Assertions.assertEquals(List.of(FIRST_UUID, SECOND_UUID), List.of(built.first(), built.second()));
		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { FIRST_UUID.toString(), SECOND_UUID }));
	}
}
