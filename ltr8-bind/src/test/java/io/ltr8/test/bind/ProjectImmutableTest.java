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

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassBridge;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.ProjectImmutable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

public class ProjectImmutableTest {

	final static int TEST_X = 1;
	final static int TEST_Y = 2;

	ProjectImmutable test = new ProjectImmutable(TEST_X, TEST_Y);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {
		DataBindContext context = new DataBindContext.Builder().build();

		DataClass descriptor = context.getDescriptor(ProjectImmutable.class);
		Assertions.assertNotNull(descriptor);
		Assertions.assertEquals(ProjectImmutable.class, descriptor.typeClass());
		Assertions.assertEquals(ProjectImmutable.ProjectImmutableData.class, descriptor.dataClass());

		Assertions.assertInstanceOf(DataClassRecord.class, descriptor);
		DataClassRecord record = (DataClassRecord) descriptor;

		DataClassField[] fields = record.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(2, fields.length);

		DataClassField fieldX = fields[0];
		Assertions.assertEquals("a", fieldX.name());
		Assertions.assertEquals(int.class, fieldX.type());
        Assertions.assertTrue(fieldX.isRequired());

		DataClassField fieldY = fields[1];
		Assertions.assertEquals("b", fieldY.name());
		Assertions.assertEquals(int.class, fieldY.type());
        Assertions.assertTrue(fieldY.isRequired());

	}

	/** The fields are the data class's: they read the value the bridge's way out gives, not the class itself. */
	@Test
	public void theBridgeWritesTheDataClassWhoseFieldsAreRead() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ProjectImmutable.class);
		DataClassBridge bridge = descriptor.bridge().orElseThrow();

		Object data = bridge.toData(test);
		Assertions.assertInstanceOf(ProjectImmutable.ProjectImmutableData.class, data);
		Assertions.assertEquals(List.of(TEST_X, TEST_Y),
				Arrays.stream(descriptor.fields()).map(field -> field.get(data)).toList());
	}

	/** The constructor builds the data class, and the bridge's way in turns it into the class described. */
	@Test
	public void theConstructorBuildsTheDataClassTheBridgeReadsBack() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ProjectImmutable.class);
		DataClassBridge bridge = descriptor.bridge().orElseThrow();

		Object data = descriptor.constructor().invoke(new Object[] { TEST_X, TEST_Y });
		Assertions.assertInstanceOf(ProjectImmutable.ProjectImmutableData.class, data);
		ProjectImmutable object = (ProjectImmutable) bridge.toObject(data);
		Assertions.assertEquals(TEST_X, object.x());
		Assertions.assertEquals(TEST_Y, object.y());
	}

	@Test
	public void theConstructorRefusesAValueOfAnotherTypeForAField() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ProjectImmutable.class);

		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error", TEST_Y }));
	}

	@Test
	public void theBridgesHandlesConvertAsItsMethodsDo() throws Throwable {
		DataClassBridge bridge = context.getDescriptor(ProjectImmutable.class).bridge().orElseThrow();

		Object data = bridge.toData().invoke(test);
		Assertions.assertInstanceOf(ProjectImmutable.ProjectImmutableData.class, data);
		ProjectImmutable object = (ProjectImmutable) bridge.toObject().invoke(data);
		Assertions.assertEquals(List.of(TEST_X, TEST_Y), List.of(object.x(), object.y()));
	}

	@Test
	public void theBridgeRefusesAValueOfAnotherClassInEitherDirection() throws Throwable {
		DataClassBridge bridge = context.getDescriptor(ProjectImmutable.class).bridge().orElseThrow();

		Assertions.assertThrows(ClassCastException.class, () -> bridge.toData("error"));
		Assertions.assertThrows(ClassCastException.class, () -> bridge.toObject("error"));
	}
}
