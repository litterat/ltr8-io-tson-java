package io.ltr8.tson.cli;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.MissingBindingException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Entry point for the {@code tson} command ({@code BACKLOG.md}'s "Front door / ergonomics" -- a CLI,
 * ajv-cli-style): {@code tson validate [--output text|json|tson] <file|->...} and {@code tson compile
 * [--output text|json|tson] <schema>}. Hand-rolled argument parsing, deliberately: the flag set is small and
 * fixed enough that a parsing library buys nothing here.
 *
 * <p><b>Help is two levels, and the split is what keeps either readable.</b> {@code tson --help} lists the
 * commands and nothing else; {@code tson <command> --help} gives that command what it needs -- what it does,
 * its own options, its exit codes, and the shared {@code POLICY_OPTIONS} block for the three that judge a
 * name. A single page carrying all of it made the policy flags a wall of text in front of someone who only
 * wanted to know what {@code hash} does. A usage <em>error</em> still prints the short one-line usage plus
 * the command list, since what a caller needs there is the shape of the invocation they got wrong.
 *
 * <p>Exit codes are Unix-conventional and answer who acts: 0 accepted (or an explicit {@code --help}), 1 rejected
 * and the document is the fix, 2 a usage error (bad arguments, a file that can't be read) or a schema file that does
 * not load -- the documents naming it are each UNDETERMINED and every other document is still judged, 69 ({@code
 * EX_UNAVAILABLE}) a schema not obtained that no rerun obtains -- the reference is the fix, and where this run
 * would not supply it ({@code SCHEMA_NOT_PERMITTED}) the outcome is {@code REJECTED} -- 75 ({@code EX_TEMPFAIL})
 * a schema that could not be reached, 78 ({@code EX_CONFIG}) a type with no Java class here, and 70 ({@code
 * EX_SOFTWARE}) this library failing. See {@link #exitCodeFor} for how a mixed run ranks them -- so a script or
 * agent shelling out gets a clean signal without parsing prose, and never reads a bug, or a missing schema, as
 * an invalid document. Help requested explicitly ({@code --help}/{@code -h}/{@code help}) prints to stdout and
 * exits 0; usage shown because of a mistake (no command, a bad flag) prints to stderr and exits 2.
 *
 * <p>70 covers the two ways a run can end without a verdict, and they print differently: a gap in this
 * library ({@code UnsupportedOperationException}) renders as {@link #notImplemented} -- its own message,
 * which usually names the workaround -- while an internal fault renders as {@link #internalError}, with the
 * stack trace and the request to report it.
 */
public final class TsonCli {

    private static final String USAGE = """
            usage: tson <command> [options]

            commands:
              init-example [<dir>]                 write an example schema + data file to try
              validate [<options>] <file|->...     validate data documents against the schemas they name
              compile [<options>] <schema>         check that a schema document resolves and compiles
              policy [<options>]                   print the Unicode policy and limits this run would apply
              hash <file>                          stamp a document's content hash onto its own !!id
              strip [--keep-docs] <schema>         print a schema's reading form, for a model to read

            options:
              --output text|json|tson    output format (default: text)
              --help, -h                 this help; `tson <command> --help` for a command's own options

            exit codes: 0 ok, 1 checked and rejected, 2 usage error, 69 a schema could not be obtained,
                        75 a schema could not be reached (retry may help), 78 a type has no Java class
                        in this tool, 70 not implemented / internal error""";

    /**
     * The [TSON-DATA] §8.2 flags, printed by the help of each command that takes them.
     *
     * <p>Here rather than in the top-level usage because that is a list of commands, and a caller who has
     * chosen one wants its options and not everything the tool can do. Three commands share the block, so it
     * is stated once -- a second copy is a second thing to keep true.
     */
    private static final String POLICY_OPTIONS = """
            policy options -- what decides whether a document is refused here but accepted elsewhere:
            [TSON-DATA] §8.2 name hygiene, and §9.1's resource limits. Every report states what it was
            judged under.
              --policy <file>               a deployment's policy document, a !policy.processor importing
                                            policy.tn, as the base: each flag below given beside it
                                            replaces the one setting it names, and a limit past what this
                                            processor holds is held at the most it does. The scripts flags
                                            are not taken with it; a file that cannot be applied is a
                                            usage error
              --identifier-policy <level>   level for identifiers (default: highly-restrictive)
              --identifier-per-segment      apply it per _/- segment rather than the whole identifier,
                                            which admits url_адрес while still refusing id_pаy
              --identifier-scripts <A+B>    admit one script combination over and above the level,
                                            e.g. Latin+Cyrillic (repeatable)
              --identifier-allow-look-alikes
                                            drop skeleton distinctness: names in one scope may read
                                            alike, as Latin pass beside a Cyrillic look-alike does
              --token-policy <level>        level for values (default: unrestricted, which scans nothing)
              --token-scripts <A+B>         the same for values; on its own it raises the token level to
                                            single-script, a list of combinations being no configuration
                                            at all under a level that scans nothing (repeatable)
              --max-depth <n>               how deeply a document may nest before this refuses to read it
                                            (default: 64). A refusal is not a verdict: the document may be
                                            read in full by a processor configured for more.
              --max-wait-depth <n>          the longest chain of waits resolving a schema may run, each
                                            entry waiting on the next being ready (default: 64)

            <level> is a UTS #39 §5.2 restriction level: ascii-only, single-script, highly-restrictive,
            moderately-restrictive, minimally-restrictive, unrestricted. The spelling `tson policy` prints
            (HIGHLY_RESTRICTIVE) is accepted too, so its output is usable as its input.

            Reach for the unit or a named combination before dropping a level: both keep the rule
            everywhere else. `tson policy` with the same flags prints what they would apply.""";

    private static final String VALIDATE_USAGE =
            "usage: tson validate [--output text|json|tson] [--schema <file|uri> --type <name>] [<policy options>]"
                    + " <file|->...   (`-` reads one"
                    + " data document from stdin)";

    private static final String VALIDATE_HELP = """
            usage: tson validate [--output text|json|tson] [--schema <file|uri> --type <name>]
                                 [<policy options>] <file|->...

            Validates data documents. Each .tn file is auto-classified as a schema document (its root is
            tagged !schema) or a data document, by content and never by filename, so the order of the
            arguments does not matter. A data file's own !!import selects the schema and its root
            type-ref (!person) the type. A file with no !!import gets a base-syntax and built-in-type
            check instead. Nothing is fetched over the network: a schema no file here declares is
            reported as SCHEMA_NOT_PERMITTED -- this run will not supply it -- which is exit 69.

            A .json file is a JSON encoding of TSON data ([TSON-JSON] §3.1: a JSON file, and .json is
            its extension -- the one place this tool reads a filename, because the axis is the encoding
            and the !!id rule above says nothing about it). A JSON document names neither its schema nor
            its root type, so --schema and --type supply both, out of band ([TSON-JSON] §3.4). They are
            one statement and are given together; they bind every JSON input in the run, so two bindings
            mean two runs. --schema takes a schema file, which joins the run's schemas and binds by the
            !!id it declares wherever the file sits, or the !!id of a schema file on the command line.

            `-` reads one data document from standard input, at most once, always data, and is reported
            under the name "-" (a file really named - is reachable as ./-). It is read as JSON when
            --schema and --type are given, since a .tn document names its own binding and would not need
            them. Schemas must be files.

            options:
              --output text|json|tson    output format (default: text)
              --schema <file|uri>        schema file or identity for the JSON inputs (with --type)
              --type <name>              root type for the JSON inputs (with --schema)

            """ + POLICY_OPTIONS + """


            exit codes: 0 every data file valid, 1 at least one checked and rejected, 2 usage error
                        or a schema file that does not load (documents naming it are not checked, the
                        rest are), 69 a schema nothing would supply, 75 a schema that could not be reached,
                        78 a type with no Java class in this tool, 70 a gap in this library or a fault""";

    private static final String COMPILE_USAGE =
            "usage: tson compile [--output text|json|tson] [<policy options>] <schema>";

    private static final String COMPILE_HELP = """
            usage: tson compile [--output text|json|tson] [<policy options>] <schema>

            Resolves, links, registers and compiles one schema document and reports whether it did so
            cleanly -- every problem it has at the first phase that finds any, each naming the
            declaration it came from and where that declaration is in the source. Needs no --type: this
            checks the whole document, not one type against a value.

            options:
              --output text|json|tson    output format (default: text)

            """ + POLICY_OPTIONS + """


            exit codes: 0 compiled cleanly, 1 checked and rejected, 2 usage error, 69 an !!import of
                        its own could not be obtained, 75 one that could not be reached,
                        78 a type with no Java class in this tool, 70 a gap in this library or a fault""";

    private static final String INIT_USAGE =
            "usage: tson init-example [<dir>]   (writes an example person.tn and person-data.tn; default dir: .)";

    private static final String INIT_HELP = """
            usage: tson init-example [<dir>]

            Writes an example schema (person.tn) and a data document that validates against it
            (person-data.tn) into <dir>, defaulting to the current directory. Edit either and re-run
            `tson validate person.tn person-data.tn` to see what changes. Refuses to overwrite an
            existing file.""";

    private static final String POLICY_USAGE =
            "usage: tson policy [--output text|json|tson] [<policy options>]   (the §8.2 Unicode policy this"
                    + " run would apply; see `tson policy --help` for the policy options)";

    private static final String POLICY_HELP = """
            usage: tson policy [--output text|json|tson] [<policy options>]

            Prints the [TSON-DATA] §8.2 identifier and token policy this run would apply, and the Unicode
            data version behind them -- what decides whether a name is refused here but accepted
            elsewhere, which is in neither your document nor your schema. The same record rides on every
            validate and compile report; this prints it with no document in hand, so a generator can
            conform before it writes rather than after being refused.

            It takes the policy options itself, so it doubles as their dry run: `tson policy
            --identifier-policy ascii-only` prints exactly what a validate under that flag would apply.

            options:
              --output text|json|tson    output format (default: text)

            """ + POLICY_OPTIONS + """


            Exit code is always 0: this is a question about this processor, and it has an answer whatever
            the state of anyone's documents.""";

    private static final String HASH_USAGE =
            "usage: tson hash <file>   (stamps the document's content hash onto its !!id as ?sha256=...)";

    private static final String HASH_HELP = """
            usage: tson hash <file>

            Computes the document's content hash ([TSON-DATA] §2.2.1 -- SHA-256 over every byte after the
            !!id line) and stamps it onto that !!id as ?sha256=<hex>, in place and idempotently. Requires
            an !!id; the id line is excluded from the hash, which is what lets a document carry its own.

            A pinned reference is verified on use: if an !!import, in a data file or a schema, carries
            ?sha256=..., validate hashes what it obtained and errors on a mismatch. The
            pin is not identity, so a pinned reference and a plain one still resolve to the same
            schema.""";

    private static final String STRIP_USAGE =
            "usage: tson strip [--keep-docs] <schema>   (prints the schema's reading form to standard output)";

    private static final String STRIP_HELP = """
            usage: tson strip [--keep-docs] <schema>

            Prints a schema document's reading form to standard output: the same declarations in as few
            tokens as the syntax allows, for a reader that reads the schema rather than loading it -- a
            language model given it in a prompt. The !!id, every !!import pin, and every @doc are
            removed; a reference to the spec's own library is shortened
            to its revision and name (!!import:"41/core"). Each directive and each declaration gets one
            line, with whitespace inside it collapsed to single spaces. Other annotations stay, and other
            references keep their URLs.

            options:
              --keep-docs    keep @doc

            The output is valid syntax but not a loadable schema -- nothing resolves "41/core" -- so the
            file is never rewritten.

            exit codes: 0 printed, 1 not a well-formed schema document, 2 usage error or unreadable file""";

    private TsonCli() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String[] args) {
        if (args.length == 0) {
            System.err.println(USAGE);
            return 2;
        }
        String subcommand = args[0];
        if (isHelpRequest(subcommand)) {
            System.out.println(USAGE);
            return 0;
        }
        List<String> rest = new ArrayList<>(List.of(args).subList(1, args.length));

        try {
            return switch (subcommand) {
                case "init-example" -> runInit(rest);
                case "validate" -> runValidate(rest);
                case "compile" -> runCompile(rest);
                case "policy" -> runPolicy(rest);
                case "hash" -> runHash(rest);
                case "strip" -> runStrip(rest);
                default -> {
                    System.err.println("unknown command '" + subcommand
                            + "' -- expected init-example, validate, compile, policy, hash, or strip");
                    System.err.println(USAGE);
                    yield 2;
                }
            };
        } catch (UsageException e) {
            System.err.println(e.getMessage());
            System.err.println(USAGE);
            return 2;
        } catch (UnsupportedOperationException e) {
            return notImplemented(e);
        } catch (RuntimeException e) {
            return internalError(e);
        }
    }

    /**
     * A gap in this library, reported as one: the exception's own message is the whole report, and the exit
     * code is 70 ({@code EX_SOFTWARE}) -- the same code as a fault, because neither is a verdict on the
     * document.
     *
     * <p>The framing is what differs, and it follows the project's exception-classification policy: an {@code
     * UnsupportedOperationException} across this pipeline means <i>this library hasn't implemented that
     * yet</i>, a thing the person running the command can often work around, and these messages routinely
     * name the workaround ("naming the inner form in its own declaration ... is the way to write this
     * today"). Wrapping that in a bug report and a stack trace buries the one line worth reading, and asks
     * for a report of something already known. The please-report-it treatment stays with {@link
     * #internalError}, where a broken internal invariant really is news.
     */
    static int notImplemented(UnsupportedOperationException e) {
        String message = e.getMessage() == null ? e.toString() : e.getMessage();
        System.err.println("not implemented yet: " + message);
        System.err.println("This is a gap in tson, not a problem with your document"
                + " -- it could not be checked, which is not the same as invalid.");
        return 70;
    }

    /**
     * The exit code for a run that produced problems.
     *
     * <p><b>Rank by who must act first; permanence breaks the tie.</b> A mixed run is the normal path -- the
     * pipeline collects rather than abandoning -- so the order is a stated rule rather than an accident of
     * which check ran first. The party who must act before anyone else's work counts is the one the code
     * names, because until they do, every other fix is wasted. Permanence decides only between ranks where
     * nobody present can act at all.
     *
     * <p>At a command line the actors present are the runner and their files:
     * <ol>
     *   <li><b>70</b> -- nobody present; it needs a release of this library. The more permanent of the two
     *       nobody-present ranks, which is what puts it above 78.</li>
     *   <li><b>78</b> -- nobody present; it needs a differently-wired application. {@code tson} has no flag
     *       that supplies a binding, which is exactly why this is not the runner's to fix.</li>
     *   <li><b>69</b> -- the runner: edit the reference, or supply the schema it names.</li>
     *   <li><b>1</b> -- the runner: edit the document.</li>
     *   <li><b>75</b> -- the runner, by rerunning. Last, because a rerun is advice only when nothing else
     *       needs doing: every other fix ends in a rerun, which retries an unreachable schema for free, while
     *       a bare rerun of a rejected document reaches the same rejection.</li>
     * </ol>
     *
     * <p><b>1 is {@link Outcome#REJECTED}</b>: the document is invalid, or this processor refused it under
     * its [TSON-DATA] §8.2 policy or §9.1 limits, and either way the runner acts by changing what it sent or,
     * for a refusal, this run's configuration (a relaxed policy, {@code --max-depth}). Which of the two it was
     * is the diagnostic's code ({@link Diagnostic.Code#verdict()}, {@link Diagnostic.Code#isRefusal()}), and
     * what is deployment-specific about a refusal is the run's {@code policy}, the policy and data version
     * being properties of the report (§8.2). Above 2 is {@link Outcome#UNDETERMINED}, but for 69: a schema
     * this run would not supply ({@code SCHEMA_NOT_PERMITTED}) is a refusal and its outcome {@code REJECTED},
     * the exit code saying the fix is the reference rather than the document. The two questions part only in
     * a mixed run: a document rejected and also partly unjudged is {@code REJECTED}, since one rejection
     * settles acceptance, while its exit code names whoever must act first.
     *
     * <p><b>78 rather than 70 for a bind mismatch</b>, because {@code EX_CONFIG} is "found in an
     * unconfigured or misconfigured state" and unconfigured is what this is: no class is registered for a
     * type the schema needs. 70 would say this library cannot do it, which is the reading {@link
     * MissingBindingException} exists to prevent.
     *
     * <p>Each note goes to stderr so the report on stdout stays exactly what {@code --output json|tson}
     * promises.
     */
    static int exitCodeFor(Collection<Diagnostic.Code> codes) {
        if (codes.contains(Diagnostic.Code.NOT_IMPLEMENTED)) {
            System.err.println("note: some of this could not be checked -- a construct is not implemented yet"
                    + " (see the NOT_IMPLEMENTED entries above). That is a gap in tson, not a problem with your"
                    + " document.");
            return 70;
        }
        if (codes.contains(Diagnostic.Code.BIND_MISMATCH)) {
            // Deliberately not naming ProcessorConfig.bindings or DataNameBinder the way the diagnostic's own
            // message does: neither has a command-line surface, so the remedy it states is not one the
            // person reading this can carry out.
            System.err.println("note: some of this could not be checked -- a type the schema needs has no"
                    + " Java class in this tool (see the BIND_MISMATCH entries above). Nothing is wrong with"
                    + " your document; checking it needs an application that binds that type.");
            return 78;
        }
        if (codes.stream().anyMatch(PERMANENTLY_UNAVAILABLE::contains)) {
            System.err.println("note: some of this could not be checked -- this run will not supply a schema"
                    + " it names (see the SCHEMA_ entries above). Nothing here has read that schema; pass its"
                    + " file, or check the !!id the reference names. Rerunning as is will not obtain it.");
            return 69;
        }
        boolean unreached = codes.stream().anyMatch(TEMPORARILY_UNAVAILABLE::contains);
        if (unreached && codes.stream().allMatch(TEMPORARILY_UNAVAILABLE::contains)) {
            System.err.println("note: some of this could not be checked -- a schema could not be reached"
                    + " (see the SCHEMA_ entries above). Nothing here has read that schema. This one may"
                    + " succeed if you run it again.");
            return 75;
        }
        if (unreached) {
            System.err.println("note: a schema could not be reached as well (see the SCHEMA_ entries above);"
                    + " the rejection stands whatever a rerun reaches, so fix it first.");
        }
        return 1;
    }

    /** Fetch codes a rerun cannot fix: the reference, or the allow-list it is checked against, has to change. */
    private static final Set<Diagnostic.Code> PERMANENTLY_UNAVAILABLE = Set.of(
            Diagnostic.Code.SCHEMA_NOT_PERMITTED, Diagnostic.Code.SCHEMA_NOT_FOUND,
            Diagnostic.Code.SCHEMA_TOO_LARGE);

    /** Fetch codes a rerun might fix: nothing about the request was wrong, the world did not answer. */
    private static final Set<Diagnostic.Code> TEMPORARILY_UNAVAILABLE = Set.of(
            Diagnostic.Code.SCHEMA_UNREACHABLE, Diagnostic.Code.SCHEMA_TIMEOUT);

    /**
     * A fault in this library, reported as one: the stack trace goes to stderr and the exit code is 70
     * ({@code EX_SOFTWARE}), distinct from every documented outcome.
     *
     * <p>The distinctness is the point. {@code Tson.validate} deliberately rethrows anything that isn't a
     * base-syntax failure rather than dressing a bug up as a diagnostic, and that care is wasted if the CLI
     * lands it on 1 -- a script reading the exit code would be told the document is invalid, and the person
     * running it would go looking for the mistake in their own file. Nothing here can distinguish a fault
     * from a verdict after the fact, so the two get separate codes and the trace is printed rather than
     * summarized.
     *
     * <p>Everything that isn't a declared gap lands here -- {@link #notImplemented} takes {@code
     * UnsupportedOperationException} first, since a gap is known already and has nothing to report.
     */
    static int internalError(RuntimeException e) {
        System.err.println("internal error: " + e);
        System.err.println("This is a bug in tson, not a problem with your document."
                + " Please report it with the stack trace below.");
        e.printStackTrace(System.err);
        return 70;
    }

    private static int runInit(List<String> args) {
        if (hasHelpFlag(args)) {
            System.out.println(INIT_HELP);
            return 0;
        }
        if (args.size() > 1) {
            throw new UsageException(INIT_USAGE);
        }
        Path dir = args.isEmpty() ? Path.of(".") : Path.of(args.get(0));
        return InitCommand.run(dir);
    }

    private static int runHash(List<String> args) {
        if (hasHelpFlag(args)) {
            System.out.println(HASH_HELP);
            return 0;
        }
        if (args.size() != 1) {
            throw new UsageException(HASH_USAGE);
        }
        return HashCommand.run(Path.of(args.get(0)));
    }

    private static int runStrip(List<String> args) {
        if (hasHelpFlag(args)) {
            System.out.println(STRIP_HELP);
            return 0;
        }
        boolean keepDocs = args.remove("--keep-docs");
        if (args.size() != 1 || args.getFirst().startsWith("-")) {
            throw new UsageException(STRIP_USAGE);
        }
        return StripCommand.run(Path.of(args.getFirst()), keepDocs);
    }

    private static int runValidate(List<String> args) {
        if (hasHelpFlag(args)) {
            System.out.println(VALIDATE_HELP);
            return 0;
        }
        PolicyOptions policies = PolicyOptions.consume(args);
        OutputFormat format = OutputFormat.TEXT;
        List<ValidateInput> inputs = new ArrayList<>();
        int stdin = 0;
        String schema = null;
        String rootType = null;

        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            switch (arg) {
                case "--output" -> format = OutputFormat.parse(requireValue(args, ++i, "--output"));
                case "--schema" -> schema = requireValue(args, ++i, "--schema");
                case "--type" -> rootType = requireValue(args, ++i, "--type");
                case "-" -> {
                    stdin++;
                    inputs.add(new ValidateInput.OfStdin());
                }
                default -> inputs.add(new ValidateInput.OfFile(Path.of(arg)));
            }
        }

        if (stdin > 1) {
            // There is one standard input and it is consumed by the first read, so a second `-` could only
            // ever report an empty document. Saying so beats validating nothing and calling it valid.
            throw new UsageException("standard input can only be read once, but `-` was given "
                    + stdin + " times");
        }
        if (inputs.isEmpty()) {
            throw new UsageException(VALIDATE_USAGE);
        }
        return ValidateCommand.run(inputs, format, policies, jsonBinding(schema, rootType, inputs));
    }

    /**
     * The JSON binding, or null when the run has no JSON in it -- [TSON-JSON] §3.4's out-of-band route,
     * which is the only one a command line has.
     *
     * <p>Three usage errors, each because the flag would otherwise mean nothing or half of something.
     * The two flags are one statement, so neither stands alone; a {@code .json} input without them cannot be
     * read at all, since a JSON document names neither its schema nor its root type; and the binding with no
     * JSON input to bind is a flag that changes nothing, which this CLI refuses rather than ignores -- the
     * same habit {@code PolicyOptions} applies to a relaxation that scans nothing.
     */
    private static JsonBinding jsonBinding(String schema, String rootType, List<ValidateInput> inputs) {
        boolean stated = schema != null || rootType != null;
        if (stated && (schema == null || rootType == null)) {
            throw new UsageException("--schema and --type are one binding and are given together: "
                    + (schema == null ? "--schema" : "--type") + " is missing");
        }
        boolean anyJson = inputs.stream().anyMatch(input -> JsonBinding.isJsonFile(input.name()));
        if (!stated) {
            if (anyJson) {
                throw new UsageException("a .json input is read against a schema supplied out of band "
                        + "([TSON-JSON] §3.4) -- give --schema <file|uri> and --type <name>, which a JSON document "
                        + "cannot name for itself the way a .tn document does");
            }
            return null;
        }
        // Stdin has no name to classify by, so the binding is what says it is JSON: the flags exist for
        // nothing else, a TSON document naming its own binding in its header.
        boolean anyStdin = inputs.stream().anyMatch(input -> input instanceof ValidateInput.OfStdin);
        if (!anyJson && !anyStdin) {
            throw new UsageException("--schema and --type bind JSON inputs, and this run has none -- a .tn "
                    + "document names its own schema and root type");
        }
        return new JsonBinding(schema, rootType);
    }

    private static int runCompile(List<String> args) {
        if (hasHelpFlag(args)) {
            System.out.println(COMPILE_HELP);
            return 0;
        }
        PolicyOptions policies = PolicyOptions.consume(args);
        OutputFormat format = OutputFormat.TEXT;
        List<Path> positional = new ArrayList<>();

        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            switch (arg) {
                case "--output" -> format = OutputFormat.parse(requireValue(args, ++i, "--output"));
                default -> positional.add(Path.of(arg));
            }
        }

        if (positional.size() != 1) {
            throw new UsageException(COMPILE_USAGE);
        }
        return CompileCommand.run(positional.get(0), format, policies);
    }

    private static int runPolicy(List<String> args) {
        if (hasHelpFlag(args)) {
            System.out.println(POLICY_HELP);
            return 0;
        }
        PolicyOptions policies = PolicyOptions.consume(args);
        OutputFormat format = OutputFormat.TEXT;
        for (int i = 0; i < args.size(); i++) {
            if (args.get(i).equals("--output")) {
                format = OutputFormat.parse(requireValue(args, ++i, "--output"));
            } else {
                throw new UsageException(POLICY_USAGE);
            }
        }
        return PolicyCommand.run(format, policies);
    }

    private static String requireValue(List<String> args, int index, String flag) {
        if (index >= args.size()) {
            throw new UsageException(flag + " requires a value");
        }
        return args.get(index);
    }

    /** Top-level help: {@code --help}, {@code -h}, or a bare {@code help} subcommand. */
    private static boolean isHelpRequest(String arg) {
        return arg.equals("--help") || arg.equals("-h") || arg.equals("help");
    }

    /** A {@code --help}/{@code -h} flag anywhere in a subcommand's own arguments. */
    private static boolean hasHelpFlag(List<String> args) {
        return args.contains("--help") || args.contains("-h");
    }
}
