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
package io.ltr8.unicode;

import io.ltr8.unicode.data.ConfusableTable;
import io.ltr8.unicode.data.RangeTable;
import io.ltr8.unicode.data.ScriptExtensionTable;
import io.ltr8.unicode.data.ScriptExtensionTables;
import io.ltr8.unicode.data.Uts39Tables;

import java.lang.Character.UnicodeScript;
import java.text.Normalizer;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * The way into this library, which is this class's methods, the values they return and the enums those take. A
 * static method needs no Unicode version; an instance is one, for what reads a version's tables.
 *
 * <p>An instance is the Unicode version three data files answer from: UTS #39's {@code IdentifierStatus.txt}
 * ({@link #isIdentifierAllowed}) and {@code confusables.txt} ({@link #skeleton}), and {@code ScriptExtensions.txt}
 * ({@link #scriptExtensions}). All three change between versions for characters that already existed, so this
 * library carries them for every {@link UnicodeVersion}, and a caller configures the version once, in this object,
 * and asks it whatever reads the three tables ({@link #confusable}, {@link #confusableScope}, {@link #firstCollision},
 * {@link #restrictedCharacter}, {@link #admits}, {@link #restrictionLevel}, {@link #scripts}).
 *
 * <p>{@link #runtime()} is the version of the running JDK's character data, and the one to use unless a caller has a
 * reason to pin one. {@link #ofVersion} forces a version, and <b>a forced version changes these three tables and the
 * rules a restriction level applies, and nothing else</b>: the rule a level applies is its version's, as the tables
 * are -- the writing systems UTS #39 §5.1 augments a script set with, and the Recommended scripts of UAX #31 Table 5
 * that Moderately Restrictive reads. Every property this library reads from the JDK -- General_Category, Script,
 * Bidi_Class, the identifier properties and normalization -- stays the JDK's whatever the version here.
 *
 * <p>The static methods are the properties and mappings of the running JDK's character data: the JDK's own, exact
 * where its own are not, and the properties it lacks, carried here; no version here changes them.
 *
 * <p>There is one instance per version, immutable and safe to share between threads.
 */
public final class Unicode {

    /** U+200C ZERO WIDTH NON-JOINER. */
    public static final int ZWNJ = 0x200C;

    /** U+200D ZERO WIDTH JOINER. */
    public static final int ZWJ = 0x200D;

    private static final AtomicReferenceArray<Unicode> INSTANCES =
            new AtomicReferenceArray<>(UnicodeVersion.values().length);

    private final UnicodeVersion version;
    private final RangeTable allowed;
    private final ConfusableTable confusables;
    private final ScriptExtensionTable scriptExtensions;
    private final ScriptResolution resolution;

    private Unicode(UnicodeVersion version) {
        this.version = version;
        this.allowed = Uts39Tables.allowed(version);
        this.confusables = Uts39Tables.confusables(version);
        this.scriptExtensions = ScriptExtensionTables.of(version);
        this.resolution = new ScriptResolution(version, scriptExtensions);
    }

    /**
     * The version of the running JDK's character data. The JDK states no Unicode version, and no one code point
     * proves it, since an update release may carry a character of a later version; so the first call compares the
     * JDK's General_Category at every code point with each carried version's, which costs a few milliseconds once.
     *
     * <p>A JDK that matches no carried version exactly -- one newer than every table, or one with a character
     * backported -- gets the newest version all of whose newly assigned code points it assigns, or the oldest if
     * there is none, and one warning through {@link System.Logger} naming the version used and saying how to force
     * another.
     */
    public static Unicode runtime() {
        return Detected.INSTANCE;
    }

    /** {@code version}'s tables, whatever the JDK's character data; always the same instance for a version. */
    public static Unicode ofVersion(UnicodeVersion version) {
        int index = version.ordinal();
        Unicode instance = INSTANCES.get(index);
        if (instance == null) {
            // A race builds a second instance over the same holder classes, which the JVM initialises once; the
            // first one stored is the one every caller gets.
            INSTANCES.compareAndSet(index, null, new Unicode(version));
            instance = INSTANCES.get(index);
        }
        return instance;
    }

    /**
     * {@code text} in Normalization Form C (UAX #15): {@code text} itself when it already is, which costs no
     * allocation for text with no character at or above U+0300.
     */
    public static String nfc(String text) {
        return Nfc.of(text);
    }

    /**
     * {@code toNFKC_Casefold(text)} (The Unicode Standard §3.13), the form UAX #31 §5 gives identifiers compared
     * without case.
     */
    public static String nfkcCasefold(String text) {
        return NfkcCasefold.apply(text);
    }

    /**
     * Whether {@code codePoint} is {@code XID_Start} (UAX #31). {@link Character#isUnicodeIdentifierStart} is
     * {@code ID_Start}, which admits characters whose NFKC form is no identifier.
     */
    public static boolean isXidStart(int codePoint) {
        return Xid.isStart(codePoint);
    }

    /**
     * Whether {@code codePoint} is {@code XID_Continue} (UAX #31), U+200C and U+200D included. They are members of
     * the property from Unicode 15.1 and are answered as members on a JDK of Unicode 15.0 too, the one answer here
     * that is not the JDK's version's, so that a joiner is judged alike on every Java. Whether a profile admits them
     * is that profile's decision ({@link #joinerPermitted}).
     * {@link Character#isUnicodeIdentifierPart} is not this property: it adds every format character and control.
     */
    public static boolean isXidContinue(int codePoint) {
        return Xid.isContinue(codePoint);
    }

    /** Whether {@code codePoint} is {@code ID_Start} (UAX #31), as {@link Character#isUnicodeIdentifierStart} has it. */
    public static boolean isIdStart(int codePoint) {
        return Xid.isIdStart(codePoint);
    }

    /**
     * Whether {@code codePoint} is {@code ID_Continue} (UAX #31): {@link Character#isUnicodeIdentifierPart} less
     * the format characters and controls it adds, U+200C and U+200D kept, on every JDK as {@link #isXidContinue}
     * states.
     */
    public static boolean isIdContinue(int codePoint) {
        return Xid.isIdContinue(codePoint);
    }

    /**
     * Whether {@code codePoint} is {@code Default_Ignorable_Code_Point} ({@code DerivedCoreProperties.txt}): a
     * character rendered as nothing where it is not supported -- a soft hyphen, a joiner, a bidi control, a
     * variation selector -- so that text holding one can read as the text without it. {@link java.lang.Character}
     * has no such property; {@link Character#isIdentifierIgnorable} is another set, which holds the controls and
     * every {@code Cf} and lacks the variation selectors and the Hangul fillers.
     */
    public static boolean isDefaultIgnorable(int codePoint) {
        return NfkcCasefold.isDefaultIgnorable(codePoint);
    }

    /**
     * Whether {@code codePoint} is {@code White_Space} ({@code PropList.txt}), the twenty-five characters Unicode
     * counts as space, the no-break spaces among them. {@link Character#isWhitespace} is not this property: it
     * leaves out U+0085 and the no-break spaces U+00A0, U+2007 and U+202F, and adds the four separators
     * U+001C..001F. The JDK answers the property only in a regular expression, {@code \p{IsWhite_Space}}.
     */
    public static boolean isWhitespace(int codePoint) {
        return (codePoint >= 0x0009 && codePoint <= 0x000D) || codePoint == 0x0020 || codePoint == 0x0085
                || codePoint == 0x00A0 || codePoint == 0x1680 || (codePoint >= 0x2000 && codePoint <= 0x200A)
                || codePoint == 0x2028 || codePoint == 0x2029 || codePoint == 0x202F || codePoint == 0x205F
                || codePoint == 0x3000;
    }

    /**
     * Whether {@code codePoint} is {@code Pattern_White_Space} ({@code PropList.txt}), the eleven characters a
     * syntax following UAX #31 R3 reads as space between tokens: U+0009..000D, U+0020, U+0085, U+200E LEFT-TO-RIGHT
     * MARK, U+200F RIGHT-TO-LEFT MARK, U+2028 and U+2029. Unicode's stability policy makes the set immutable, so
     * every version answers alike. The JDK has no such property.
     */
    public static boolean isPatternWhitespace(int codePoint) {
        return switch (codePoint) {
            case 0x0009, 0x000A, 0x000B, 0x000C, 0x000D, 0x0020, 0x0085, 0x200E, 0x200F, 0x2028, 0x2029 -> true;
            default -> false;
        };
    }

    /**
     * {@code codePoint}'s Joining_Type ({@code ArabicShaping.txt}): how it joins its neighbours in a cursive script,
     * which a rule about a joiner's context reads. A code point the file does not list is {@code TRANSPARENT} where
     * it is a nonspacing mark, an enclosing mark or a format character, and {@code NON_JOINING} otherwise, as is an
     * {@code int} that is no code point. The JDK has no such property.
     */
    public static JoiningType joiningType(int codePoint) {
        return JoiningControls.joiningType(codePoint);
    }

    /**
     * Whether {@code codePoint} is a virama, {@code Canonical_Combining_Class=9}: the sign that joins the consonants
     * of an Indic conjunct, after which a joiner shapes text. The JDK does not answer a combining class.
     */
    public static boolean isVirama(int codePoint) {
        return JoiningControls.isVirama(codePoint);
    }

    /**
     * Whether the ZWNJ or ZWJ at {@code index} in {@code text} stands in one of the three contexts UTS #39
     * §3.1.1.1 permits it in: where it has a shaping effect -- ZWNJ breaking a cursive connection, either joiner in
     * an Indic conjunct -- rather than being invisible. Each context must lie in one script, Common and Inherited
     * aside. {@code index} is a {@code String} index, and a code point there other than a joiner is not permitted.
     * {@code text} must be in NFC, which this does not check: on other text the answer is unspecified, and it is
     * never an exception.
     *
     * @throws IndexOutOfBoundsException if {@code index} is not an index of {@code text}
     */
    public static boolean joinerPermitted(String text, int index) {
        Objects.checkIndex(index, text.length());
        return JoiningControls.permitted(text, index);
    }

    /**
     * A builder of an {@link IdentifierProfile}, which starts as UAX #31's default identifier in NFC. Static, since
     * a profile reads the JDK's identifier properties and holds no version.
     */
    public static IdentifierProfile.Builder identifierProfile() {
        return new IdentifierProfile.Builder();
    }

    /** IDNA2008's mechanisms over a label of a domain name. Static, since they read the JDK's properties alone. */
    public static Idna idna() {
        return Idna.INSTANCE;
    }

    /** The version this answers from. */
    public UnicodeVersion version() {
        return version;
    }

    /**
     * Whether {@code codePoint} is {@code Identifier_Status=Allowed} (UTS #39 §3.1), the General Security Profile:
     * {@code XID_Continue} less the characters UTS #39 calls Obsolete, Technical, Limited_Use and Exclusion. It is
     * per character, with no cross-script judgement, so it refuses no ordinary mixed-script name. ZWNJ and ZWJ are
     * Restricted; {@link #joinerPermitted} admits them where they shape text. An {@code int} that is no code point
     * is not Allowed.
     */
    public boolean isIdentifierAllowed(int codePoint) {
        return allowed.contains(codePoint);
    }

    /**
     * {@code skeleton(text)} (UTS #39 §4): {@code text} in NFD, each code point replaced by its mapping, and NFD
     * again. Two strings are confusable exactly when their skeletons are equal; the value itself means nothing and
     * is not for display. It is a relation, so it says nothing about one string alone: {@link ConfusableScope}
     * applies it to a set. It folds no case, {@code PayPal} and {@code paypal} having different skeletons: names
     * compared without regard to case are folded first ({@link Normalization#NFKC_CASEFOLD}).
     */
    public String skeleton(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        // Scanned before it is built, because most names map nothing and the ones that do are the minority
        // this exists for. A name with no confusable character is its own decomposition, and NFD is
        // idempotent, so returning it is the same answer without a builder, a second normalisation or the
        // stream and capturing lambda a forEach over codePoints() costs. A caller judging every name of every
        // record it reads pays this per name, which is where that adds up.
        int first = -1;
        for (int i = 0; i < decomposed.length(); ) {
            int cp = decomposed.codePointAt(i);
            if (confusables.mapping(cp) != null) {
                first = i;
                break;
            }
            i += Character.charCount(cp);
        }
        if (first < 0) {
            return decomposed;
        }
        StringBuilder mapped = new StringBuilder(decomposed.length() + 8);
        mapped.append(decomposed, 0, first);
        for (int i = first; i < decomposed.length(); ) {
            int cp = decomposed.codePointAt(i);
            String replacement = confusables.mapping(cp);
            if (replacement == null) {
                mapped.appendCodePoint(cp);
            } else {
                mapped.append(replacement);
            }
            i += Character.charCount(cp);
        }
        return Normalizer.normalize(mapped, Normalizer.Form.NFD);
    }

    /**
     * Whether {@code first} and {@code second} read alike under this version's {@code confusables.txt}: their
     * skeletons are equal and the strings differ. UTS #39 \u00A74's definition, taken literally, makes every string
     * confusable with itself; here a string is not, as {@link ConfusableScope} treats a repeat as a duplicate and
     * not a collision.
     */
    public boolean confusable(String first, String second) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        return !first.equals(second) && skeleton(first).equals(skeleton(second));
    }

    /** An empty scope of names, judged by this version's skeletons as each is added. */
    public ConfusableScope confusableScope() {
        return new ConfusableScope(this);
    }

    /**
     * A pair of names in {@code names} that share a skeleton, or empty when every name is distinguishable -- the
     * earlier name first, and a name equal to an earlier one colliding with nothing, as
     * {@link ConfusableScope#add}.
     */
    public Optional<ConfusableScope.Collision> firstCollision(Collection<String> names) {
        return ConfusableScope.firstCollision(names, this);
    }

    /**
     * The restricted-character rule over a name {@code profile} admits: the first character that is not
     * {@code Identifier_Status=Allowed} in this version and that the profile did not add itself, as a
     * {@code RESTRICTED_CHARACTER} violation, or empty. ZWNJ and ZWJ are passed over, their admission being
     * {@link IdentifierProfile#violation}'s.
     */
    public Optional<Violation> restrictedCharacter(String text, IdentifierProfile profile) {
        return profile.restrictedCharacter(text, this);
    }

    /**
     * {@code codePoint}'s Script_Extensions (UAX #24), immutable: the set this version's {@code ScriptExtensions.txt}
     * lists for it, or else the one-element set of its Script value, {@link UnicodeScript#of(int)} -- {@code COMMON},
     * {@code INHERITED} and {@code UNKNOWN} included. Script is the JDK's; only the listed exceptions are this
     * version's. A script the running JDK's {@link UnicodeScript} has no constant for, as a version newer than the
     * JDK's names, is left out of a listed set, and a set it leaves empty answers as an unlisted code point. Any
     * {@code int} may be passed: one that is no code point has the empty set. Allocates nothing.
     */
    public Set<UnicodeScript> scriptExtensions(int codePoint) {
        return scriptExtensions.scriptExtensions(codePoint);
    }

    /**
     * Whether the whole of {@code text} meets {@code level}'s script conditions, as {@link #admits(RestrictionLevel,
     * String, int, int, List)} judges them with no combination admitted beside the level's own.
     */
    public boolean admits(RestrictionLevel level, String text) {
        return admits(level, text, 0, text.length(), List.of());
    }

    /**
     * Whether the whole of {@code text} meets {@code level}'s script conditions or is covered by one of
     * {@code alsoAdmitted}, as {@link #admits(RestrictionLevel, String, int, int, List)} judges them.
     */
    public boolean admits(RestrictionLevel level, String text, List<Set<UnicodeScript>> alsoAdmitted) {
        return admits(level, text, 0, text.length(), alsoAdmitted);
    }

    /**
     * Whether {@code text[from, to)} meets {@code level}'s script conditions (UTS #39 \u00A75.2), or is covered by one of
     * {@code alsoAdmitted}: a combination of scripts a caller admits beside the level's own, as §5.2 itself admits
     * Latn+Jpan. The scripts are §5.1's: each character's Script_Extensions in this version, augmented with the
     * writing systems of this version's UTS #39 (Jpan, Kore, Hanb, and Hntl from 18.0), a Common or Inherited
     * character standing for every script. Single Script asks that the sets meet; Highly Restrictive that the
     * characters without Latin share Jpan, Hanb or Kore; Moderately Restrictive, that they share one Recommended
     * script of this version's UAX #31 Table 5 other than Cyrillic and Greek. A combination covers the text when it
     * meets every character's set. A level that restricts no scripts admits everything, and {@code ASCII_ONLY}
     * admits ASCII alone, whatever is listed.
     *
     * <p><b>It judges the script conditions alone.</b> \u00A75.2 also asks, at every level below
     * {@link RestrictionLevel#UNRESTRICTED}, that each character be {@code Identifier_Status=Allowed}, which this
     * does not check: {@code admits(SINGLE_SCRIPT, "abc\u01C0")} is true though U+01C0 is not Allowed. That condition
     * is {@link #restrictedCharacter(String, IdentifierProfile)}, which counts a profile's own additions as allowed,
     * and {@link RestrictionLevel#restrictsCharacters()} says whether a level applies it.
     * {@link #admits(RestrictionLevel, String, IdentifierProfile)} judges both.
     *
     * <p>Allocates nothing when the text passes, at every level.
     *
     * @throws IndexOutOfBoundsException if {@code [from, to)} is not a range of {@code text}
     */
    public boolean admits(RestrictionLevel level, String text, int from, int to,
                          List<Set<UnicodeScript>> alsoAdmitted) {
        Objects.requireNonNull(level, "level");
        Objects.checkFromToIndex(from, to, text.length());
        for (int i = 0; i < alsoAdmitted.size(); i++) {
            Objects.requireNonNull(alsoAdmitted.get(i), "alsoAdmitted holds null");
        }
        return resolution.admits(level, text, from, to, alsoAdmitted);
    }

    /**
     * Whether the whole of {@code text} meets {@code level} entire (UTS #39 \u00A75.2): its script conditions, as
     * {@link #admits(RestrictionLevel, String)} judges them, and, at every level below
     * {@link RestrictionLevel#UNRESTRICTED}, no {@link #restrictedCharacter(String, IdentifierProfile) restricted
     * character}, {@code profile}'s own additions counting as allowed. It does not ask that {@code text} be an
     * identifier of {@code profile}, which is {@link IdentifierProfile#violation}'s.
     *
     * <p>Allocates nothing.
     */
    public boolean admits(RestrictionLevel level, String text, IdentifierProfile profile) {
        Objects.requireNonNull(profile, "profile");
        return admits(level, text) && !(level.restrictsCharacters() && profile.restrictedIndex(text, this) >= 0);
    }

    /**
     * The tightest level whose script conditions the whole of {@code text} meets, as
     * {@link #restrictionLevel(String, int, int)} finds it.
     */
    public RestrictionLevel restrictionLevel(String text) {
        return restrictionLevel(text, 0, text.length());
    }

    /**
     * The tightest level whose script conditions {@code text[from, to)} meets, in one scan: the first level, in
     * {@link RestrictionLevel}'s order, at which {@link #admits(RestrictionLevel, String, int, int, List) admits}
     * with nothing also admitted is true, so a level admits the text exactly when it is this one or looser. Empty
     * text, and text all ASCII, is {@code ASCII_ONLY}.
     *
     * <p>The answer is {@code ASCII_ONLY} to {@code MINIMALLY_RESTRICTIVE}, and never {@code UNRESTRICTED}: \u00A75.2's
     * levels 5 and 6 restrict no scripts, and differ only in level 6 dropping the {@code Identifier_Status}
     * condition, which this judges no more than {@code admits} does ({@link #restrictedCharacter});
     * {@link #restrictionLevel(String, IdentifierProfile)} judges it.
     *
     * <p>Allocates nothing.
     *
     * @throws IndexOutOfBoundsException if {@code [from, to)} is not a range of {@code text}
     */
    public RestrictionLevel restrictionLevel(String text, int from, int to) {
        Objects.checkFromToIndex(from, to, text.length());
        return resolution.level(text, from, to);
    }

    /**
     * The tightest level the whole of {@code text} meets entire, so that
     * {@link #admits(RestrictionLevel, String, IdentifierProfile)} is true of a level exactly when it is this one or
     * looser: {@code UNRESTRICTED} for text holding a {@link #restrictedCharacter(String, IdentifierProfile)
     * restricted character}, and {@link #restrictionLevel(String)} otherwise.
     *
     * <p>Allocates nothing.
     */
    public RestrictionLevel restrictionLevel(String text, IdentifierProfile profile) {
        return profile.restrictedIndex(text, this) >= 0 ? RestrictionLevel.UNRESTRICTED : restrictionLevel(text);
    }

    /** The scripts the whole of {@code text} is written in, as {@link #scripts(String, int, int)} names them. */
    public Set<UnicodeScript> scripts(String text) {
        return scripts(text, 0, text.length());
    }

    /**
     * The scripts {@code text[from, to)} is written in, for a refusal to name: the union of each character's
     * Script_Extensions in this version, leaving out a character that is Common or Inherited, which stands for every
     * script. Immutable.
     *
     * @throws IndexOutOfBoundsException if {@code [from, to)} is not a range of {@code text}
     */
    public Set<UnicodeScript> scripts(String text, int from, int to) {
        Objects.checkFromToIndex(from, to, text.length());
        return resolution.scripts(text, from, to);
    }

    /** {@code "Unicode 16.0"}. */
    @Override
    public String toString() {
        return "Unicode " + version;
    }

    /** The runtime instance, detected on first use: class initialisation runs the detection once and safely. */
    private static final class Detected {

        static final Unicode INSTANCE = ofVersion(VersionDetection.detect(Character::getType,
                message -> System.getLogger(Unicode.class.getName()).log(System.Logger.Level.WARNING, message)));
    }
}
