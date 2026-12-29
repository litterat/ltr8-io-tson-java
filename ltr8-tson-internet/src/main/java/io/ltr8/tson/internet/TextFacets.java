package io.ltr8.tson.internet;

import io.ltr8.iregex.IRegex;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.unicode.identifier.Normalization;
import java.util.Optional;

/**
 * The {@code text_type} facets of a family whose format has no option for them, judged beside the format on the text
 * in the type's form: the format's {@code minLength} and {@code maxLength} are judged before the grammar and refused
 * with no count, where a facet's breach is a validation error that states the text's length, and {@code length} and
 * {@code pattern} have no option.
 */
record TextFacets(Optional<Long> length, Optional<Long> minLength, Optional<Long> maxLength,
        Optional<String> pattern, Optional<IRegex> regex) {

    static TextFacets of(Optional<Long> length, Optional<Long> minLength, Optional<Long> maxLength,
            Optional<String> pattern) {
        return new TextFacets(length, minLength, maxLength, pattern, pattern.map(IRegex::parse));
    }

    /**
     * The facets over {@code value}, read from {@code written} under {@code form}, a refusal naming it by
     * {@link TextRefusal#subject}, built only where one is raised.
     */
    void judge(String value, String written, Normalization form) {
        TextRefusal.checkLengths(value, written, form, length, minLength, maxLength);
        if (regex.isPresent() && !regex.get().matches(value)) {
            throw new AtomValidationException(TextRefusal.subject(written, value, form)
                    + " does not match the required pattern " + pattern.orElseThrow(), "matching " + pattern.orElseThrow());
        }
    }

    /** The facets of {@code text}, which a format has written to {@code sink} from {@code at}, cut where they refuse. */
    void judgeWritten(StringBuilder sink, int at, String text) {
        try {
            judge(text, text, Normalization.NONE);
        } catch (AtomTypeException refused) {
            sink.setLength(at);
            throw refused;
        }
    }
}
