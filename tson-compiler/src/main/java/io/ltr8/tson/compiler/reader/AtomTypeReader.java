package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.ast.TokenValue;
import io.ltr8.tson.compiler.atom.RawTokenParser;
import io.ltr8.tson.compiler.stream.EventSkip;
import io.ltr8.tson.compiler.stream.TokenEvent;
import io.ltr8.tson.compiler.stream.TsonEvent;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.encoding.atom.AtomReads;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomRefusal;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.KernelAtoms;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.resolved.SlotType;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.unicode.identifier.IdentifierProfile;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;

/**
 * A position typed by an atom, read through the {@link RuntimeAtom} the position's type is ({@link #atomOf}). Tree
 * mode reads the atom's natural value; a bound position reads what its target
 * declares, bound once when the reader is built ({@link #boundTo}).
 *
 * <p>Every atom-family {@link ValueReaderFactory} lives here too, as a {@code static final} constant -- see {@link
 * ValueReaderFactoryRegistry} for where they are registered. None resolves a child through {@code context}: an atom
 * has none.
 */
final class AtomTypeReader<T> implements TsonTypeReader<T>, UseSite.Renamed {

    /**
     * <b>One factory for every atom family</b>, because which atom a body is the vocabulary's constructors decide, and
     * there is no second opinion to have about it. {@link ValueReaderFactoryRegistry} registers it under each
     * constructor name, and a name that reaches here with a body no constructor builds is a fault rather than an
     * author error.
     */
    static final ValueReaderFactory ATOM = (name, definition, context) -> new AtomTypeReader<>(
            context.authoredName(name, definition), atomOf(name, definition, context.linked()), null,
            context.locationOf(name),
            namesProfile(definition),
            definition instanceof RefBody kind && kind.namesTypes() ? kind.of().name() : null,
            definition instanceof RefBody reference && !reference.namesTypes() ? reference.of().name() : null,
            KernelAtoms.inSchemaDocument(definition).orElse(null), null, false, false, false);

    /**
     * {@link AtomReads#atomOf}, asked once, when the reader is built.
     *
     * @throws IllegalStateException where no constructor of the vocabulary builds the definition, or its constructor
     *         refuses it as incoherent
     */
    static RuntimeAtom<?, ?> atomOf(String name, Top definition, TsonSchema linked) {
        return AtomReads.atomOf(name, definition, linked).orElseThrow(() ->
                new IllegalStateException("'" + name + "' reached a reader as an atom no constructor of the "
                        + "vocabulary builds: " + definition));
    }

    /**
     * {@code void_type}: not a scalar at all -- its contract admits only the void sentinel {@code _}, never a
     * token -- so it reads through no atom, by {@link VoidReader}. Keyed on the constructor, so the
     * kernel's {@code void} and core's sibling read alike.
     */
    static final ValueReaderFactory VOID = (name, definition, context) ->
            new VoidReader(context.locationOf(name));

    /**
     * The schema entry's own declared name -- the <em>declaration's</em>, not the built-in it refines, so a
     * {@code TYPE_MISMATCH} against {@code my_percentage => !integer ^ { min: 0  max: 100 }} names {@code
     * my_percentage}, which is what its author wrote and can act on. An atom carries no name (one constructor
     * builds {@code int8}..{@code int256} and every refinement of them), so it comes from the entry, which every
     * {@link ValueReaderFactory} is handed anyway.
     *
     * <p>Where it is {@code null} the family's own sentence stands alone, and the position the diagnostic carries
     * says where.
     *
     * <p><b>It is not what a constraint violation reports as {@code expected}.</b> Naming the type there
     * says strictly less than the message already does -- a consumer wanting the bound has to recover it by
     * regexing the sentence, which is the one thing {@link Diagnostic}'s structured half exists to avoid.
     * The atom knows the facet it just violated and carries it on the exception; see {@link
     * io.ltr8.tson.schema.atom.AtomTypeException} for the vocabulary. The name still leads the
     * <em>message</em>, which is where the author needs to see it.
     */
    private final String name;

    private final SchemaLocation schemaLocation;

    /** The atom of the position, whose natural value a read with no target produces. */
    private final RuntimeAtom<?, ?> atom;

    /** The read of {@link #atom} as the target a bound position declares, {@code (CharSequence)Object}, or null. */
    private final MethodHandle bound;

    /** Whether {@link #bound} reads a class other than the atom's natural type, which compares as the atom does not. */
    private final boolean another;

    /**
     * Whether a read hands back the value beside its identity ({@link ValueIdentity.Identified}): a position judging
     * identity that binds {@link #another} class, whose value cannot say what the schema's type compares it as.
     */
    private final boolean identifies;

    /**
     * The profile of an identifier family, whose values are names ([TSON-DATA] §8.2), or {@code null} for every
     * other atom. A name the identifier policy refuses is reported and read as nothing, as a refused field name
     * is never looked up.
     */
    private final IdentifierProfile names;

    /**
     * The {@code of} of a reference that names types, a constructor ({@code meta.ref<record>}'s {@code record}), or {@code
     * null} for every other atom.
     */
    private final String kindOf;

    /** The {@code of} of a reference that names values, a type ({@code meta.ref<method>}'s {@code method}), or null. */
    private final String refOf;

    /**
     * What a kind or a reference reads in a schema document's value ({@link KernelAtoms#inSchemaDocument}), or {@code
     * null} for every other atom: the name's grammar alone, the name recorded for the link to judge.
     */
    private final RuntimeAtom<?, ?> inSchemaDocument;

    /** {@link #inSchemaDocument}'s read as the bound target, or null where the position is not bound. */
    private final MethodHandle inSchemaBound;

    /**
     * Whether this reads the token rather than its text: a {@link Token}, which records the spelling §8's resolved form
     * carries, and is the text encoding's own, no atom of the vocabulary.
     */
    private final boolean token;

    /** {@code body}'s profile when it is an identifier family -- its constructor IS-A {@code identifier_type}. */
    private static IdentifierProfile namesProfile(Top body) {
        return body instanceof IdentifierType identifier ? identifier.profile() : null;
    }

    /** Whether this reads a type's name -- a position a {@code TypeRef} target holds by name. */
    boolean readsAKind() {
        return kindOf != null;
    }

    /** Whether this reads a value's qualified name, into a {@code ValueRef}. */
    boolean readsARef() {
        return refOf != null;
    }

    /** The type a reference's values are of, for a message: {@code method}. */
    String refOf() {
        return refOf;
    }

    /** The atom of the position, which a value read here is compared by; null for a token. */
    RuntimeAtom<?, ?> atom() {
        return atom;
    }

    /**
     * The atom {@code reader} reads through, past a subsumption guard, a tree's node, a bridge and a box, or null where
     * it reads none -- a structure or a token.
     */
    static RuntimeAtom<?, ?> atomAt(TsonTypeReader<?> reader) {
        return switch (RecordAbstractReader.unwrapped(reader)) {
            case AtomTypeReader<?> atom -> atom.atom;
            case AtomTreeReader node -> atomAt(node.delegate());
            case ElementBridging.Bridged bridged -> atomAt(bridged.wire());
            case AnnotationBoxing.Boxed boxed -> atomAt(boxed.wire());
            case null, default -> null;
        };
    }

    /**
     * The declared type of the slot this reads, for the name read there to be recorded with
     * ({@link io.ltr8.tson.compiler.TsonReadContext#heldByName}): a kind's {@code of} or a reference's {@code T},
     * named as the author wrote it where they did.
     */
    SlotType slotType() {
        if (kindOf != null) {
            return SlotType.typeName(kindOf, name);
        }
        if (refOf != null) {
            return SlotType.valueName(refOf, name);
        }
        throw new IllegalStateException("'" + name + "' reads neither a kind nor a reference, so no name is held "
                + "there");
    }

    /** A reader of the token itself, as written, at a slot whose bound component is a {@link Token}. */
    static AtomTypeReader<Token> token(String name, SchemaLocation schemaLocation) {
        return new AtomTypeReader<>(name, null, null, schemaLocation, null, null, null, null, null, true, false,
                false);
    }

    /**
     * {@inheritDoc} <p>Shares the atom and the location; only the name differs. Built once when a composite reader
     * wires an aliased child, never on a read -- see {@link UseSite}.
     */
    @Override
    public TsonTypeReader<?> renamed(String displayName) {
        return new AtomTypeReader<>(displayName, atom, bound, schemaLocation, names, kindOf, refOf,
                inSchemaDocument, inSchemaBound, token, another, identifies);
    }

    /**
     * {@code reader} as a position that judges identity reads it ([TSON-SCHEMA] §7.5, [TSON-DATA] §2.6): an atom bound
     * to another class than its natural type hands back each value beside the identity the atom's natural read of the
     * same text has, a bridge or a box beside what it was made of, and a reader that chooses a type by the tag beside
     * what it chose, so the schema's type, not the bound class or a tag's spelling, says which two values are one.
     * Every other reader is returned as it is, and its values compare as {@link ValueIdentity#of} says.
     */
    static TsonTypeReader<?> identifying(TsonTypeReader<?> reader) {
        return switch (reader) {
            case VariantSchemaReader guard -> guard.identifying();
            case NamedDispatchReader choice -> choice.identifying();
            case RecordTagDispatchReader dispatch -> dispatch.identifying();
            case ElementBridging.Bridged bridged -> new ElementBridging.Bridged(identifying(bridged.wire()),
                    bridged.target(), true);
            case AnnotationBoxing.Boxed boxed -> new AnnotationBoxing.Boxed(identifying(boxed.wire()), boxed.box(),
                    boxed.annotationTypes(), true);
            case AtomTypeReader<?> atom when atom.another -> new AtomTypeReader<>(atom.name, atom.atom, atom.bound,
                    atom.schemaLocation, atom.names, atom.kindOf, atom.refOf, atom.inSchemaDocument,
                    atom.inSchemaBound, false, true, true);
            default -> reader;
        };
    }

    /**
     * Whether this reads the token rather than its text. Such a position is already specialised, by {@code
     * tokenAware}, and binding a target over it would hand it the decoded text and lose the form that was the point
     * of claiming it.
     */
    boolean readsTheTokenItself() {
        return token;
    }

    /**
     * This position reading into {@code wire}, bound once, here, so a read carries no target and the disagreement is a
     * compile-time one.
     *
     * <p><b>The name is kept.</b> Binding a target changes what the position produces and not what the author wrote,
     * so a diagnostic still names the declaration it came from -- {@code meta.type_name}, not the field that happens
     * to hold one.
     *
     * @throws AtomBindException where the atom reads nothing that reaches {@code wire} without loss
     */
    TsonTypeReader<?> boundTo(Class<?> wire) throws AtomBindException {
        if (token) {
            if (wire.isAssignableFrom(Token.class)) {
                return this;
            }
            throw new AtomBindException("a token is read as a " + Token.class.getName() + ", which "
                    + wire.getName() + " cannot hold");
        }
        MethodHandle read = AtomReads.bound(atom, wire);
        MethodHandle schemaNames = null;
        if (inSchemaDocument != null) {
            try {
                schemaNames = AtomReads.bound(inSchemaDocument, wire);
            } catch (AtomBindException judgedInstead) {
                // A target the grammar alone cannot fill reads a schema document's name as a data document's is read.
            }
        }
        boolean another = !MethodType.methodType(wire).wrap().returnType()
                .isAssignableFrom(MethodType.methodType(atom.naturalType()).wrap().returnType());
        return new AtomTypeReader<>(name, atom, read, schemaLocation, names, kindOf, refOf,
                schemaNames == null ? null : inSchemaDocument, schemaNames, false, another, false);
    }

    private AtomTypeReader(String name, RuntimeAtom<?, ?> atom, MethodHandle bound,
                           SchemaLocation schemaLocation, IdentifierProfile names, String kindOf, String refOf,
                           RuntimeAtom<?, ?> inSchemaDocument, MethodHandle inSchemaBound, boolean token,
                           boolean another, boolean identifies) {
        this.name = name;
        this.atom = atom;
        this.bound = bound;
        this.another = another;
        this.identifies = identifies;
        this.schemaLocation = schemaLocation;
        this.names = names;
        this.kindOf = kindOf;
        this.refOf = refOf;
        this.inSchemaDocument = inSchemaDocument;
        this.inSchemaBound = inSchemaBound;
        this.token = token;
    }

    @Override
    @SuppressWarnings("unchecked") // what the atom, or its read bound to the target, produces is this reader's T
    public T read(TsonReadContext ctx) {
        ctx = ctx.underDeclaration(schemaLocation);
        EventSkip.annotationsAndTypeRef(ctx);
        TsonEvent e = ctx.peek();
        if (!(e instanceof TokenEvent event)) {
            String expected = name == null ? "a token" : "a token for " + name;
            ctx.report(Diagnostic.Code.TYPE_MISMATCH, "expected " + (name == null ? "a token" : "a token for '"
                    + name + "'") + ", found " + TypeTagCheck.describe(e), expected, TypeTagCheck.describe(e));
            EventSkip.coreValue(ctx);
            return null;
        }
        ctx.next();
        String text = event.text();
        if (token) {
            return (T) RawTokenParser.INSTANCE.read(new TokenValue(text, event.form()));
        }
        try {
            if (inSchemaDocument != null && ctx.readsSchemaNames()) {
                // A name in a schema document resolves in the schema being resolved: its grammar is read here, and it
                // is recorded for that schema's link to judge.
                Object value = decode(inSchemaDocument, inSchemaBound, text);
                switch (value) {
                    case io.ltr8.tson.schema.meta.TypeRef reference -> ctx.heldByName(reference, slotType(), null);
                    // A value's reference is the cell the link delivers what its name reaches into.
                    case ValueRef<?> cell -> ctx.heldByName(io.ltr8.tson.schema.meta.TypeRef.of(cell.name()),
                            slotType(), cell);
                    default -> ctx.heldByName(io.ltr8.tson.schema.meta.TypeRef.of(text), slotType(), null);
                }
                return (T) value;
            }
            Object value = decode(atom, bound, text);
            // Hygiene judges the name the value is, in its type's normalization form, not the spelling.
            if (names != null && ctx.refusesName(switch (value) {
                case io.ltr8.tson.schema.meta.TypeRef reference -> reference.name();
                case ValueRef<?> reference -> reference.name();
                case String named -> named;
                default -> text;
            }, names)) {
                return null;
            }
            // The one second read: the atom's own value, which the bound one cannot stand in for.
            return identifies ? (T) new ValueIdentity.Identified(value, atom.identity(atom.read(text))) : (T) value;
        } catch (UnsupportedOperationException gap) {
            // A value this library cannot judge yet, such as a value named through a FIXED field.
            ctx.report(Diagnostic.Code.NOT_IMPLEMENTED, gap.getMessage(), "a value this library can judge", text);
            return null;
        } catch (LimitExceededException limit) {
            // The atom's library refused the text for its length, which the atom cannot place.
            throw limit.at(event.position());
        } catch (AtomTypeException ex) {
            // The entry's own name leads the sentence -- see `name` above -- and AtomRefusal decides the
            // code: §8.1 files a contract rejection apart from a range violation, and this reader is not a
            // second opinion about which is which.
            AtomRefusal refusal = AtomRefusal.of(ex, text, Object.class);
            refusal = name == null ? refusal : refusal.named(name);
            ctx.report(refusal.code(), refusal.message(), refusal.expected(), refusal.actual());
            return null;
        }
    }

    private static Object decode(RuntimeAtom<?, ?> atom, MethodHandle bound, String text) {
        return bound == null ? atom.read(text) : AtomReads.read(bound, text);
    }
}
