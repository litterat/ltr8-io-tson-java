package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.SchemaReferenceType;

/**
 * The kernel's {@code meta.schema_reference_type} as the atom held in a definition's place: its natural type
 * {@link SchemaReference}, read as an {@code !!id}, an {@code !!import} and a source's key are, so an extern's
 * {@code schema} cannot admit a text they refuse. A {@code String} holds the text as given, once it reads, and a
 * text is written as given, once it reads: two spellings of one reference are one {@link SchemaReference} and two
 * strings.
 */
public final class SchemaReferenceTypeConstructor
        extends AtomTypeConstructor<SchemaReferenceType, SchemaReferenceTypeConstructor.SchemaReferenceAtom> {

    private static final AtomMethods<SchemaReferenceAtom> METHODS = AtomMethods.stated(SchemaReferenceAtom.class)
            .atom(SchemaReferenceAtom.class, SchemaReference.class);

    private SchemaReferenceTypeConstructor(AtomMethods<SchemaReferenceAtom> methods) {
        super(SchemaReferenceType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<SchemaReferenceType, SchemaReferenceAtom> builder() {
        return builder(METHODS, SchemaReferenceTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> {
                    atom.read(text, begin, end);
                    return text.subSequence(begin, end).toString();
                })
                .writes(CharSequence.class, (atom, sink, text) -> {
                    atom.read(text);
                    sink.append(text);
                });
    }

    @Override
    public SchemaReferenceAtom construct(SchemaReferenceType definition) {
        return new SchemaReferenceAtom(definition, methods());
    }

    /** A schema reference's atom: its public reads and writes, and those registered for its constructor beside them. */
    public static final class SchemaReferenceAtom extends RuntimeAtom<SchemaReferenceType, SchemaReference> {

        private SchemaReferenceAtom(SchemaReferenceType definition, AtomMethods<SchemaReferenceAtom> methods) {
            super(definition, methods);
        }

        /**
         * A text that is no schema reference is outside the grammar; one past this processor's length is too.
         * {@link SchemaReference#parse} reads a whole {@code String}, so the slice is taken as one.
         */
        @Override
        public SchemaReference read(CharSequence text, int begin, int end) {
            try {
                return SchemaReference.parse(text.subSequence(begin, end).toString());
            } catch (SchemaValidationException notAReference) {
                throw new AtomParseException(notAReference.getMessage(), "a schema reference");
            }
        }

        @Override
        public void write(StringBuilder sink, SchemaReference value) {
            sink.append(value);
        }
    }
}
