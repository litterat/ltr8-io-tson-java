package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.compiler.SchemaLocation;
import io.ltr8.tson.compiler.TsonReadContext;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.tree.*;
import io.ltr8.tson.tree.TsonVoid;
import io.ltr8.tson.schema.meta.ArrayBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.tree.TsonValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Tree mode's {@code array} reader -- reads an array-shaped value into a {@link TsonArray}, one {@link
 * TsonValue} per element in source order, the counterpart to the old DOM reader's plain {@code List}.
 * Distinct from {@link TupleTreeReader}, which reads a fixed-arity, positionally-typed sequence into a {@code
 * TsonTuple}. An element written {@code _} is a {@link TsonVoid}; an array whose read reported anything is
 * not built ({@link ConstructionGuard}).
 */
final class ArrayTreeReader extends ArrayAbstractReader<TsonValue> {

    public ArrayTreeReader(String name, String displayName, ArrayBody body, AtomVocabulary atoms,
                           TsonTypeReaderResolver resolver, SchemaLocation schemaLocation,
                           AnnotationTypes annotationTypes, boolean elementsAreNames, Optional<String> tag) {
        super(name, displayName, body, atoms, resolver, schemaLocation, elementsAreNames);
        this.annotationTypes = annotationTypes;
        this.tag = tag;
    }

    /** The tag the value carries: the entry's name, none for a type written in place ({@code tagOf}). */
    private final Optional<String> tag;

    /** The governing schema's annotation vocabulary, used to resolve and check this value's own annotations (§6). */
    private final AnnotationTypes annotationTypes;

    public static final class Factory implements ValueReaderFactory {

        @Override
        public TsonTypeReader<?> create(String name, Top typeDefinition, ValueReaderContext context) {
            TsonTypeReaderResolver resolver = context.readers();
            if (!(typeDefinition instanceof ArrayBody body)) {
                throw new IllegalStateException("'" + name + "' is not array-shaped: " + typeDefinition);
            }
            return new ArrayTreeReader(name, context.authoredName(name, typeDefinition), body, context.atoms(), resolver,
                    context.locationOf(name),
                    AnnotationTypes.of(context), elementsAreNames(body, context), context.tagOf(name));
        }
    }

    @Override
    public TsonValue read(TsonReadContext ctx) {
        ctx = ctx.underDeclaration(schemaLocation);
        List<TsonAnnotation> annotations = AnnotationCapture.annotations(ctx, annotationTypes);
        int mark = ConstructionGuard.mark(ctx);
        if (!expectArrayStart(ctx)) {
            return null;
        }
        List<TsonValue> elements = new ArrayList<>();
        // A null element is a stated `_`: a refused one abandons the array below.
        readInto(ctx, decoded -> elements.add(decoded == null ? TsonVoid.instance() : (TsonValue) decoded));
        if (ConstructionGuard.abandoned(ctx, mark)) {
            return null;
        }
        return new TsonArray(elements, tag, annotations);
    }
}
