package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.compiler.TestDocuments;
import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.compiler.TsonSchemaCompiler;
import io.ltr8.tson.compiler.TsonSchemaLinker;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.compiler.resolver.KernelBootstrapResolver;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.numeric.IntegerType;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.Type;
import io.ltr8.tson.compiler.AsLinked;
import org.junit.jupiter.api.Test;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves object-binding mode ({@link ValueReaderFactoryRegistry#bind}) genuinely produces real,
 * bound {@code schema.meta} Java objects -- not {@code Map<String, Object>} -- reading against the
 * real, registered {@code meta.tn} schema, mirroring {@link MetaKernelEndToEndTest}'s own
 * DOM-mode bootstrap pattern. {@link SchemaModelNameBinder} (a {@code Class.forName}-based lookup,
 * not a scan of any sealed hierarchy) resolves every real {@code record}-shaped entry in the
 * schema, including nested helper records like {@code numeric.integer_size} -- so {@code integer_type}
 * itself compiles cleanly (its own {@code size: numeric.integer_size?} field is not a {@link
 * io.ltr8.tson.schema.meta.Top} leaf, which a sealed-hierarchy scan couldn't have resolved at all).
 */
class RecordBindReaderTest {

    private static TsonCompiledSchema compiled() {
        TsonResolvedSchema raw = KernelBootstrapResolver.kernelSchema();
        TsonSchema linked = TsonSchemaLinker.linkBootstrap(raw);
        DataBindContext context = SchemaModelNameBinder.defaultContext();
        return TsonSchemaCompiler.compile(linked, ValueReaderFactoryRegistry.bind(context));
    }

    @Test
    void textTypeNarrowsTheSchemasArbitraryPrecisionIntegerDownToTheRealFieldsIntWidth() {
        // min_length/max_length are the schema's own unconstrained `integer` atom (natural host
        // type BigInteger), but TextType.minLength/maxLength are Optional<Long> -- this is
        // exactly the narrowing path NumberNarrowing exists for.
        //
        // A standalone schema with "text_type"'s own real field shape but no subtypes -- the real
        // the kernel entry also carries uri_type/regex_type/email_type as subtypes (see
        // constructorFlaggedTypeWithRealSubtypesDispatchesToTheNamedSubtype below for that
        // dispatch itself); this test isolates the narrowing behavior specifically.
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("integer", IntegerType.UNCONSTRAINED);
        entries.put("text", TextType.UNCONSTRAINED);
        entries.put("unicode.text_member_set", ArrayBody.of(TypeRef.of("text")));
        entries.put("normalization", new EnumBody(
                List.of("NONE", "NFC", "NFKC", "NFKC_CASEFOLD")));
        entries.put("unicode.text_type", RecordBody.of(RecordBody.fieldMap(
                KernelChainFields.chainField(entries),
                Map.entry("min_length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                Map.entry("max_length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                Map.entry("length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                Map.entry("pattern", RecordField.optionalVoidable(TypeRef.of("text"))),
                Map.entry("members", RecordField.optionalVoidable(TypeRef.of("unicode.text_member_set"))),
                Map.entry("normalization", RecordField.defaulted(TypeRef.of("normalization"),
                        new Token("NONE", Token.Form.UNQUOTED))))));
        TsonResolvedSchema schema = new TsonResolvedSchema("https://example.test/s.tn", List.of(), entries);
        TsonSchema linkedSchema = AsLinked.of(schema);
        DataBindContext context = SchemaModelNameBinder.defaultContext();
        TsonCompiledSchema compiled = TsonSchemaCompiler.compile(linkedSchema, ValueReaderFactoryRegistry.bind(context));

        Object result = compiled.get("unicode.text_type").read(TestDocuments.document("{ min_length: 3 max_length: 10 }"));

        TextType textType = assertInstanceOf(TextType.class, result);
        assertEquals(new TextType(Optional.of(3L), Optional.of(10L), Optional.empty(), Optional.empty()), textType);
    }

    /**
     * A FIXED field's check has to compare like with like. Bind mode narrows {@code precomputedValue} in
     * place -- here the schema's own {@code integer} atom gives a {@link BigInteger} while {@code
     * TextType.minLength} is an {@code Optional<Integer>} -- so comparing a freshly-parsed token against
     * the narrowed copy would report every conforming document as contradicting its own schema. The check
     * keeps the raw value and the pre-rebind parser for exactly that reason; this pins both directions.
     */
    @Test
    void aFixedFieldChecksTheWrittenValueAgainstTheRawSchemaValueNotTheNarrowedOne() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("integer", IntegerType.UNCONSTRAINED);
        entries.put("text", TextType.UNCONSTRAINED);
        entries.put("unicode.text_member_set", ArrayBody.of(TypeRef.of("text")));
        entries.put("normalization", new EnumBody(
                List.of("NONE", "NFC", "NFKC", "NFKC_CASEFOLD")));
        entries.put("unicode.text_type", RecordBody.of(RecordBody.fieldMap(
                KernelChainFields.chainField(entries),
                Map.entry("min_length", RecordField.fixed(TypeRef.of("integer"), new io.ltr8.tson.schema.meta.Token("3",
                        io.ltr8.tson.schema.meta.Token.Form.UNQUOTED))),
                Map.entry("max_length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                Map.entry("length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                Map.entry("pattern", RecordField.optionalVoidable(TypeRef.of("text"))),
                Map.entry("members", RecordField.optionalVoidable(TypeRef.of("unicode.text_member_set"))),
                Map.entry("normalization", RecordField.defaulted(TypeRef.of("normalization"),
                        new Token("NONE", Token.Form.UNQUOTED))))));
        TsonCompiledSchema compiled = TsonSchemaCompiler.compile(
                new TsonSchema("https://example.test/s.tn",
                        List.of(), entries, new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardLibraries.ALL)),
                ValueReaderFactoryRegistry.bind(SchemaModelNameBinder.defaultContext()));

        // stating the fixed value is fine, and the bound field still gets the narrowed Integer
        TextType stated = assertInstanceOf(TextType.class,
                compiled.get("unicode.text_type").read(TestDocuments.document("{ min_length: 3 }")));
        assertEquals(Optional.of(3L), stated.minLength());
        // omitting it injects the same thing
        TextType omitted = assertInstanceOf(TextType.class,
                compiled.get("unicode.text_type").read(TestDocuments.document("{}")));
        assertEquals(Optional.of(3L), omitted.minLength());
        // and contradicting it is still caught
        ReadException thrown = assertThrows(ReadException.class,
                () -> compiled.get("unicode.text_type").read(TestDocuments.document("{ min_length: 4 }")));
        assertTrue(thrown.getMessage().contains("cannot be given another value"), thrown.getMessage());
    }

    @Test
    void integerTypeCompilesAndReadsWithSizeLeftAbsent() {
        // integer_type's own `size: numeric.integer_size?` field previously had no Class binding at all
        // under a sealed-hierarchy scan (numeric.integer_size isn't a Top leaf) -- SchemaModelNameBinder has
        // no such restriction (a plain Class.forName lookup), so integer_type compiles cleanly.
        //
        // `size` is left absent in the data here, deliberately -- not to route around anything, but
        // because numeric.integer_size.signed is a primitive boolean sourced from the schema's own
        // `boolean => !enum [true false]`, which resolves to the String "true"/"false", not a real
        // Java boolean -- an already-documented, permanent limit of generic binding (see
        // MetaKernelEndToEndTest's own "text, not a Java boolean" note), unrelated to this test.
        TsonCompiledSchema compiled = compiled();

        Object result = compiled.get("numeric.integer_type").read(TestDocuments.document("{ min: -5 max: 100 }"));

        IntegerType integerType = assertInstanceOf(IntegerType.class, result);
        assertEquals(new IntegerType(Optional.empty(), Optional.of(BigInteger.valueOf(-5)), Optional.empty(),
                Optional.of(BigInteger.valueOf(100)), Optional.empty(), Optional.empty()), integerType);
    }

    @Test
    void theWholeRealMetaKernelSchemaCompilesCleanlyInBindMode() {
        // Every one of the real, registered entries -- including the 5 pure marker roots
        // (atom/product/sum/top, which resolve to real but deliberately non-record
        // sealed interfaces) -- gets a compiled reader; TsonSchemaCompiler's own eager walk builds
        // the whole schema regardless of whether any given entry is ever actually read.
        TsonResolvedSchema raw = KernelBootstrapResolver.kernelSchema();
        TsonSchema linked = TsonSchemaLinker.linkBootstrap(raw);
        TsonCompiledSchema compiled = compiled();

        for (String name : linked.entries().keySet()) {
            compiled.get(name);
        }
        assertEquals(80, linked.entries().size());
    }

    @Test
    void constructorFlaggedTypeWithRealSubtypesDispatchesToTheNamedSubtype() {
        // A standalone schema mirroring text_type's own real shape: a constructor-flagged record
        // with real fields of its own *and* a real subtype composing on top of it (email_type is
        // the real fixture's own such subtype -- see RecordBindReader.Factory's own Javadoc). Before
        // the fix, RecordBindReader.Factory bound "text_type" as a plain record regardless of its
        // own subtypes, so an explicit !email_type value at a text_type-typed position silently read
        // as a TextType, never dispatching to EmailType at all.
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("integer", IntegerType.UNCONSTRAINED);
        entries.put("text", TextType.UNCONSTRAINED);
        entries.put("unicode.text_member_set", ArrayBody.of(TypeRef.of("text")));
        entries.put("normalization", new EnumBody(
                List.of("NONE", "NFC", "NFKC", "NFKC_CASEFOLD")));
        entries.put("unicode.text_type", ((Type) (RecordBody.of(RecordBody.fieldMap(
                        KernelChainFields.chainField(entries),
                        Map.entry("min_length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                        Map.entry("max_length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                        Map.entry("length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                        Map.entry("pattern", RecordField.optionalVoidable(TypeRef.of("text"))),
                        Map.entry("members", RecordField.optionalVoidable(TypeRef.of("unicode.text_member_set"))),
                        Map.entry("normalization", RecordField.defaulted(TypeRef.of("normalization"),
                                new Token("NONE",
                                        Token.Form.UNQUOTED))))))).withSubtypes(List.of("net.email_type")));
        // Both bodies carry the constructor's whole resolved field shape. An abbreviated stand-in used to
        // compile and silently bind null into the components it left out; the binding check refuses it now,
        // which is the same trap CLAUDE.md records against UriType/RegexType, caught at the fixture instead.
        entries.put("net.email_type", ((Type) (RecordBody.of(RecordBody.fieldMap(
                        KernelChainFields.chainField(entries),
                        Map.entry("min_length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                        Map.entry("max_length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                        Map.entry("length", RecordField.optionalVoidable(TypeRef.of("integer"))),
                        Map.entry("pattern", RecordField.optionalVoidable(TypeRef.of("text"))),
                        Map.entry("members", RecordField.optionalVoidable(TypeRef.of("unicode.text_member_set"))),
                        Map.entry("normalization", RecordField.defaulted(TypeRef.of("normalization"),
                                new Token("NONE", Token.Form.UNQUOTED))),
                        Map.entry("spec",
                                RecordField.optionalVoidable(TypeRef.of("text")))))))
                .withSupertypes(List.of("unicode.text_type")));
        TsonResolvedSchema schema = new TsonResolvedSchema("https://example.test/s.tn", List.of(), entries);
        TsonSchema linkedSchema = AsLinked.of(schema);
        DataBindContext context = SchemaModelNameBinder.defaultContext();
        TsonCompiledSchema compiled = TsonSchemaCompiler.compile(linkedSchema, ValueReaderFactoryRegistry.bind(context));

        // No type-ref -- reads against text_type's own body, same as before the fix.
        Object ownResult = compiled.get("unicode.text_type").read(TestDocuments.document("{ min_length: 3 }"));
        TextType textType = assertInstanceOf(TextType.class, ownResult);
        assertEquals(3, textType.minLength().orElseThrow());

        // An explicit !email_type value at the same text_type-typed position now dispatches to
        // email_type's own compiled reader, producing a real EmailType, not a TextType.
        Object subtypeResult = compiled.get("unicode.text_type")
                .read(TestDocuments.document("!net.email_type { min_length: 5 }"));
        io.ltr8.tson.internet.schema.EmailType emailType =
                assertInstanceOf(io.ltr8.tson.internet.schema.EmailType.class, subtypeResult);
        assertEquals(5, emailType.minLength().orElseThrow());
    }

    @Test
    void aPureMarkerRootHasNoOwnDataAndRequiresAnExplicitSubtype() {
        // "top" mangles to the real, sealed Top interface -- a genuine DataClassUnion with nothing
        // instantiable of its own. Its compiled reader still exists (see the previous test), but
        // reading a value with no type-ref against it -- i.e. treating it as if it had real fields
        // of its own -- fails, since there's no Java object "just a top" could construct.
        TsonCompiledSchema compiled = compiled();

        assertThrows(ReadException.class, () -> compiled.get("meta.top").read(TestDocuments.document("{}")));
    }
}
