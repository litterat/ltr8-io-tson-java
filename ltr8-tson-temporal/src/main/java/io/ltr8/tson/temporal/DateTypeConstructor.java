package io.ltr8.tson.temporal;

import io.ltr8.datetime.DateConstraintException.Constraint;
import io.ltr8.datetime.DateFormat;
import io.ltr8.datetime.DateFormat.ReadRefusal;
import io.ltr8.datetime.DateFormat.WriteRefusal;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.temporal.schema.DateType;
import java.time.LocalDate;

/**
 * temporal.tn's {@code date_type} as the atom held in a definition's place: its natural type {@link LocalDate}, and
 * the text as written. A date has one spelling, so its value is its identity.
 */
public final class DateTypeConstructor extends AtomTypeConstructor<DateType, DateTypeConstructor.DateAtom> {

    private static final String ATOM = "date";

    private static final AtomMethods<DateAtom> METHODS = AtomMethods.stated(DateAtom.class)
            .atom(DateAtom.class, LocalDate.class);

    private DateTypeConstructor(AtomMethods<DateAtom> methods) {
        super(DateType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<DateType, DateAtom> builder() {
        return builder(METHODS, DateTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if the bounds admit no date, which coherence refuses */
    @Override
    public DateAtom construct(DateType definition) {
        DateFormat format = TemporalRefusal.build(() -> {
            DateFormat.Builder builder = DateFormat.builder()
                    .readRefusal(Refusal.INSTANCE)
                    .writeRefusal(Refusal.INSTANCE);
            definition.min().ifPresent(builder::min);
            definition.exclusiveMin().ifPresent(builder::exclusiveMin);
            definition.max().ifPresent(builder::max);
            definition.exclusiveMax().ifPresent(builder::exclusiveMax);
            return builder.build();
        });
        return new DateAtom(definition, format, methods());
    }

    /** A date's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class DateAtom extends RuntimeAtom<DateType, LocalDate> {

        private final DateFormat format;

        private DateAtom(DateType definition, DateFormat format, AtomMethods<DateAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public DateFormat format() {
            return format;
        }

        @Override
        public LocalDate read(CharSequence text, int begin, int end) {
            return format.readLocalDate(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, LocalDate value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A write is handed
     * the text it makes of a date, so a refused value is worded as a read of that text.
     */
    private enum Refusal implements ReadRefusal, WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, DateFormat format, Reason reason,
                int index) {
            return TemporalRefusal.syntax(text, from, to, reason,
                    () -> ReadRefusal.detail(text, from, to, reason, index - from), ATOM, "full-date", "YYYY-MM-DD");
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, DateFormat format,
                Constraint constraint, LocalDate bound) {
            return TemporalRefusal.bound(text, from, to, constraint.name(), bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, DateFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException bound(CharSequence text, DateFormat format, Constraint constraint,
                LocalDate bound) {
            return bound(text, 0, text.length(), format, constraint, bound);
        }

        @Override
        public RuntimeException unwritable(DateFormat format, DateTimeTextException.Reason reason) {
            return TemporalRefusal.unwritable(reason, ATOM);
        }
    }
}
