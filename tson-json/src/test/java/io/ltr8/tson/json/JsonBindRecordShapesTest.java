package io.ltr8.tson.json;

import io.ltr8.annotation.Transparent;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.bind.AtomContext;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The record shapes bind mode reaches past a plain record -- a labelled choice bound to a sealed interface and a
 * component whose class is a bridged wrapper over a record -- each read in JSON and checked against what the TSON
 * reader binds from the same value.
 */
class JsonBindRecordShapesTest {

    private static final String ID = "https://example.test/bind-shapes-1.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/bind-shapes-1.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              argument => { ( name: text | count: int32 ) }
              contact  => { ( email: text | phone: text )+ }
              call     => { arg: argument }
              address  => { street: text  city: text }
              letter   => { to: address }
            }
            """;

    public sealed interface Argument permits Named, Counted {
    }

    public record Named(String name) implements Argument {
    }

    public record Counted(int count) implements Argument {
    }

    public record Call(Argument arg) {
    }

    public record Address(String street, String city) {
    }

    /** Framing over {@code address}: its wire form is the address's. */
    @Transparent
    public record Recipient(Address address) {
    }

    public record Letter(Recipient to) {
    }

    private static final Map<String, Class<?>> BINDINGS = Map.of("argument", Argument.class, "call", Call.class,
            "address", Address.class, "letter", Letter.class);

    private static ProcessorConfig config(Map<String, Class<?>> bindings) {
        DataBindContext binding = DataBindContext.builder().nameBinder(DataNameBinder.ofMap(bindings))
                .registerAtoms(AtomContext.hostTypes()).build();
        return ProcessorConfig.defaults().withDataBindContext(binding);
    }

    private static final Tson TSON = Tson.of(config(BINDINGS));

    private static Json json(ProcessorConfig config) {
        Tson tson = Tson.of(config);
        tson.resolve(SCHEMA);
        return Json.of(tson.schemaRegistry());
    }
    private static final Json JSON;

    static {
        TSON.resolve(SCHEMA);
        JSON = Json.of(TSON.schemaRegistry());
    }

    /** The JSON read, asserted equal to the TSON read of the same value. */
    private static <T> T both(String type, Class<T> as, String tson, String json) {
        return both(ID, type, as, tson, json);
    }

    private static <T> T both(String schema, String type, Class<T> as, String tson, String json) {
        T fromJson = JSON.objectReader().withSchema(schema).readAs(json, type, as);
        T fromTson = TSON.objectReader().withSchema(schema).readAs(tson, type, as);
        assertEquals(fromTson, fromJson, "the two encodings bind this value differently");
        return fromJson;
    }

    @Test
    void theFieldPresentChoosesTheMemberOfALabelledChoice() {
        assertEquals(new Named("width"), both("argument", Argument.class, "{ name: width }",
                "{\"name\": \"width\"}"));
        assertEquals(new Counted(3), both("argument", Argument.class, "{ count: 3 }", "{\"count\": 3}"));
    }

    @Test
    void aLabelledChoiceBindsAtAComponent() {
        assertEquals(new Call(new Counted(3)), both("call", Call.class, "{ arg: { count: 3 } }",
                "{\"arg\": {\"count\": 3}}"));
    }

    /** The group admits exactly one: two present, or none, is reported and binds nothing. */
    @Test
    void aLabelledChoiceWithTwoFieldsOrNoneBindsNothing() {
        Map<String, Diagnostic.Code> cases = Map.of("{\"name\": \"width\", \"count\": 3}",
                Diagnostic.Code.FIELD_GROUP, "{}", Diagnostic.Code.FIELD_GROUP);
        cases.forEach((json, code) -> {
            List<Diagnostic> problems = new ArrayList<>();
            assertNull(JSON.objectReader().withDiagnostics(problems::add).withSchema(ID)
                    .readAs(json, "argument", Argument.class), json);
            assertEquals(List.of(code), problems.stream().map(Diagnostic::code).toList(), problems.toString());
        });
    }

    public sealed interface Loose permits Only {
    }

    public record Only(String name) implements Loose {
    }

    /** A union that does not line up with the group is the wiring's mistake, named when the schema compiles. */
    @Test
    void aUnionThatDoesNotLabelEveryFieldIsABindMismatch() {
        Json json = json(config(Map.of("argument", Loose.class)));
        List<Diagnostic> problems = new ArrayList<>();
        assertNull(json.objectReader().withDiagnostics(problems::add).withSchema(ID)
                .readAs("{\"name\": \"width\"}", "argument", Loose.class));
        assertEquals(Diagnostic.Code.BIND_MISMATCH, problems.getFirst().code());
        assertTrue(problems.getFirst().message().contains("labelled choice"), problems.getFirst().message());
    }

    public sealed interface Contact permits Email, Phone {
    }

    public record Email(String email) implements Contact {
    }

    public record Phone(String phone) implements Contact {
    }

    /**
     * An at-least-one group admits several of its fields at once ([TSON-SCHEMA] §5.11), so a record of it is
     * not one alternative of a sealed union, and binding one there is named as the wiring's mistake.
     */
    @Test
    void anAtLeastOneGroupIsNotALabelledChoice() {
        Json json = json(config(Map.of("contact", Contact.class)));
        List<Diagnostic> problems = new ArrayList<>();
        assertNull(json.objectReader().withDiagnostics(problems::add).withSchema(ID)
                .readAs("{\"email\": \"e\"}", "contact", Contact.class));
        assertEquals(Diagnostic.Code.BIND_MISMATCH, problems.getFirst().code());
        assertTrue(problems.getFirst().message().contains("several of its fields at once"),
                problems.getFirst().message());
    }

    /** A component typed by a bridged wrapper over the field's record receives the wrapper. */
    @Test
    void aBridgedWrapperComponentReceivesTheRecordThroughItsBridge() {
        Letter letter = both("letter", Letter.class, "{ to: { street: \"1 Way\"  city: Here } }",
                "{\"to\": {\"street\": \"1 Way\", \"city\": \"Here\"}}");
        assertEquals(new Letter(new Recipient(new Address("1 Way", "Here"))), letter);
    }

    /** A schema type bound to the wrapper itself builds the wrapper, not the record its bridge carries. */
    @Test
    void aSchemaTypeBoundToABridgedWrapperBuildsTheWrapper() {
        Json json = json(config(Map.of("address", Recipient.class)));
        assertEquals(new Recipient(new Address("1 Way", "Here")), json.objectReader().withSchema(ID)
                .readAs("{\"street\": \"1 Way\", \"city\": \"Here\"}", "address", Recipient.class));
    }
}
