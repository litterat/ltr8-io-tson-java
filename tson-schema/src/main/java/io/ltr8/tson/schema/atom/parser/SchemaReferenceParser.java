package io.ltr8.tson.schema.atom.parser;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.meta.SchemaReferenceType;

import java.util.Optional;

/**
 * Reads the kernel's {@code meta.schema_reference_type} to a {@link SchemaReference}, the one reading of a reference
 * an {@code !!id}, an {@code !!import} and a source's key get too, so an extern's {@code schema} cannot admit a text
 * they refuse. A text that is no schema reference is outside the family's grammar; one longer than this processor
 * reads is {@link SchemaReference#parse}'s refusal, unjudged.
 *
 * <p>A {@code String} target receives the canonical text, so two spellings of one reference are one string.
 */
public final class SchemaReferenceParser implements AtomTypeParser<SchemaReference> {

    /** {@code schema_reference => !meta.schema_reference_type {}}, the family having no facets. */
    public static final SchemaReferenceParser INSTANCE = new SchemaReferenceParser();

    private SchemaReferenceParser() {
    }

    /** The parser for {@code body}: every body reads alike, the constructor having no facets. */
    public static SchemaReferenceParser of(SchemaReferenceType body) {
        return INSTANCE;
    }

    @Override
    public SchemaReference read(String text) {
        try {
            return SchemaReference.parse(text);
        } catch (SchemaValidationException notAReference) {
            throw new AtomParseException(notAReference.getMessage(), "a schema reference");
        }
    }

    @Override
    public String write(SchemaReference value) {
        return value.toString();
    }

    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(SchemaReference.class, target);
    }

    @Override
    public String toString() {
        return "SchemaReferenceParser";
    }
}
