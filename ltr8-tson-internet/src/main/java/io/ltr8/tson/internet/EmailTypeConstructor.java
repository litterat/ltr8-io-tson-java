package io.ltr8.tson.internet;

import io.ltr8.internet.MailboxConstraintException.Constraint;
import io.ltr8.internet.MailboxFormat;
import io.ltr8.internet.MailboxSyntaxException.Reason;
import io.ltr8.tson.internet.schema.EmailType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.identifier.Normalization;

/**
 * net.tn's {@code email_type} as the atom held in a definition's place: its natural type {@link String}, the text in
 * the type's form, as {@code text_type}'s is.
 *
 * <p>The address is {@link MailboxFormat}'s with a dot-atom domain, §5.5's {@code dot-atom "@" dot-atom}, the one
 * format every atom holds, judged before the {@code text_type} facets, which are judged beside it ({@link TextFacets}).
 * The format's own maximum stands, a text past it a refusal.
 */
public final class EmailTypeConstructor extends AtomTypeConstructor<EmailType, EmailTypeConstructor.EmailAtom> {

    private static final MailboxFormat ADDR_SPEC = MailboxFormat.builder().allowDotAtomDomain(true)
            .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE).build();

    private static final AtomMethods<EmailAtom> METHODS = AtomMethods.stated(EmailAtom.class)
            .atom(EmailAtom.class, String.class);

    private EmailTypeConstructor(AtomMethods<EmailAtom> methods) {
        super(EmailType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<EmailType, EmailAtom> builder() {
        return builder(METHODS, EmailTypeConstructor::new);
    }

    @Override
    public EmailAtom construct(EmailType definition) {
        TextFacets facets = TextFacets.of(definition.length(), definition.minLength(), definition.maxLength(),
                definition.pattern());
        return new EmailAtom(definition, ADDR_SPEC, facets, methods());
    }

    /** An email address's atom: its own read and write, and those registered for its constructor beside them. */
    public static final class EmailAtom extends RuntimeAtom<EmailType, String> {

        private final MailboxFormat format;
        private final TextFacets facets;

        private EmailAtom(EmailType definition, MailboxFormat format, TextFacets facets,
                AtomMethods<EmailAtom> methods) {
            this.format = format;
            this.facets = facets;
            super(definition, methods);
        }

        /**
         * The format this atom reads and writes through, its refusals installed, for a registered read or write. It
         * judges neither the normalization nor the {@code text_type} facets, which only this atom's own reads and
         * writes judge.
         */
        public MailboxFormat format() {
            return format;
        }

        @Override
        public String read(CharSequence text, int begin, int end) {
            // Normalization applies to a String alone (no apply(CharSequence, int, int)), and the value is one.
            String written = text.subSequence(begin, end).toString();
            Normalization form = definition().normalization();
            String value = form.apply(written);
            format.readString(WrittenText.of(written, value, form));
            facets.judge(value, written, form);
            return value;
        }

        @Override
        public void write(StringBuilder sink, String value) {
            int at = sink.length();
            format.write(sink, value);
            facets.judgeWritten(sink, at, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds; a read's subject is
     * the text as written ({@link WrittenText}).
     */
    private enum Refusal implements MailboxFormat.ReadRefusal, MailboxFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, MailboxFormat format, Reason reason,
                int index) {
            return new AtomParseException(WrittenText.subject(text, from, to) + " is not a valid email address -- "
                    + "expected RFC 5322's dot-atom form, local@domain (quoted local parts, domain literals and comments "
                    + "are not accepted)", "an RFC 5322 dot-atom address");
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, MailboxFormat format,
                Constraint constraint, long count, long bound) {
            return LengthRefusal.of("email", bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, MailboxFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(MailboxFormat format, Constraint constraint, long count, long bound) {
            return LengthRefusal.of("email", bound);
        }
    }
}
