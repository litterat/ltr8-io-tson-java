package io.ltr8.tson.cli;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.policy.schema.Processor;
import io.ltr8.tson.base.policy.*;
import io.ltr8.unicode.identifier.RestrictionLevel;

import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The [TSON-DATA] §8.2 policy flags, parsed off one subcommand's argument list -- what {@code validate},
 * {@code compile} and {@code policy} apply to the {@link io.ltr8.tson.Tson} they build.
 *
 * <p><b>Why a CLI may configure this at all, when §8.2 asks that a relaxation not be silent.</b> The rule is
 * about ambient authority -- a policy read from the environment is invisible at the call site and absent
 * from review. A flag is the opposite: it is written down in the CI file or the Makefile that runs the
 * command, and this run's own report states the policy it was judged under. Without it the person running
 * the CLI is told which configuration refused their document and cannot change it, being the deployment the
 * report is describing.
 *
 * <p><b>Every flag is consumed here and nowhere else</b> ({@link #consume}), which is what lets the three
 * subcommands' own argument loops go on seeing only {@code --output} and their positionals.
 */
record PolicyOptions(IdentifierPolicy identifierPolicy, TokenPolicy tokenPolicy,
                     LimitsPolicy limits) {

    /**
     * What {@code ProcessorConfig} applies to a run that configures nothing, restated here because this is where
     * the CLI decides whether a report is worth printing to a person ({@link #isDefault}).
     * {@code PolicyOptionsTest} pins the restatement against a real {@code Tson}.
     */
    static final PolicyOptions DEFAULTS = new PolicyOptions(IdentifierPolicy.defaults(),
            TokenPolicy.unrestricted(), LimitsPolicy.defaults());

    private static final Processor DEFAULT_POLICY = Processor.from(ProcessorPolicy.of(DEFAULTS.identifierPolicy(),
            DEFAULTS.tokenPolicy(), DEFAULTS.limits()));

    /**
     * Whether {@code policy} is what a run configures by saying nothing.
     *
     * <p>A non-default policy is worth stating even on a clean run: [TSON-DATA] §8.2 requires that a relaxation not
     * be silent, and a run that passed {@code --identifier-policy unrestricted} and printed {@code OK} would be exactly
     * that. A run that raised a limit states it on the same terms. The machine formats carry {@code policy} either way.
     */
    static boolean isDefault(Processor policy) {
        return policy.equals(DEFAULT_POLICY);
    }

    /**
     * The level a script list brings with it on a surface whose default scans nothing.
     *
     * <p>{@code permitting(...)} is consulted only by a level that scans, so naming scripts for the token
     * surface -- Unrestricted by default -- would otherwise configure nothing at all. Single Script is the
     * level at which a list of combinations <em>is</em> the whole configuration: a single-script value
     * passes, and a mixed one passes only where the list names it. Anything stricter (ASCII-only) would
     * refuse the very scripts being admitted; anything looser stops scanning again.
     */
    private static final RestrictionLevel IMPLIED_BY_SCRIPTS = RestrictionLevel.SINGLE_SCRIPT;

    /** This run's policies on a fresh {@link ProcessorConfig}. */
    ProcessorConfig applyTo(ProcessorConfig config) {
        return config.withProcessorPolicy(ProcessorPolicy.of(identifierPolicy, tokenPolicy, limits));
    }

    /**
     * Removes every policy flag from {@code args} and returns what they configure -- {@link #DEFAULTS} when
     * none was given.
     *
     * <p>Order-independent: the flags are collected first and the two policies assembled after, so a level
     * stated before or after the relaxations that ride on it reads the same.
     *
     * @throws UsageException a bad level or script name, a flag missing its value, or a relaxation named for
     *                        a surface whose stated level scans nothing
     */
    static PolicyOptions consume(List<String> args) {
        RestrictionLevel identifierLevel = null;
        RestrictionLevel tokenLevel = null;
        int maxDepth = LimitsPolicy.DEFAULT_MAX_DEPTH;
        int maxWaitDepth = LimitsPolicy.DEFAULT_MAX_WAIT_DEPTH;
        boolean perSegment = false;
        boolean lookAlikes = false;
        List<UnicodeScript[]> identifierScripts = new ArrayList<>();
        List<UnicodeScript[]> tokenScripts = new ArrayList<>();

        List<String> rest = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            switch (args.get(i)) {
                case "--identifier-policy" -> identifierLevel = level(value(args, ++i, "--identifier-policy"));
                case "--token-policy" -> tokenLevel = level(value(args, ++i, "--token-policy"));
                case "--identifier-per-segment" -> perSegment = true;
                case "--identifier-allow-look-alikes" -> lookAlikes = true;
                case "--identifier-scripts" ->
                        identifierScripts.add(scripts(value(args, ++i, "--identifier-scripts")));
                case "--token-scripts" -> tokenScripts.add(scripts(value(args, ++i, "--token-scripts")));
                case "--max-depth" -> maxDepth = depth(value(args, ++i, "--max-depth"), "--max-depth");
                case "--max-wait-depth" ->
                        maxWaitDepth = depth(value(args, ++i, "--max-wait-depth"), "--max-wait-depth");
                default -> rest.add(args.get(i));
            }
        }
        args.clear();
        args.addAll(rest);

        IdentifierPolicy identifiers = IdentifierPolicy.of(surfaceLevel("identifier", identifierLevel,
                DEFAULTS.identifierPolicy().level(), perSegment, identifierScripts))
                .withSkeletonDistinctness(!lookAlikes);
        for (UnicodeScript[] combination : identifierScripts) {
            identifiers = identifiers.permitting(combination);
        }
        TokenPolicy tokens = TokenPolicy.of(surfaceLevel("token", tokenLevel, DEFAULTS.tokenPolicy().level(), false,
                tokenScripts));
        for (UnicodeScript[] combination : tokenScripts) {
            tokens = tokens.permitting(combination);
        }
        return new PolicyOptions(perSegment ? identifiers.perSegment() : identifiers, tokens,
                LimitsPolicy.defaults().withMaxDepth(maxDepth).withMaxWaitDepth(maxWaitDepth));
    }

    /**
     * A depth bound -- [TSON-DATA] §9.1's nesting depth or [TSON-SCHEMA] §11.5's wait depth -- as a positive
     * integer, {@code flag} naming which.
     *
     * <p>Refused where it is not one, rather than clamped: a caller who wrote {@code --max-depth 0} meant
     * something, and reading a document under a bound they did not ask for is the one outcome that leaves
     * them unable to explain the result. The library refuses the same value for the same reason.
     */
    private static int depth(String value, String flag) {
        int depth;
        try {
            depth = Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            throw new UsageException(flag + " needs a whole number, not '" + value + "'");
        }
        if (depth < 1) {
            throw new UsageException(flag + " must be at least 1, not " + depth
                    + " -- a limit of 0 admits no document at all");
        }
        return depth;
    }

    /**
     * One surface's level: the stated level or the default, which the caller layers {@code scripts} on.
     * {@code perSegment} is the identifier surface's unit, which the caller applies; both are passed here because
     * they are relaxations of the level, and so refused against a level that scans nothing.
     *
     * <p><b>A script list brings its own level where the default scans nothing</b> (see {@link
     * #IMPLIED_BY_SCRIPTS}) -- {@code --token-scripts Latin+Cyrillic} on its own means "values are one
     * script, or one of these combinations", which is what someone naming scripts for a surface is asking
     * for. A level the caller stated is never overridden.
     *
     * <p><b>A relaxation against a level that scans nothing is refused, not ignored.</b> {@code
     * --token-policy unrestricted --token-scripts Latin+Cyrillic} configures nothing whatever, and silently
     * accepting it would leave the caller believing a restriction is in force: a policy that cannot mean what it
     * says is never quietly accepted. {@code --identifier-allow-look-alikes} is not such a relaxation -- skeleton
     * distinctness is no part of the level, and means the same under every one.
     */
    private static RestrictionLevel surfaceLevel(String surface, RestrictionLevel stated,
                                                 RestrictionLevel fallback, boolean perSegment,
                                                 List<UnicodeScript[]> scripts) {
        boolean relaxed = perSegment || !scripts.isEmpty();
        RestrictionLevel level = stated;
        if (level == null) {
            level = relaxed && !fallback.restrictsScripts() ? IMPLIED_BY_SCRIPTS : fallback;
        }

        if (relaxed && !level.restrictsScripts()) {
            String given = scripts.isEmpty() ? "--" + surface + "-per-segment"
                    : "--" + surface + "-scripts" + (perSegment ? " and --" + surface + "-per-segment" : "");
            throw new UsageException("--" + surface + "-policy " + spelling(level) + " scans no scripts, so the "
                    + given + " given with it would configure nothing -- state a level that scans, or drop the"
                    + " relaxation");
        }
        return level;
    }

    /**
     * A UTS #39 §5.2 level, under the enum's own names -- so a level copied out of {@code tson policy}'s
     * output is a level this accepts. {@code -} and {@code _} are interchangeable and case is ignored,
     * because {@code highly-restrictive} is what a person types and {@code HIGHLY_RESTRICTIVE} is what they
     * copy.
     */
    private static RestrictionLevel level(String value) {
        try {
            return RestrictionLevel.valueOf(value.replace('-', '_').toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new UsageException("unknown restriction level '" + value + "' -- expected one of "
                    + String.join(", ", levels()));
        }
    }

    /** One admitted combination, written {@code Latin+Cyrillic} -- UTS #39 §5.2's own device for Latn+Jpan. */
    private static UnicodeScript[] scripts(String value) {
        String[] names = value.split("\\+");
        UnicodeScript[] scripts = new UnicodeScript[names.length];
        for (int i = 0; i < names.length; i++) {
            try {
                scripts[i] = UnicodeScript.forName(names[i].strip());
            } catch (IllegalArgumentException e) {
                throw new UsageException("unknown script '" + names[i].strip() + "' in '" + value
                        + "' -- expected Unicode script names joined by '+', such as Latin+Cyrillic");
            }
        }
        return scripts;
    }

    /** The six levels as the flags spell them, for a usage message. */
    private static List<String> levels() {
        return java.util.Arrays.stream(RestrictionLevel.values()).map(PolicyOptions::spelling).toList();
    }

    private static String spelling(RestrictionLevel level) {
        return level.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static String value(List<String> args, int index, String flag) {
        if (index >= args.size()) {
            throw new UsageException(flag + " requires a value");
        }
        return args.get(index);
    }
}
