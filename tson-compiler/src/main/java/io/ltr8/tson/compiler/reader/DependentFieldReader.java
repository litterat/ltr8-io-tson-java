package io.ltr8.tson.compiler.reader;

import io.ltr8.bind.annotation.Annotated;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.ReferenceGrammar;
import io.ltr8.tson.base.diagnostics.RecordDiagnostics;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.compiler.resolver.AliasChain;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.ParametricEntry;
import io.ltr8.tson.schema.meta.TypeExpr;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.tree.TsonAtom;

import java.util.function.Function;

/**
 * A dependent field's reader, {@code v?: kind!} ([TSON-SCHEMA] §5.2): the value is read against the type its sibling's
 * value names in the same record instance. This is {@link DeclaredReader}'s dispatch by tag, the tag taken from the
 * sibling instead of from a {@code !} before the value, and it builds nothing of its own: the named type's reader, in
 * the mode the schema compiled in, builds the value.
 *
 * <p><b>Read through its record, never on its own.</b> The record reader ({@link RecordAbstractReader}) knows which
 * sibling value this instance holds -- written, defaulted or pinned -- and hands it to {@link #readAgainst}; {@link
 * #read} is reached only where no record stands around the field, which is an invariant broken.
 *
 * <p><b>The sibling's value is a type a value can be read against</b>, or the value is not read. A name is read
 * through its entry's reader, and a type written in place ({@code { of: !meta.ref { of: method } }}) through its own;
 * a dependent type names a field and no type, no position names a parametric record bare and reading never starts a
 * materialisation, and an application names no entry. Each is refused naming the sibling,
 * since that is the value the author has to change; the dependent value is skipped unjudged. The rule is {@link
 * #typeNamed}, which a value's qualified name going on through a dependent field is judged by too ({@code
 * ValuesByName}).
 *
 * <p><b>In a schema document the value is held as written</b>, whatever its form -- a token, a record, a list, a map,
 * an annotated or tagged value -- as the schemaless tree it is ({@link SchemalessTreeReader#preserving()}), and so it
 * is wherever names resolve in the document being read ({@link TsonReadContext#readsSchemaNames()}), a resolved form
 * read as data among them. The type its sibling names is one of that document's namespace, which the readers of the
 * layer governing it do not hold, so a schema's value is judged when the schema links, against that type, as a
 * default or pin is (a held value orders nothing, [TSON-SCHEMA] §5.2): the record reader hands its events to the
 * read's sink ({@link TsonReadContext#heldAsWritten}). Holding the value waits on nothing, so the kernel's {@code
 * record_field}, whose {@code value} is a dependent field over {@code type}, waits on no entry for it.
 * A bound {@code Token} component never reaches here ({@code RecordBindReader.tokenAware}), though its record hands the
 * value on the same.
 *
 * <p><b>A sibling with no value to give</b> never reaches here either: a field group's member absent from the record
 * leaves nothing to read against, and the record refuses the field once it closes ({@link RecordAbstractReader}).
 */
public final class DependentFieldReader implements TsonTypeReader<Object> {

    private final String field;
    private final String sibling;
    private final TsonTypeReaderResolver readers;
    private final ValueReaderContext context;

    /** What a schema document holds the value as: the schemaless tree, its type-refs kept as written. */
    private final SchemalessTreeReader held;

    DependentFieldReader(String field, String sibling, TsonTypeReaderResolver readers, ValueReaderContext context,
                         AtomVocabulary atoms) {
        this.field = field;
        this.sibling = sibling;
        this.readers = readers;
        this.context = context;
        this.held = new SchemalessTreeReader(atoms).preserving();
    }

    /**
     * What a sibling holding {@code named} types its dependent field by: the entry a value is read against, the type written
     * in place itself, or why there is none. {@code entries} is the namespace the entry is found in, null where none is
     * known and the entry is taken as named. A value holds a reference as a name ([TSON-SCHEMA] §4.2), so an application
     * names no entry: the sibling's own read refuses one first, and this answers the same where a held value is judged.
     */
    public static TypeNamed typeNamed(TypeExpr named, Function<String, ? extends Top> entries) {
        return switch (named) {
            case TypeInline inline when inline.dependentOn().isPresent() -> new TypeNamed.None("the dependent type '"
                    + inline.text() + "', which names a field and no type");
            case TypeInline inline when inline.of() instanceof io.ltr8.tson.schema.meta.ApplyBody ->
                    new TypeNamed.None("'" + inline.text() + "', an application, where a value names the entry "
                            + "declared for one");
            case TypeInline inline -> new TypeNamed.InPlace(inline);
            case TypeRef reference -> {
                String entry = reference.name();
                Top body = entries == null ? null : entries.apply(AliasChain.terminal(entry, entries));
                if (entries != null && body == null) {
                    yield new TypeNamed.None("'" + reference.text() + "', which names no type of this schema");
                }
                if (body != null && ParametricEntry.isParametric(body)) {
                    yield new TypeNamed.None("'" + reference.text() + "', a parametric record, which no value is read "
                            + "against until it is applied");
                }
                yield new TypeNamed.Entry(entry);
            }
        };
    }

    /** What a sibling's value types its dependent field by ({@link #typeNamed}). */
    public sealed interface TypeNamed {

        /** The entry the dependent value is read against. */
        record Entry(String name) implements TypeNamed {
        }

        /** The type written in place the dependent value is read against, as it stands (§5.2). */
        record InPlace(TypeInline type) implements TypeNamed {
        }

        /**
         * No type a value can be read against: {@code held} says what the sibling holds, in the words {@link
         * RecordDiagnostics#siblingNamesNoType} takes.
         */
        record None(String held) implements TypeNamed {
        }
    }

    /** The field this reader's type is taken from. */
    String sibling() {
        return sibling;
    }

    @Override
    public Object read(TsonReadContext ctx) {
        throw new IllegalStateException("the dependent field '" + field + "' is read through its record, which "
                + "knows the value of its sibling '" + sibling + "'");
    }

    /**
     * The value at {@code ctx}'s cursor read against the type {@code named} is, {@code siblingCtx} being where a
     * refusal of the sibling's value is reported, in {@code rules}' words. {@code named} is null where the sibling's
     * own read was refused, which has been reported: the value is then skipped unjudged.
     */
    Object readAgainst(TsonReadContext ctx, TypeExpr named, TsonReadContext siblingCtx,
                       RecordDiagnostics rules) {
        if (ctx.readsSchemaNames()) {
            return held.read(ctx);
        }
        if (named == null) {
            TsonReadContext.skipUnjudged(ctx);
            return null;
        }
        return switch (typeNamed(named, context == null ? null : context.linked().entries()::get)) {
            case TypeNamed.Entry entry -> readers.resolve(entry.name()).read(ctx);
            case TypeNamed.InPlace inline -> readers.resolve(inline.type()).read(ctx);
            case TypeNamed.None none -> {
                siblingCtx.report(rules.siblingNamesNoType(sibling, field, none.held(), named.text()));
                TsonReadContext.skipUnjudged(ctx);
                yield null;
            }
        };
    }

    /**
     * The type a sibling's read produced, in whichever form the read built it: a name -- a tree's atom, the reference
     * itself, a token held as written, a host's {@code ValueRef}, or the canonical text a string component holds -- or a
     * type written in place; null where the read produced nothing.
     */
    public static TypeExpr typeIn(Object decoded) {
        if (decoded instanceof io.ltr8.tson.tree.TsonValue tree && !(tree instanceof TsonAtom)) {
            return null; // a tree's void or missing node: the read produced no reference
        }
        Object value = decoded instanceof TsonAtom atom ? atom.value() : decoded;
        if (value instanceof Annotated<?> boxed) {
            value = boxed.value();
        }
        return switch (value) {
            case null -> null;
            case TypeRef reference -> reference;
            // A type written in place is read against as it stands, a reference among them (§5.2).
            case TypeInline inline -> inline;
            case io.ltr8.tson.schema.meta.Token token -> typeIn(token.text());
            case ValueRef<?> ref -> typeIn(ref.name());
            case CharSequence text -> {
                try {
                    yield ReferenceGrammar.parse(text.toString());
                } catch (AtomTypeException e) {
                    yield null;
                }
            }
            default -> throw new IllegalStateException("a dependent field's sibling read to a "
                    + value.getClass().getName() + ", which holds no reference");
        };
    }

}
