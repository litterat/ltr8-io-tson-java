package io.ltr8.tson;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Tson#validateSchema}, the schema-side peer of {@link Tson#validate} -- and the first caller that
 * actually composes resolution and linking with a receiver, so it is where the phase boundary is enforced
 * rather than merely documented.
 */
class TsonValidateSchemaTest {

    private static final String HEADER = """
            !!id:"https://example.test/validate-schema-test.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema\s""";

    private static List<Diagnostic> check(String body) {
        return BundledTson.of().validateSchema(HEADER + body);
    }

    /**
     * <b>An {@code !!import} nobody would serve is a fetch failure with a stated reason.</b> This is the
     * schema-document channel of the same problem a read hits, and it must answer the same way: {@code
     * SCHEMA_NOT_PERMITTED} and its four siblings for "no schema was obtained", one per reason, since whose
     * doing that was -- {@code NOT_PERMITTED} for a reference this deployment refuses being the
     * author's to fix, where {@code TIMEOUT} is not. The {@code actual} half names the reference itself,
     * since that is what the author would go and look at.
     */
    @Test
    void anUnfetchableImportStatesWhyItCouldNotBeFetched() {
        SchemaSource refusing = uri -> {
            throw new SchemaFetchException(uri, SchemaFetchException.Reason.NOT_PERMITTED,
                    "not an allowed host", null);
        };
        List<Diagnostic> problems = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(refusing)))
                .validateSchema("""
                !!id:"https://example.test/importer.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://example.test/nowhere.tn"
                !schema { t => text }
                """);

        assertEquals(1, problems.size(), problems::toString);
        Diagnostic problem = problems.getFirst();
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problem.code());
        assertEquals(Optional.of("https://example.test/nowhere.tn"), problem.actualIfStated());
    }

    /**
     * <b>A choice or a tuple is no parametric record's body</b> (§5.10): a parametric record's body is a record body, so a
     * choice or a tuple over a parameter there is one diagnostic against the declaration. Inside a parametric record either
     * is written in place, the parameter at its slot.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{ result => <T> ( T | error )  error => { code: text } }",  // §5.4 variants, as the body
            "{ pair => <T> [T, text] }"})                                 // tuple elements
    void aParameterInACollectionSlotIsRefused(String body) {
        List<Diagnostic> problems = check(body);
        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, problems.getFirst().code());
    }

    /**
     * A failure inside a form written in place is reported against the declaration that wrote it, and names
     * the form: {@code use => { u: [some_typo] }} lands on {@code /use} at its own line, as the same mistake
     * spelled {@code u: some_typo} does. Nothing here involves a parametric record.
     */
    @Test
    void aFailureInsideAFormInPlaceIsReportedAgainstTheDeclarationThatWroteIt() {
        List<Diagnostic> inPlace = check("{ use => { u: [some_typo] } }");
        List<Diagnostic> plain = check("{ use => { u: some_typo } }");

        assertEquals(1, inPlace.size(), inPlace::toString);
        assertEquals(plain.getFirst().schemaPointer(), inPlace.getFirst().schemaPointer(), "same declaration");
        assertEquals(plain.getFirst().schemaPosition().map(SourcePosition::line),
                inPlace.getFirst().schemaPosition().map(SourcePosition::line), "and the same line");
        assertTrue(inPlace.getFirst().message().contains("'[some_typo]'"),
                () -> "named by the form the author wrote: " + inPlace.getFirst().message());
    }

    /**
     * <b>A defect in a parametric record's text belongs to the parametric record, not to whoever applied it.</b>
     * {@code box} is judged at its declaration, and its text surfaces again where {@code box<text>} closes, in place
     * at {@code holder}'s field, a line that is not wrong and does not contain the name. That second statement is
     * the first one, and is not reported again.
     *
     * <p><b>The subject moves with the location</b>: naming {@code 'box<text>'} would state the mistake against an
     * application that is itself correct, and name a different one for every applier.
     */
    @Test
    void aDefectInsideAParametricRecordIsReportedAgainstTheParametricRecord() {
        List<Diagnostic> problems = check("""
                {
                  box => <T> { v: T  w: no_such_type }
                  holder => { b: box<text> }
                }""");

        assertEquals(1, problems.size(), problems::toString);
        Diagnostic only = problems.getFirst();
        assertEquals(Optional.of("/box"), only.schemaPointer());
        assertEquals(Optional.of(5), only.schemaPosition().map(SourcePosition::line));
        assertEquals("'box' field 'w' has an unresolved reference 'no_such_type'", only.message());
    }

    /**
     * A closed form a parametric record holds in place is reported against the parametric record that wrote it, and named by
     * the form, as one inside a closed record is.
     */
    @Test
    void aParametricRecordHoldingAContainerIsBlamedForItsOwnText() {
        assertBlamed("boxes => <T> { t: T  bad: [no_such_type] }", "/boxes",
                "'[no_such_type]' element_type has an unresolved reference 'no_such_type'");
    }

    @Test
    void aParametricRecordAppliedByAnotherParametricRecordIsBlamedForItsOwnHeldText() {
        assertBlamed("inner => <T> { i: T  bad: no_such_type }", "/inner",
                "'inner' field 'bad' has an unresolved reference 'no_such_type'");
    }

    /** One open declaration, applied once by a {@code holder} that is itself correct. */
    private static void assertBlamed(String declaration, String pointer, String message) {
        String name = declaration.substring(0, declaration.indexOf(' '));
        List<Diagnostic> problems = check("{\n  " + declaration + "\n  holder => { b: " + name + "<text> }\n}");

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Optional.of(pointer), problems.getFirst().schemaPointer());
        assertEquals(Optional.of(5), problems.getFirst().schemaPosition().map(SourcePosition::line));
        assertEquals(message, problems.getFirst().message());
    }

    /** §5.10's partial application: the alias wrote the name, and the application it composes into did not. */
    @Test
    void anAliasIsBlamedForAnArgumentItSuppliesItself() {
        List<Diagnostic> problems = check("""
                {
                  pair => <A, B> { first: A  second: B }
                  half => <B> pair<no_such_type, B>
                  holder => { b: half<text> }
                }""");

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Optional.of("/half"), problems.getFirst().schemaPointer());
        assertEquals(Optional.of(6), problems.getFirst().schemaPosition().map(SourcePosition::line));
    }

    /**
     * One mistake in a parametric record is one mistake however many declarations apply it. Each application closes its
     * own record in place and each fails identically, so without this the author gets the same sentence once per
     * applier -- and the count is a property of the schema's callers rather than of the defect.
     */
    @Test
    void aParametricRecordDefectIsReportedOncePerDefectNotOncePerApplication() {
        List<Diagnostic> problems = check("""
                {
                  box => <T> { v: T  w: no_such_type }
                  first => { b: box<text> }
                  second => { b: box<int32> }
                  third => { b: box<float32> }
                }""");

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Optional.of("/box"), problems.getFirst().schemaPointer());
    }

    /**
     * A parametric record is judged at its declaration for what no argument changes (§5.10, §5.10.1): a name that is
     * neither a parameter nor an entry, an unguarded recursion, a selector no token denotes and a literal out of its
     * closed type's range are each reported once, against the parametric record, whether nothing applies it, a
     * declaration applies it or a record holds an application of it in place.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "box => <T> { v: T  w: no_such_type }",
            "box => <T> { v: T  w: [{ x: no_such_type }] }",
            "box => <T> { v: T  w: no_such_head<T> }",
            "box => <T> { v: T  next: box<T> }",
            "box => <T> { k: selector =?  v: T }",
            "box => <T> { v: T  n?: int8 ~ 500 }"})
    void aParametricRecordIsJudgedOnceAtItsDeclaration(String declaration) {
        String selector = "\n  selector => { k: text }";
        for (String applier : List.of("", "\n  b => box<text>", "\n  holder => { f: box<text> }",
                "\n  b => box<text>\n  holder => { f: box<int32> }")) {
            // At a slot, a recursion with no declaration to tie to (§5.10.1) and an abstract record in place (§4.2)
            // are the holder's own faults.
            if ((declaration.contains("next: box<T>") || declaration.contains("=?")) && applier.contains("holder")) {
                continue;
            }
            List<Diagnostic> problems = check("{\n  " + declaration + selector + applier + "\n}");

            assertEquals(List.of("/box"), problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList(),
                    () -> declaration + applier + ": " + problems);
        }
    }

    /** The diagnostics, word for word, of the three cases a parametric record nobody applies is now judged for. */
    @Test
    void anUnappliedParametricRecordIsJudgedForItsOwnText() {
        assertEquals(List.of("'box' field 'w' has an unresolved reference 'no_such_type'"),
                check("{ box => <T> { v: T  w: no_such_type } }").stream().map(Diagnostic::message).toList());
        assertTrue(check("{ loop => <T> { v: T  next: loop<T> } }").getFirst().message()
                .startsWith("'loop' can never be satisfied by any document: loop needs loop"));
        assertTrue(check("{ base => { k: text }  p => <T> { k: base =?  v: T } }").getFirst().message()
                .startsWith("'p': discriminator field 'k' is declared 'base', which is not an atom or an enum"));
        assertTrue(check("{ t => <T> { a: T  n?: int8 ~ 500 } }").getFirst().message()
                .startsWith("'t': field 'n' is declared 'int8', but its default 500 is not a value of that type"));
    }

    /** A parametric record's verdict is known before its applications are judged, and reported where it stands. */
    @Test
    void referenceVerdictsAreReportedInDeclarationOrder() {
        List<Diagnostic> problems = check("""
                {
                  first => { x: nope }
                  box => <T> { v: T  w: no_such_type }
                  last => { y: nada }
                }""");

        assertEquals(List.of("/first", "/box", "/last"),
                problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList(), problems::toString);
    }

    /** What depends on a parameter keeps its verdict where the application closes. */
    @Test
    void whatAParameterDecidesIsStillJudgedWhereTheApplicationCloses() {
        assertEquals(List.of(), check("{ pair => <A, B> { v: (A | B) } }"));
        List<Diagnostic> problems = check("{ pair => <A, B> { v: (A | B) }  p => pair<text, text> }");
        assertEquals(List.of("/p"), problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList(),
                problems::toString);
    }

    /** The same rule for a name that is a name: {@code some_typo} is the applier's typo, not the parametric record's. */
    @Test
    void anUnresolvedArgumentStaysWithTheApplier() {
        assertStaysWithTheApplier("box<some_typo>",
                "'box<some_typo>' field 'v' has an unresolved reference 'some_typo'");
    }

    /**
     * A refusal of a construction written in place names the application as written: {@code meta.ref<nope>} is a
     * reference over a name nothing declares.
     */
    @Test
    void anUnresolvedReferenceApplicationIsNamedAsWritten() {
        List<Diagnostic> problems = check("{\n  r => { f: meta.ref<nope> }\n}");

        assertEquals(1, problems.size(), problems::toString);
        assertTrue(problems.getFirst().message().contains("'meta.ref<nope>'"), problems.getFirst().message());
        assertFalse(problems.getFirst().message().contains("reference_nope"), problems.getFirst().message());
    }

    private static void assertStaysWithTheApplier(String application, String message) {
        List<Diagnostic> problems =
                check("{\n  box => <T> { v: T }\n  holder => { b: " + application + " }\n}");

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Optional.of("/holder"), problems.getFirst().schemaPointer());
        assertEquals(Optional.of(6), problems.getFirst().schemaPosition().map(SourcePosition::line));
        assertEquals(message, problems.getFirst().message());
    }

    /**
     * A closed declaration's own typo is never handed to a parametric record, however the name reads there: the failing
     * entry here is the author's own declaration and already carries the line they wrote.
     */
    @Test
    void aClosedDeclarationKeepsItsOwnTypoEvenWhenAParametricRecordNamesIt() {
        List<Diagnostic> problems = check("""
                {
                  box => <T> { no_such_type: T }
                  use => { u: no_such_type }
                  holder => { b: box<text> }
                }""");

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Optional.of("/use"), problems.getFirst().schemaPointer());
    }

    @Test
    void aSoundSchemaReportsNothing() {
        assertEquals(List.of(), check("""
                {
                  my_int => int32
                  my_record => { value: int32 }
                }
                """));
    }

    /**
     * Every broken declaration gets its own verdict in one pass, rather than the first aborting the document.
     *
     * <p><b>This now carries what a gap fixture used to demonstrate beside it, because no schema-side gap is
     * reachable any more.</b> A construct this library has not implemented is reported and not thrown, so the
     * declarations around it still get their verdicts, and the code is what keeps the two apart: {@code
     * NOT_IMPLEMENTED} says this could not be checked where {@code SCHEMA_ERROR} says this is wrong -- a
     * consumer conflating them is wrong in the direction that matters, calling a document invalid that was
     * never judged. Three fixtures held that in turn and each was closed by the work that followed it: a
     * parameter in a collection-valued slot (the author's error now), a parameterized supertype, and one
     * parametric record applied to another. The machinery is untouched -- {@code SchemaResolver} still routes an
     * {@code UnsupportedOperationException} through the receiver, in the catch inside its memoized getter --
     * so the day a schema-side gap reappears this should become a fixture again.
     *
     * <p><b>The read side does have reachable gaps, and they cannot serve as a fixture here</b>: a read gap
     * escapes as an exception instead of reaching a receiver, so it never becomes a {@code Diagnostic} at
     * all. {@code TsonCliTest} pins both halves end to end -- that such a run exits 70 with the right
     * framing, and that it currently loses every other document's verdict on the way.
     */
    @Test
    void everyBrokenDeclarationIsReportedInOnePass() {
        List<Diagnostic> problems = check("""
                {
                  widens => !uint8 ^ { min: -10 }
                  fine => int32
                  declared_twice => { value: int32  value: int32 }
                  typo_in_source => !no_such_atom ^ { max: 1 }
                }
                """);

        assertEquals(List.of("/declared_twice", "/typo_in_source", "/widens"),
                problems.stream().map(d -> d.schemaPointer().orElseThrow()).sorted().toList());
    }

    /**
     * A broken parametric record declaration is one problem, and its applications are not further problems. The
     * placeholder a failed declaration leaves behind keeps that declaration's own type parameters, so
     * {@code bl<int32>} arity-checks against it and closes silently; with the parameter list dropped, the
     * application was told that {@code bl} "declares no type parameters ... drop the argument list" -- the
     * one piece of advice guaranteed to be wrong, since following it breaks the schema further while the
     * real fix is upstream. Both placeholders are pinned, the desugarer's and the resolver's, because a
     * parametric record can fail at either phase.
     */
    @Test
    void anApplicationOfABrokenParametricRecordAddsNoDiagnosticOfItsOwn() {
        for (String broken : List.of("bl => <T> { v: T  v: T }", "bl => <T> [T; 0..]")) {
            List<Diagnostic> problems = check("""
                    {
                      %s
                      use => { b: bl<int32> }
                    }
                    """.formatted(broken));

            assertEquals(List.of("/bl"),
                    problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList(), broken);
        }
    }

    /**
     * A growing recursion is reported where it is declared, once: its argument is no name (§5.3), the declaration
     * fails, and an application of it closes against the placeholder left in its place, reporting nothing further.
     */
    @Test
    void aGrowingParametricRecordIsReportedAtItsDeclarationAndNotAgainAtItsApplication() {
        List<Diagnostic> problems = check("""
                {
                  box => <T> { v: T }
                  weird => <T> { next?: weird<box<T>>? }
                  use => { w: weird<int32> }
                }
                """);

        assertEquals(List.of("/weird"), problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList());
        assertTrue(problems.get(0).message().contains("'box<T>' is passed as an argument of 'weird<box<T>>'"),
                problems.get(0).message());
    }

    /**
     * An invalid sugar form is one declaration's problem, and reads as one. Desugaring runs inside
     * {@code resolveSchema}, so its throw used to land in this method's document-level catch and be reported
     * at RFC 6901's root pointer with no declaration name and no position -- one mislocated diagnostic
     * standing in for however many problems the schema actually had. Both halves are pinned here: the sugar
     * form is attributed to {@code vacuous}, and the unrelated {@code widens} is reported alongside it rather
     * than never being reached.
     */
    @Test
    void anInvalidSugarFormNamesItsDeclarationAndDoesNotHideTheRest() {
        List<Diagnostic> problems = check("""
                {
                  vacuous => [int32; 0..]
                  widens => !uint8 ^ { min: -10 }
                  fine => int32
                }
                """);

        assertEquals(List.of("/vacuous", "/widens"),
                problems.stream().map(d -> d.schemaPointer().orElseThrow()).sorted().toList());
        Diagnostic sugar = problems.stream().filter(d -> d.schemaPointer().equals(Optional.of("/vacuous")))
                .findFirst().orElseThrow();
        assertEquals("example.test/validate-schema-test.tn", sugar.schemaId());
        assertTrue(sugar.schemaPosition().isPresent(), "a sugar-form error carries the declaration's position");
        assertTrue(sugar.message().contains("pins a floor of zero"), sugar.message());
    }

    /**
     * The phase boundary. {@code widens} fails to resolve and {@code dangling} has an unresolved reference,
     * which is a *linking* problem -- only the resolution failure is reported, because a reference may well
     * resolve once the declaration it points at does, so reporting it now would be reporting a possible
     * consequence of the first error as though it were independent.
     */
    @Test
    void linkingDoesNotRunWhenResolutionReportedSomething() {
        List<Diagnostic> problems = check("""
                {
                  widens => !uint8 ^ { min: -10 }
                  dangling => { x: no_such_type }
                }
                """);

        assertEquals(List.of("/widens"), problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList());
    }

    /** With resolution clean, linking runs and reports its own problems -- both of them. */
    @Test
    void linkingProblemsAreReportedWhenResolutionIsClean() {
        List<Diagnostic> problems = check("""
                {
                  a => { x: no_such_type }
                  b => { y: also_missing }
                  fine => int32
                }
                """);

        assertEquals(List.of("/a", "/b"), problems.stream().map(d -> d.schemaPointer().orElseThrow()).sorted().toList());
    }

    /** Every schema diagnostic names its schema and where in the source it is (§8.1's MUST). */
    @Test
    void diagnosticsCarryTheSchemaIdentityAndPosition() {
        for (Diagnostic problem : check("{ widens => !uint8 ^ { min: -10 } }")) {
            assertEquals("example.test/validate-schema-test.tn", problem.schemaId());
            assertTrue(problem.schemaPosition().isPresent());
            assertEquals(Optional.empty(), problem.path(), "a schema problem has no data location");
        }
    }

    /** Never throws for a bad input document -- malformed syntax comes back as a diagnostic like anything else. */
    @Test
    void malformedSyntaxIsADiagnosticNotAnException() {
        List<Diagnostic> problems = BundledTson.of().validateSchema(HEADER + "{ oops => ");

        assertFalse(problems.isEmpty());
    }

    /** Parsing is a reporting phase like resolution: every declaration's syntax error, in one pass. */
    @Test
    void everySyntaxErrorIsReportedInOnePass() {
        List<Diagnostic> problems = check("""
                {
                  first => { x: }
                  fine => int32
                  second => { quantity: !int32 ^ { min: 1 } }
                }
                """);

        assertEquals(List.of("/first", "/second"),
                problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList());
        assertEquals("example.test/validate-schema-test.tn", problems.get(0).schemaId());
        assertTrue(problems.get(0).schemaPosition().isPresent(), "a schema syntax error locates itself in the schema");
        assertEquals(Optional.empty(), problems.get(0).path(), "a schema document is not data");
    }

    /**
     * A syntax error stops the pipeline before resolution, so the unresolved reference the *broken*
     * declaration would have caused is not reported on top of it. {@code fine} references {@code missing},
     * which nothing declares -- a real resolution error, and one an author cannot act on until the syntax is
     * fixed, since the fix may well declare it.
     */
    @Test
    void aSyntaxErrorStopsThePipelineBeforeResolutionSpeaks() {
        List<Diagnostic> problems = check("""
                {
                  broken => { x: }
                  fine => { y: missing }
                }
                """);

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Diagnostic.Code.VALIDATION_ERROR, problems.get(0).code());
    }

    /** An inline atom refinement is the one syntax error worth naming the fix for, not just the token. */
    @Test
    void anInlineAtomRefinementIsToldHowToBecomeADeclaration() {
        List<Diagnostic> problems = check("{ order => { quantity: !int32 ^ { min: 1 } } }");

        assertEquals(1, problems.size(), problems::toString);
        assertTrue(problems.get(0).message().contains("declare a named type instead"),
                problems.get(0)::message);
    }

    /** A document-level problem carries RFC 6901's root pointer rather than naming a declaration. */
    @Test
    void anUnloadableImportIsReportedAgainstTheDocument() {
        List<Diagnostic> problems = BundledTson.of().validateSchema("""
                !!id:"https://example.test/bad-import.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://example.test/nothing-here.tn"
                !schema { my_int => int32 }
                """);

        assertFalse(problems.isEmpty());
        assertEquals(Optional.of(""), problems.get(0).schemaPointer());
    }

    /**
     * An {@code !!import} whose target carries a different {@code !!id} than the reference it was fetched
     * under ([TSON-DATA] §2.2.1's cross-check) is an authoring/publishing error, so it reports like one
     * rather than escaping as a library fault -- the CLI keeps exit 1 and exit 70 apart on exactly that
     * distinction, and {@link Tson#validateSchema} promises never to throw for a bad document.
     */
    @Test
    void anImportWhoseTargetOwnsAnotherIdentityIsReportedAgainstTheDocument() {
        String lib = """
                !!id:"https://example.test/its-real-name.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { widget => { name: text } }
                """;
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of(uri -> {
                    if (uri.equals("https://example.test/fetched-as.tn")) {
                        return lib;
                    }
                    throw new IllegalStateException("no schema for " + uri);
                })));

        List<Diagnostic> problems = tson.validateSchema("""
                !!id:"https://example.test/mismatched-import.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://example.test/fetched-as.tn"
                !schema { holder => { w: widget } }
                """);

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Optional.of(""), problems.getFirst().schemaPointer());
        assertTrue(problems.getFirst().message().contains("identity mismatch"), problems::toString);
    }

    /** A schema that failed is not registered, so a later call can't find a half-resolved entry from it. */
    @Test
    void aFailedSchemaIsNotRegistered() {
        Tson tson = BundledTson.of();

        assertFalse(tson.validateSchema(HEADER + "{ widens => !uint8 ^ { min: -10 } }").isEmpty());
        assertTrue(tson.schemaRegistry().get("https://example.test/validate-schema-test.tn").isEmpty());
    }
}
