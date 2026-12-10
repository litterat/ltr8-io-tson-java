package io.ltr8.tson.atom.parser;

import io.ltr8.datetime.DateConstraintException;
import io.ltr8.datetime.DateTimeSyntaxException;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.datetime.Dates;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.temporal.DateType;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Parses and validates against the kernel's {@code date_type} constructor (§5.4's {@code date} atom, RFC 3339
 * {@code full-date}). The text and the bounds are judged by an {@link io.ltr8.datetime.DateParser} built once from
 * {@link #constraints()}; {@link TemporalRefusal} words its refusals.
 */
public final class DateParser implements AtomTypeParser<LocalDate> {

    /** §5.4's built-in annotation name -- {@code !date}. */
    public static final String TYPENAME = "date";

    /** {@code date => !temporal.date_type {}} -- the unconstrained date, §5.4's {@code !date}. */
    public static final DateParser UNCONSTRAINED = new DateParser(DateType.UNCONSTRAINED);

    private final DateType constraints;
    private final io.ltr8.datetime.DateParser parser;

    /** @throws IllegalStateException if the bounds admit no date, which coherence refuses */
    public DateParser(DateType constraints) {
        this.constraints = constraints;
        this.parser = TemporalRefusal.build(() -> {
            io.ltr8.datetime.DateParser.Builder builder = Dates.parser();
            constraints.min().ifPresent(builder::min);
            constraints.exclusiveMin().ifPresent(builder::exclusiveMin);
            constraints.max().ifPresent(builder::max);
            constraints.exclusiveMax().ifPresent(builder::exclusiveMax);
            return builder.build();
        });
    }

    public DateParser(Optional<LocalDate> min, Optional<LocalDate> max) {
        this(new DateType(min, max));
    }

    public DateType constraints() {
        return constraints;
    }

    @Override
    public LocalDate read(String text) {
        try {
            return parser.parse(text);
        } catch (DateTimeSyntaxException e) {
            throw TemporalRefusal.syntax(text, e, "date", "full-date", "YYYY-MM-DD");
        } catch (DateConstraintException e) {
            throw TemporalRefusal.bound(text, e.constraint().name(), constraints.min(), constraints.exclusiveMin(),
                    constraints.max(), constraints.exclusiveMax());
        }
    }

    /** {@link Dates#text}, its refusal a {@link WriteException}. */
    @Override
    public String write(LocalDate value) {
        try {
            return Dates.text(value);
        } catch (DateTimeTextException e) {
            throw TemporalRefusal.unwritable(e, "date");
        }
    }

    /**
     * Its own value, or the RFC 3339 text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(LocalDate.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DateParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "DateParser[constraints=" + constraints + "]";
    }
}
