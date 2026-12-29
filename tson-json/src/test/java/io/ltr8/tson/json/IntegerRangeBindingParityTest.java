package io.ltr8.tson.json;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.io.ByteSource;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import io.ltr8.tson.json.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.json.stream.JsonStream;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * An integer binds a class its type's range fits, in both encodings, and a narrower class is refused where the reader
 * is built, never by a check on each value: a type that says {@code int32} binds a {@code long}, which is wider, and an
 * unconstrained {@code integer} binds neither a {@code long} nor an {@code int}.
 */
class IntegerRangeBindingParityTest {

    private static final String ID = "https://example.test/integer-range.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/integer-range.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              wide_int => !integer ^ { min: -9007199254740992  max: 9007199254740992 }
              small    => { n: int32 }
              any      => { n: integer }
              wide     => { n: wide_int }
            }
            """;

    private static final TsonSchema LINKED = BundledTson.of().resolve(SCHEMA);

    public record AsLong(long n) {
    }

    public record AsInt(int n) {
    }

    private static Tson tson(String entry, Class<?> bound) {
        DataNameBinder binder = name -> entry.equals(name) ? bound : BundledLibraries.MODEL_BINDER.resolve(name);
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> SCHEMA))
                .withDataBindContext(DataBindContext.builder().nameBinder(binder).build()));
    }

    private static JsonCompiledSchema json(String entry, Class<?> bound) {
        DataBindContext binding = TsonLibrary.registerScalars(
                DataBindContext.builder().nameBinder(DataNameBinder.ofMap(Map.of(entry, bound))),
                BundledLibraries.LIBRARIES).build();
        return JsonSchemaCompiler.compile(LINKED, ValueReaderFactoryRegistry.bind(binding));
    }

    private static <T> T fromTson(String entry, Class<T> bound, String body) {
        return tson(entry, bound).objectReader().read("!!import:\"" + ID + "\"\n!" + entry + " " + body, bound);
    }

    private static Object fromJson(String entry, Class<?> bound, String json) {
        try (ByteSource bytes = ByteSource.of(json)) {
            DiagnosticsReceiver receiver = DiagnosticsReceiver.throwing();
            return json(entry, bound).get(entry)
                    .read(JsonReadContext.of(new JsonStream(bytes, ProcessorPolicy.defaults(), receiver), receiver));
        }
    }

    /** The refusal each encoding gives, which must be one. */
    private static String refusal(String entry, Class<?> bound) {
        String tson = assertThrows(BindMismatchException.class, () -> tson(entry, bound).bindRegistry().get(ID))
                .getMessage();
        String json = assertThrows(BindMismatchException.class, () -> json(entry, bound)).getMessage();
        String inTson = mismatch(tson);
        assertEquals(inTson, mismatch(json));
        return inTson;
    }

    /** The mismatch alone, past which each stack's exception adds its own advice. */
    private static String mismatch(String message) {
        int from = message.indexOf("field 'n' reads as ");
        return message.substring(from, message.indexOf(" binds", from) + " binds".length());
    }

    @Test
    void anInt32BindsALong() {
        assertEquals(new AsLong(2147483647), fromTson("small", AsLong.class, "{ n: 2147483647 }"));
        assertEquals(new AsLong(2147483647), fromJson("small", AsLong.class, "{\"n\": 2147483647}"));
    }

    @Test
    void anUnconstrainedIntegerIntoALongIsRefusedNamingTheFix() {
        assertEquals("field 'n' reads as java.math.BigInteger, which long cannot hold: declare a type whose range "
                + "fits long, or bind java.math.BigInteger, which is what component 'n' binds",
                refusal("any", AsLong.class));
    }

    @Test
    void anUnconstrainedIntegerIntoAnIntIsRefusedNamingTheFix() {
        assertEquals("field 'n' reads as java.math.BigInteger, which int cannot hold: declare a type whose range "
                + "fits int, or bind java.math.BigInteger, which is what component 'n' binds",
                refusal("any", AsInt.class));
    }

    @Test
    void anIntegerWhoseBoundsFitALongBindsOne() {
        assertEquals(new AsLong(9007199254740992L), fromTson("wide", AsLong.class, "{ n: 9007199254740992 }"));
        assertEquals(new AsLong(9007199254740992L), fromJson("wide", AsLong.class, "{\"n\": 9007199254740992}"));
        assertEquals("field 'n' reads as long, which int cannot hold: declare a type whose range fits int, or bind "
                + "long, which is what component 'n' binds",
                refusal("wide", AsInt.class));
    }
}
