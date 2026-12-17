package io.ltr8.tson.base.policy;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.diagnostics.IdentifierDiagnostics;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.unicode.identifier.RestrictionLevel;
import io.ltr8.unicode.identifier.Unicode;

import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * [TSON-DATA] §8.2's <b>identifier policy</b>: all three name-hygiene mechanisms, as a deployment configures
 * them for the positions that hold a name. Skeleton distinctness over a scope ({@link
 * #appliesSkeletonDistinctness()}), {@code Identifier_Status} (the restricted-character rule, which the level
 * carries), and a restriction level ({@link #level()}) applied to a unit that is the whole name or each
 * segment of it ({@link #isPerSegment()}).
 *
 * <p><b>A name is judged under its family's profile as well as this policy</b> ({@link #judge}). The profile
 * says what the name's own characters are: one it adds -- §7.7's {@code -}, a profile's {@code $} -- meets no
 * restricted-character rule, and one it adds that is not {@code XID_Continue} divides the name into segments
 * ({@link #perSegment()}). The policy is the deployment's and the profile the schema's, and
 * neither stands in for the other: §8.2 forbids a schema to carry a policy, and a profile only ever decides
 * what is a name.
 *
 * <p><b>Two axes for the level, not one ladder.</b> The level says which script combinations a unit may
 * contain; the unit says whether it applies to the whole name or to each segment. They are independent,
 * because per-segment {@link RestrictionLevel#HIGHLY_RESTRICTIVE} and {@link
 * RestrictionLevel#MODERATELY_RESTRICTIVE} are incomparable: the first admits {@code id_пользователя}
 * (Latin and Cyrillic, never inside one word) and refuses Latin+Devanagari; the second does the opposite.
 *
 * <p><b>Skeleton distinctness has a switch of its own</b>, since §8.2 requires each of the three to be
 * relaxable and no level reaches it: UTS #39 ties {@code Identifier_Status} to Unrestricted, and nothing ties
 * a relation over a set to a level that judges one name. The per-name rules are judged here; the relation is
 * judged where a scope is enumerated, and asks {@link #appliesSkeletonDistinctness()} first.
 *
 * <p><b>It judges by one {@link Unicode}</b> ({@link #unicode()}), the version every rule here answers from:
 * {@code IdentifierStatus.txt} for the restricted-character rule, {@code confusables.txt} for skeleton
 * distinctness, wherever a scope is judged under this policy, and Script_Extensions and that version's rules for
 * the level. It is {@link Unicode#runtime()}, the JDK's version, unless {@link #withUnicode} forces another;
 * {@link ProcessorPolicy#withUnicode} forces one for both policies.
 *
 * <p>Instances are immutable; {@link #permitting}, {@link #perSegment()}, {@link #withSkeletonDistinctness} and
 * {@link #withUnicode} return modified copies.
 */
public final class IdentifierPolicy {

    /**
     * One per-name rule a name failed: the rule as its {@link Diagnostic.Code} -- a character to change and a
     * script to relax want different fixes, and a code is what a consumer routes on -- and why, opening with
     * the name or the unit refused.
     */
    public record Violation(Diagnostic.Code code, String reason) {
    }

    private static final IdentifierPolicy NONE =
            new IdentifierPolicy(new ScriptRule(RestrictionLevel.UNRESTRICTED), false, false, Unicode.runtime());

    private final ScriptRule rule;
    private final boolean perSegment;
    private final boolean skeletonDistinctness;
    private final Unicode unicode;

    private IdentifierPolicy(ScriptRule rule, boolean perSegment, boolean skeletonDistinctness, Unicode unicode) {
        this.rule = rule;
        this.perSegment = perSegment;
        this.skeletonDistinctness = skeletonDistinctness;
        this.unicode = unicode;
    }

    /**
     * {@code level} over each whole name, with skeleton distinctness, under {@link Unicode#runtime()} -- §8.2's
     * defaults bar the level.
     */
    public static IdentifierPolicy of(RestrictionLevel level) {
        return new IdentifierPolicy(new ScriptRule(level), false, true, Unicode.runtime());
    }

    /** §8.2's recommended policy: Highly Restrictive over the whole name, all three mechanisms on. */
    public static IdentifierPolicy defaults() {
        return of(RestrictionLevel.HIGHLY_RESTRICTIVE);
    }

    /**
     * A policy that judges nothing: Unrestricted, and no skeleton distinctness. For a source whose names did
     * not come from document text, and for a read that holds no position at which a member is a name.
     */
    public static IdentifierPolicy none() {
        return NONE;
    }

    /**
     * This policy's level applied to each segment of a name rather than to the whole of it -- the relaxation
     * §8.2 says to reach for first. It admits {@code id_пользователя} and {@code alpha_α} while still refusing
     * {@code аdmin}, {@code pаssword} and {@code id_аdmin}, because a homograph has to sit <em>inside</em> a
     * word to read as that word. A name's segments are divided by {@code _} and by every character its profile
     * adds ({@link IdentifierProfile#adds}) that is not {@code XID_Continue} -- a {@code -} added to Continue, a
     * {@code $}, a medial {@code .}.
     */
    public IdentifierPolicy perSegment() {
        return new IdentifierPolicy(rule, true, skeletonDistinctness, unicode);
    }

    /**
     * This policy with one further script combination admitted in each unit, the same device §5.2 uses for
     * Latn+Jpan: {@code permitting(LATIN, CYRILLIC)} admits that mix without dropping a level.
     */
    public IdentifierPolicy permitting(UnicodeScript... scripts) {
        return new IdentifierPolicy(rule.permitting(scripts), perSegment, skeletonDistinctness, unicode);
    }

    /** This policy with skeleton distinctness -- mechanism 1, the look-alike rule over a scope -- on or off. */
    public IdentifierPolicy withSkeletonDistinctness(boolean on) {
        return new IdentifierPolicy(rule, perSegment, on, unicode);
    }

    /**
     * This policy judging by {@code unicode}: its UTS #39 tables, its Script_Extensions and its rules for the level,
     * as {@link Unicode#ofVersion} states. Every other property a name is judged by stays the running JDK's. A
     * {@link ProcessorPolicy} holds both policies at one version, which {@link ProcessorPolicy#withUnicode} sets.
     */
    public IdentifierPolicy withUnicode(Unicode unicode) {
        return new IdentifierPolicy(rule, perSegment, skeletonDistinctness, Objects.requireNonNull(unicode, "unicode"));
    }

    /** The Unicode version this policy judges by. */
    public Unicode unicode() {
        return unicode;
    }

    /** The UTS #39 §5.2 restriction level applied to each unit. */
    public RestrictionLevel level() {
        return rule.level();
    }

    /**
     * The script combinations admitted over and above {@link #level()}, in the order {@link #permitting} added
     * them -- empty for a policy that has taken no such relaxation.
     */
    public List<Set<UnicodeScript>> permittedScripts() {
        return rule.permittedScripts();
    }

    /** Whether the level applies to each segment of a name rather than to the whole of it. */
    public boolean isPerSegment() {
        return perSegment;
    }

    /** Whether no two names in one scope may share a UTS #39 skeleton. */
    public boolean appliesSkeletonDistinctness() {
        return skeletonDistinctness;
    }

    /**
     * Whether the restricted-character rule applies: everything but Unrestricted, which §8.2 says "drops the
     * profile too", taking {@code Identifier_Status} with it.
     */
    public boolean appliesIdentifierProfile() {
        return rule.appliesIdentifierProfile();
    }

    /**
     * §8.2's two per-name rules over {@code name} under {@code profile}: every rule it fails, the
     * restricted-character rule first, or an empty list.
     *
     * <p><b>Allocation-free when the name passes</b>, which is every name of an ordinary document: both rules
     * scan without materialising anything, and the empty list is a constant. A caller asks {@code isEmpty()}
     * before it iterates, and so pays for an iterator only on a refusal.
     */
    public List<Violation> judge(String name, IdentifierProfile profile) {
        Optional<io.ltr8.unicode.identifier.Violation> restricted = appliesIdentifierProfile()
                ? unicode.restrictedCharacter(name, profile) : Optional.empty();
        Optional<String> script = restrictedScript(name, profile);
        if (restricted.isEmpty()) {
            return script.isEmpty() ? List.of()
                    : List.of(new Violation(Diagnostic.Code.RESTRICTED_SCRIPT, script.get()));
        }
        Violation character = new Violation(Diagnostic.Code.RESTRICTED_CHARACTER,
                IdentifierDiagnostics.violation(name, restricted.get(), profile));
        return script.isEmpty() ? List.of(character)
                : List.of(character, new Violation(Diagnostic.Code.RESTRICTED_SCRIPT, script.get()));
    }

    /** The restriction level over {@code name}'s unit, or each unit: the first that fails, or empty. */
    private Optional<String> restrictedScript(String name, IdentifierProfile profile) {
        if (!rule.checksScripts() || name.isEmpty()) {
            return Optional.empty();
        }
        if (!perSegment) {
            return rule.checkUnit(unicode, name, 0, name.length(), false);
        }
        int start = 0;
        for (int i = 0; i <= name.length(); ) {
            int cp = i < name.length() ? name.codePointAt(i) : -1;
            if (cp != -1 && !separates(cp, profile)) {
                i += Character.charCount(cp);
                continue;
            }
            if (i > start) {
                Optional<String> failure = rule.checkUnit(unicode, name, start, i, true);
                if (failure.isPresent()) {
                    return failure;
                }
            }
            i += cp == -1 ? 1 : Character.charCount(cp);
            start = i;
        }
        return Optional.empty();
    }

    /**
     * Whether {@code cp} divides a name under {@code profile} into the segments a per-segment level judges one at a
     * time. Such a character is the profile's own punctuation, so a script change across it sits between words,
     * where a homograph cannot. A segment is §8.2's and no Unicode standard's, so the profile answers only which
     * characters it adds.
     */
    static boolean separates(int cp, IdentifierProfile profile) {
        return cp == '_' || (profile.adds(cp) && !Unicode.isXidContinue(cp));
    }

    /** Two policies are equal when they would judge every name and every scope alike. */
    @Override
    public boolean equals(Object o) {
        return o instanceof IdentifierPolicy other && rule.equals(other.rule) && perSegment == other.perSegment
                && skeletonDistinctness == other.skeletonDistinctness && unicode == other.unicode;
    }

    @Override
    public int hashCode() {
        return Objects.hash(rule, perSegment, skeletonDistinctness, unicode);
    }

    @Override
    public String toString() {
        return level() + (perSegment ? " per segment" : "")
                + (permittedScripts().isEmpty() ? "" : " permitting " + permittedScripts())
                + (skeletonDistinctness ? "" : " without skeleton distinctness") + ", " + unicode;
    }
}
