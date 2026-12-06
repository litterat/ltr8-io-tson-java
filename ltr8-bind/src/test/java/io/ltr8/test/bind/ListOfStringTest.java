package io.ltr8.test.bind;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.test.data.ListOfString;

public class ListOfStringTest {

	final static String TEST_ONE = "one";
	final static String TEST_TWO = "two";
	final static String TEST_THREE = "three";

	List<String> testList = List.of(TEST_ONE, TEST_TWO, TEST_THREE);

	ListOfString test = new ListOfString(testList);

	DataBindContext context;

	@BeforeEach
	public void setup() {
		context = DataBindContext.builder().build();
	}

	@Test
	public void checkDescriptor() throws Throwable {

		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ListOfString.class);
		Assertions.assertNotNull(descriptor);

		Assertions.assertEquals(ListOfString.class, descriptor.typeClass());

		DataClassField[] fields = descriptor.fields();
		Assertions.assertNotNull(fields);
		Assertions.assertEquals(1, fields.length);

		DataClassField fieldList = fields[0];
		Assertions.assertEquals("list", fieldList.name());
		Assertions.assertEquals(List.class, fieldList.type());
		Assertions.assertEquals(false, fieldList.isRequired());
	}

	@Test
	public void aListOfStringsIsAnArrayOfTheStringAtom() throws Throwable {
		DataClassField field = ((DataClassRecord) context.getDescriptor(ListOfString.class)).fields()[0];

		DataClassArray arrayClass = Assertions.assertInstanceOf(DataClassArray.class, field.dataClass());
		Assertions.assertEquals(List.class, arrayClass.typeClass());
		DataClassAtom element = Assertions.assertInstanceOf(DataClassAtom.class, arrayClass.arrayDataClass());
		Assertions.assertEquals(String.class, element.typeClass());
	}

	@Test
	public void theArrayHandlesReadAListInOrderAndANullOnceItIsExhausted() throws Throwable {
		DataClassArray arrayClass = (DataClassArray) ((DataClassRecord) context.getDescriptor(ListOfString.class))
				.fields()[0].dataClass();

		Object iterator = arrayClass.iterator().invoke(testList);
		Assertions.assertEquals(3, (int) arrayClass.size().invoke(testList));
		Assertions.assertEquals(TEST_ONE, arrayClass.get().invoke(testList, iterator));
		Assertions.assertEquals(TEST_TWO, arrayClass.get().invoke(testList, iterator));
		Assertions.assertEquals(TEST_THREE, arrayClass.get().invoke(testList, iterator));
		Assertions.assertNull(arrayClass.get().invoke(testList, iterator));
	}

	@Test
	public void theArrayHandlesBuildADeclaredListAsAnArrayListFilledInOrder() throws Throwable {
		DataClassArray arrayClass = (DataClassArray) ((DataClassRecord) context.getDescriptor(ListOfString.class))
				.fields()[0].dataClass();

		Object built = arrayClass.constructor().invoke(3);
		Object iterator = arrayClass.iterator().invoke(built);
		for (String element : testList) {
			arrayClass.put().invoke(built, iterator, element);
		}

		Assertions.assertEquals(ArrayList.class, built.getClass());
		Assertions.assertEquals(testList, built);
	}

	@Test
	public void theFieldReadsAndTheConstructorTakesTheListItself() throws Throwable {
		DataClassRecord descriptor = (DataClassRecord) context.getDescriptor(ListOfString.class);

		Assertions.assertSame(testList, descriptor.fields()[0].get(test));
		Assertions.assertSame(testList,
				((ListOfString) descriptor.constructor().invoke(new Object[] { testList })).list());
		Assertions.assertThrows(ClassCastException.class,
				() -> descriptor.constructor().invoke(new Object[] { "error" }));
	}
}
