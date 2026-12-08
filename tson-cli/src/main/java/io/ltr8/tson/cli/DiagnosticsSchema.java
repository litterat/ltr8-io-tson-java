package io.ltr8.tson.cli;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.unicode.identifier.RestrictionLevel;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.base.bind.AtomContext;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Compiles this module's own {@code diagnostics.tn} (a small schema, importing core.tn and
 * policy.tn, declaring {@code diagnostic}/{@code validation_report}/{@code file_report}/{@code
 * validation_run} over policy.tn's {@code policy.processor}), *compiled* in object-binding mode --
 * bound directly to {@link CliDiagnostic}/{@link CliPolicy}/{@link ValidationReport}/{@link
 * FileReport}/{@link ValidationRun} via
 * {@link #BINDER} -- what {@link OutputFormat#TSON} reads a written report back through, to prove
 * the emitted text is genuinely valid against a real TSON schema, not just structurally similar to
 * one.
 *
 * <p>A fresh {@link Tson} of its own -- resolution always runs in object-binding mode internally
 * (see that class's own Javadoc for why), and this schema is independently *compiled* here in
 * object-binding mode too, unlike a user schema {@code validate}/{@code compile} reads in DOM mode
 * instead. Each call builds its own fresh {@link Tson}, so this schema's own registration never
 * collides with a user schema's.
 */
final class DiagnosticsSchema {

    private static final DataNameBinder BINDER = name -> switch (name) {
        case "validation_run" -> ValidationRun.class;
        case "file_report" -> FileReport.class;
        case "validation_report" -> ValidationReport.class;
        case "diagnostic" -> CliDiagnostic.class;
        case "policy.processor" -> CliPolicy.class;
        case "policy.identifier_policy" -> CliPolicy.CliIdentifierPolicy.class;
        case "policy.token_policy" -> CliPolicy.CliTokenPolicy.class;
        case "policy.limits" -> CliPolicy.CliLimits.class;
        case "diagnostic_code" -> Diagnostic.Code.class;
        case "outcome" -> Outcome.class;
        case "policy.restriction_level" -> RestrictionLevel.class;
        default -> SchemaModelNameBinder.INSTANCE.resolve(name);
    };

    private DiagnosticsSchema() {
    }

    static TsonCompiledSchema compiled() {
        DataBindContext context =
                DataBindContext.builder().nameBinder(BINDER).registerAtoms(AtomContext.hostTypes()).build();
        Tson tson = Tson.of(ProcessorConfig.defaults().withDataBindContext(context));
        return tson.bindRegistry().compile(tson.resolve(readResource("/diagnostics.tn")));
    }

    private static String readResource(String path) {
        try (InputStream in = DiagnosticsSchema.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException(path + " not found on the classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
