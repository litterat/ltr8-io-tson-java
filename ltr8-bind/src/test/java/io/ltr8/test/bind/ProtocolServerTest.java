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
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassField;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataExchange;
import io.ltr8.bind.DataExchangeHandler;
import io.ltr8.bind.DataProtocol;
import io.ltr8.test.data.Protocols.Order;
import io.ltr8.test.data.Protocols.OrderRef;
import io.ltr8.test.data.Protocols.Orders;
import io.ltr8.test.data.Protocols.OrderService;
import io.ltr8.test.data.ToDataBridges.SkuNotFound;
import io.ltr8.test.data.ToDataBridges.SkuNotFoundException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The proposal's "A server over it", end to end, with the field values of a record standing in for a transport: an
 * exchange found by the name a call carries, its request built through its descriptor's constructor, the handler
 * called through a decorator, and the response or the declared error's record read back through its accessors.
 */
class ProtocolServerTest {

	/** What the edge writes back: a status and a body, as an HTTP edge would. */
	record Reply(int status, List<Object> body) {
	}

	private final DataBindContext context = DataBindContext.builder().build();
	private final List<String> log = new ArrayList<>();

	private final DataProtocol<Orders> orders;
	private final DataExchangeHandler handler;
	private final Map<DataClass, Integer> statusOf = new IdentityHashMap<>();

	ProtocolServerTest() throws DataBindException {
		// Startup, on one thread: a refusal here would be a DataBindException naming the interface and method.
		orders = context.getProtocol(Orders.class);
		DataExchangeHandler service = orders.handler(new OrderService());
		handler = (exchange, request) -> {
			try {
				return service.handle(exchange, request);
			} finally {
				log.add(exchange.name());
			}
		};
		// What the edge knows per declared error, keyed by the DataClass errors() lists, worked out once.
		for (DataExchange exchange : orders.exchanges()) {
			for (DataClass error : exchange.errors()) {
				statusOf.put(error, 404);
			}
		}
	}

	/** One call: the exchange's name as the data spells it, and its request's field values in descriptor order. */
	private Reply call(String name, Object... body) throws Throwable {
		Optional<DataExchange> found = orders.exchange(name);
		if (found.isEmpty()) {
			return new Reply(404, List.of("unknown exchange", name));
		}
		DataExchange exchange = found.get();
		Object request = exchange.request().isPresent() ? construct(exchange.request().get(), body) : null;
		try {
			Object response = handler.handle(exchange, request);
			return exchange.response().isPresent()
					? new Reply(200, values(exchange.response().get(), response))
					: new Reply(204, null);
		} catch (Throwable thrown) {
			Optional<DataClass> error = exchange.error(thrown);
			if (error.isEmpty()) {
				throw thrown;
			}
			Object record = error.get().bridge().orElseThrow().toData(thrown);
			return new Reply(statusOf.get(error.get()), values(context.getDescriptor(record.getClass()), record));
		}
	}

	private static Object construct(DataClass record, Object... values) throws Throwable {
		return ((DataClassRecord) record).constructor().invoke(values);
	}

	/** A record's own field values in descriptor order, each as its accessor returns it. */
	private static List<Object> values(DataClass record, Object value) {
		return Arrays.stream(((DataClassRecord) record).fields()).map(field -> field.get(value)).toList();
	}

	@Test
	void aRequestBuiltThroughItsDescriptorIsAnsweredWithItsResponsesFieldValues() throws Throwable {
		DataExchange placeOrder = orders.exchange("place_order").orElseThrow();
		assertEquals(List.of("sku", "quantity"), Arrays.stream(((DataClassRecord) placeOrder.request().orElseThrow())
				.fields()).map(DataClassField::name).toList());

		assertEquals(new Reply(200, List.of("A-1", 2)), call("place_order", "A-1", 2));
		assertEquals(List.of("placeOrder"), log);
	}

	@Test
	void aResponseHoldingAListIsReadThroughItsArrayDescriptor() throws Throwable {
		Reply reply = call("list_orders", "open");

		assertEquals(200, reply.status());
		List<?> items = assertInstanceOf(List.class, reply.body().getFirst());
		DataClassField field = ((DataClassRecord) orders.exchange("list_orders").orElseThrow().response()
				.orElseThrow()).fields()[0];
		DataClassArray array = assertInstanceOf(DataClassArray.class, field.dataClass());
		assertEquals(Order.class, array.arrayDataClass().typeClass());
		assertEquals(2, (int) array.size().invoke(items));
		Object iterator = array.iterator().invoke(items);
		assertEquals(List.of("open", 1), values(array.arrayDataClass(), array.get().invoke(items, iterator)));
		assertEquals(List.of("open", 2), values(array.arrayDataClass(), array.get().invoke(items, iterator)));
	}

	@Test
	void aVoidExchangeAnswersWithNoBody() throws Throwable {
		assertEquals(new Reply(204, null), call("cancel_order", "1"));
	}

	@Test
	void aDeclaredErrorIsAnsweredWithItsRecordsFieldValuesAndTheStatusKeyedOnItsDataClass() throws Throwable {
		Reply reply = call("place_order", "GONE-1", 1);

		assertEquals(new Reply(404, List.of("GONE-1")), reply);
		assertEquals(List.of("placeOrder"), log, "the decorator saw the call that threw");
	}

	@Test
	void aSubclassOfADeclaredErrorIsAnsweredWithTheDeclaredErrorsRecord() throws Throwable {
		assertEquals(new Reply(404, List.of("ARCHIVED-1")), call("getOrder", "ARCHIVED-1"));
	}

	@Test
	void anUndeclaredThrowableTakesTheEdgesFaultPathAsItself() throws DataBindException {
		Orders failing = new OrderService() {
			@Override
			public Order getOrder(OrderRef request) {
				throw new IllegalStateException("a bug");
			}
		};
		DataExchangeHandler service = orders.handler(failing);
		DataExchange getOrder = orders.exchange("get_order").orElseThrow();

		IllegalStateException bug = assertThrows(IllegalStateException.class,
				() -> service.handle(getOrder, construct(getOrder.request().orElseThrow(), "1")));
		assertEquals("a bug", bug.getMessage());
		assertEquals(Optional.empty(), getOrder.error(bug));
	}

	@Test
	void aRemoteHandlerRebuildsTheDeclaredErrorFromTheRecordItReadsBack() throws Throwable {
		// The same picture reversed: a handler forwarding elsewhere throws the error built from the record.
		DataExchange placeOrder = orders.exchange("placeOrder").orElseThrow();
		DataClass declared = placeOrder.errors().getFirst();
		DataClass record = context.getDescriptor(declared.dataClass());
		DataExchangeHandler remote = (exchange, request) -> {
			throw (Throwable) declared.bridge().orElseThrow().toObject(construct(record, "GONE-2"));
		};

		Throwable thrown = assertThrows(Throwable.class, () -> remote.handle(placeOrder, null));
		SkuNotFoundException rebuilt = assertInstanceOf(SkuNotFoundException.class, thrown);
		assertEquals("GONE-2", rebuilt.sku());
		assertSame(declared, placeOrder.error(thrown).orElseThrow());
		assertEquals(new SkuNotFound("GONE-2"), rebuilt.toData());
	}

	@Test
	void anUnknownExchangeNameIsTheEdgesToAnswer() throws Throwable {
		assertEquals(new Reply(404, List.of("unknown exchange", "PlaceOrder")), call("PlaceOrder"));
	}
}
