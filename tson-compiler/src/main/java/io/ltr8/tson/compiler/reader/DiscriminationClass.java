package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.atom.CompiledAtom;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.compiler.ast.TokenForm;
import io.ltr8.tson.compiler.ast.TokenValue;
import io.ltr8.tson.compiler.base.BaseTypeResolver;
import io.ltr8.tson.compiler.base.BaseValue;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.Sum;

import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.MapBody;
import io.ltr8.tson.schema.meta.RecordBody;

import io.ltr8.tson.schema.meta.TupleBody;
import io.ltr8.tson.schema.meta.TypeExpr;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.VoidType;

import io.ltr8.unicode.identifier.Normalization;

import java.util.Optional;
import java.util.function.Function;

/**
 * The granularity at which TSON text discriminates an untagged value: [TSON-DATA] §4's three scalar
 * base-type classes plus the two container delimiter forms. One class function serves both §5.4 consumers --
 * {@code ChoiceDisjointness} derives a choice's {@code disjoint} fact as "every variant classifies, and no
 * class repeats", and {@link ChoiceReader} recovers an untagged value to the variant of its own class -- so
 * "the choice is disjoint" and "the encoding can tell the variants apart" are one statement, never two
 * facts to hold apart.
 *
 * <p><b>Records and maps share {@link #BRACE} deliberately</b> (and arrays and tuples {@link #BRACKET}):
 * both are {@code {...}} on the wire and the empty {@code {}} is ambiguous between them, so calling them
 * distinct would promise a discrimination the encoding cannot deliver on every value.
 *
 * <p><b>A class is given only to a type whose every value lands in it in every encoding</b> ([TSON-SCHEMA]
 * §5.4), so a choice's untagged values are one set whichever encoding reads them. Two kinds straddle classes
 * and get none: an approximate atom whose {@code allow_nan} or {@code allow_infinity} is true (a NaN is a
 * number token in TSON text and a string in JSON; narrowing both to false restores {@link #NUMBER}), and a map
 * whose key type, at the end of its alias chain, is not a type a single scalar token denotes -- an atom
 * other than {@code value} and {@code void}, enums included -- since such a key has no single-token spelling
 * and JSON writes the map in pairs form, as an array.
 */
public enum DiscriminationClass {

    BOOLEAN, NUMBER, STRING, BRACE, BRACKET;

    /** The three §4 scalar classes -- what {@link #ofToken} can produce, and what untagged token recovery handles. */
    public boolean scalar() {
        return this != BRACE && this != BRACKET;
    }

    /**
     * The class of the named type's untagged wire values, or empty when it has none: an atom whose untagged
     * form §4's single pass cannot recover ({@code rational}/{@code complex}, whose typed forms straddle
     * classes; {@code value} and {@code void}; a mixed-class enum; an {@code unknown}), one of [TSON-SCHEMA]
     * §5.4's two straddling kinds (an approximate atom admitting NaN or an infinity, a map whose key type is not
     * a single-token scalar), a nested choice or extern, or a name the namespace does not resolve. An alias
     * chain is followed to its terminal entry first (§8.3 makes an alias and its target one type); a cycle,
     * having no terminal, has no class. An empty result makes
     * the enclosing choice non-disjoint and blocks untagged recovery -- the conservative side, the tag
     * stays required.
     */
    public static Optional<DiscriminationClass> of(CompiledAtoms atoms, String name,
            Function<String, ? extends Top> namespace) {
        // A chain is followed to the type at its end, and an unresolved name or a cycle reaches none -- so
        // neither has a class, which is what the empty result means to every caller.
        return AliasChain.terminalDefinition(name, namespace).flatMap(def -> classify(atoms, def, namespace));
    }

    /**
     * The class of what a type slot holds: a name's, as {@link #of(CompiledAtoms, String, Function)} gives it, or a
     * type written in place classified by its own body -- an array or a tuple bracket-class, a map brace-class where
     * its keys are scalar, a reference string-class, and a nested choice none.
     */
    public static Optional<DiscriminationClass> of(CompiledAtoms atoms, TypeExpr type,
            Function<String, ? extends Top> namespace) {
        return switch (type) {
            case TypeRef reference -> of(atoms, reference.name(), namespace);
            case TypeInline inline -> classify(atoms, inline.of(), namespace);
        };
    }

    private static Optional<DiscriminationClass> classify(CompiledAtoms atoms, Top def,
            Function<String, ? extends Top> namespace) {
        return switch (def) {
            case EnumBody members -> ofEnum(members);
            case RecordBody record when record.isParametric() -> Optional.empty(); // never named bare (§5.10)
            case RecordBody ignored -> Optional.of(BRACE);
            case MapBody m -> hasScalarKey(m, namespace) ? Optional.of(BRACE) : Optional.empty();
            case NamespaceBody ignored -> Optional.of(BRACE); // its keys are names
            case ArrayBody ignored -> Optional.of(BRACKET);
            case TupleBody ignored -> Optional.of(BRACKET);
            case ApplyBody ignored -> Optional.empty(); // an application stands only inside a parametric record
            case Atom atom -> ofAtom(atoms, atom);
            case Sum ignored -> Optional.empty(); // a choice or a scope, classified through what it admits
            case Alias ignored -> Optional.empty();
            // Classified at its landing, in the foreign namespace, by a caller holding the link (ExternHops).
            case io.ltr8.tson.schema.meta.Extern ignored -> Optional.empty();
            case ValueEntry ignored -> Optional.empty();
            case io.ltr8.tson.schema.meta.IncompleteEntry ignored -> Optional.empty(); // no type, refused at link
        };
    }

    /**
     * An atom family's class, where the family holds every untagged value of {@code atom} to one: a number-carried
     * family's is NUMBER and a string-carried one's STRING. A body no family declares, {@code void} among them, has
     * none.
     */
    private static Optional<DiscriminationClass> ofAtom(CompiledAtoms atoms, Atom atom) {
        return atoms.forRead(atom, Normalization.NONE)
                .filter(CompiledAtom::classStable)
                .flatMap(CompiledAtom::form)
                .map(form -> form == AtomFamily.Form.STRING ? STRING : NUMBER);
    }

    /**
     * [TSON-SCHEMA] §5.4's key test: whether the map's key type, at the end of its alias chain, is a type a
     * single scalar token denotes by its content -- an atom-family instance or an enum, {@code void} excepted.
     */
    private static boolean hasScalarKey(MapBody map, Function<String, ? extends Top> namespace) {
        return AliasChain.terminalDefinition(map.keyType().name(), namespace)
                .filter(key -> key instanceof Atom && !(key instanceof VoidType))
                .isPresent();
    }

    /**
     * An enum over an identifier family: its members are names, written as bare tokens, so its class is their
     * shared base-type class ({@code [true false]} is BOOLEAN); mixed -> empty.
     */
    private static Optional<DiscriminationClass> ofEnum(EnumBody enumBody) {
        DiscriminationClass common = null;
        for (String member : enumBody.members()) {
            DiscriminationClass memberClass =
                    ofToken(new TokenValue(member, TokenForm.UNQUOTED));
            if (common == null) {
                common = memberClass;
            } else if (common != memberClass) {
                return Optional.empty();
            }
        }
        return Optional.ofNullable(common);
    }

    /** The base-type class of {@code token}, which needs its §4 resolution and never its value. */
    static DiscriminationClass ofToken(TokenValue token) {
        return switch (BaseTypeResolver.resolve(token)) {
            case BaseValue.BooleanValue ignored -> BOOLEAN;
            case BaseValue.NumberValue ignored -> NUMBER;
            case BaseValue.StringValue ignored -> STRING;
            case BaseValue.VoidValue ignored -> throw new IllegalStateException("base resolution produced absence");
        };
    }
}
