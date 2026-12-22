package io.ltr8.tson.cli;

import io.ltr8.tson.policy.schema.Processor;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.policy.ProcessorPolicy;

import java.util.List;

/**
 * The result of one {@code validate} invocation: {@code outcome} for the run as a whole, one {@link
 * FileReport} per data document validated, and {@code errors} for anything that went wrong with the
 * invocation itself rather than with any one document.
 *
 * <p><b>Always the shape {@code validate} emits</b>, one data file or twenty, so a machine consumer
 * never branches on file count to find the diagnostics. {@code compile} keeps rendering a bare {@link
 * ValidationReport} instead -- it checks exactly one schema and has no file list to name.
 *
 * <p><b>The two error lists say two different things.</b> {@code errors} is populated only by the
 * failures that stop the run before any data is read -- a file that can't be read while being
 * classified, a schema document with no {@code !!id}, an argument list with no data files in it -- and
 * those are exit 2, with the run {@link Outcome#UNDETERMINED} because nothing was judged. A document that read
 * lands in its own {@link FileReport} carrying its own outcome. So {@code errors} non-empty means "the
 * invocation was wrong", never "your document was", and a consumer can tell the two apart without reading
 * the messages. Shape matches {@code
 * diagnostics.tn}'s own {@code validation_run} field for field.
 *
 * <p><b>{@code policy} is stated once here rather than on the diagnostics.</b> A [TSON-DATA] §8.2
 * name-hygiene refusal depends on this processor's own configuration and on Unicode tables the UCD does
 * not freeze, so the same document may be refused here and accepted elsewhere; the run says what judged it,
 * one statement for every file in it, since the answer cannot differ between two problems in one
 * invocation. Present on a run that refused nothing too -- what it explains is the verdict, not the
 * refusal, and a consumer diffing two runs' reports needs it on the passing one as well.
 *
 * <p>Public for the same reason {@link CliDiagnostic} is -- see its own Javadoc.
 */
public record ValidationRun(Outcome outcome, Processor policy, List<FileReport> files,
                            List<CliDiagnostic> errors) {

    /** A run that got as far as validating documents: the verdict is every file's verdict. */
    static ValidationRun of(ProcessorPolicy policy, List<FileReport> files) {
        return new ValidationRun(Outcome.ofFiles(files), Processor.from(policy), files, List.of());
    }

    /** A run that never reached a document -- no files, one run-level problem, and exit 2. */
    static ValidationRun failed(ProcessorPolicy policy, Diagnostic.Code code, String message) {
        return failed(policy, List.of(CliDiagnostic.minimal(code, message)));
    }

    /**
     * {@link #failed(ProcessorPolicy, Diagnostic.Code, String)} for a failure that has several diagnostics of its
     * own.
     */
    static ValidationRun failed(ProcessorPolicy policy, List<CliDiagnostic> errors) {
        // Exit 2: the invocation was wrong, so nothing was judged and acceptance cannot be stated.
        return new ValidationRun(Outcome.UNDETERMINED, Processor.from(policy), List.of(), List.copyOf(errors));
    }
}
