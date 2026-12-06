package io.ltr8.test.bind;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.UnmodifiableLinkedList;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

public class UnmodifiableLinkedListTest {

	final static String TEST_ONE = "one";
	final static String TEST_TWO = "two";
	final static String TEST_THREE = "three";

	UnmodifiableLinkedList test = new UnmodifiableLinkedList(List.of(TEST_ONE, TEST_TWO, TEST_THREE));

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(UnmodifiableLinkedList.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(UnmodifiableLinkedList.class, descriptor.typeClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(1, fields.length);

		DataClassField fieldList = fields[0];
		Assertions.assertEquals("list", fieldList.name());
		Assertions.assertEquals(String[].class, fieldList.type());
		Assertions.assertFalse(fieldList.isRequired());
		Assertions.assertTrue(fieldList.setter().isEmpty());
	}

	@Test
	public void aBridgedFieldIsDescribedByTheBridgesDataClass() throws Throwable {
		DataClassField field = ((DataClassRecord) context.getDescriptor(UnmodifiableLinkedList.class)).fields()[0];

		DataClassArray arrayClass = Assertions.assertInstanceOf(DataClassArray.class, field.dataClass());
		Assertions.assertEquals(String[].class, arrayClass.typeClass());
		Assertions.assertTrue(arrayClass.bridge().isEmpty());
	}

	@Test
	public void theFieldReadsTheBridgesDataForm() throws Throwable {
		DataClassField field = ((DataClassRecord) context.getDescriptor(UnmodifiableLinkedList.class)).fields()[0];

		Assertions.assertArrayEquals(new String[] { TEST_ONE, TEST_TWO, TEST_THREE }, (String[]) field.get(test));
	}

	@Test
	public void theConstructorTakesTheBridgesDataFormAndStoresWhatTheBridgeMakesOfIt() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(UnmodifiableLinkedList.class);

		UnmodifiableLinkedList built = (UnmodifiableLinkedList) descriptor.constructor()
				.invoke(new Object[] { new String[] { TEST_ONE, TEST_TWO, TEST_THREE } });

		Assertions.assertEquals("java.util.Collections$UnmodifiableList", built.list().getClass().getName());
		Assertions.assertEquals(List.of(TEST_ONE, TEST_TWO, TEST_THREE), built.list());
		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error" }));
	}
}
