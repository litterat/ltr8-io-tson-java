package io.ltr8.tson.internet;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import java.util.Optional;

import io.ltr8.iregex.IRegex;
import io.ltr8.internet.Mailbox;
import io.ltr8.internet.MailboxParser;
import io.ltr8.internet.MailboxRefusal;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.tson.internet.schema.EmailType;

/**
 * Parses and validates against net.tn's {@code net.email_type} constructor (net.tn's {@code email}, pinned to
 * RFC 5322). Composes {@code text_type}'s length and pattern facets, checked exactly as {@code TextParser}
 * checks its own, plus an address-shape check on top -- without that last part {@code !email} would say
 * nothing {@code text} doesn't.
 *
 * <p><b>A §5.5 built-in</b>, carried in the same "Network Types" group as {@code uuid}, {@code ipv4},
 * {@code ipv6}, {@code cidr4}, {@code cidr6} and {@code mac}, and given the identical shape by net.tn.
 *
 * <p>The shape is {@link Mailbox}'s ({@code ltr8-internet}), which states what it reads and refuses, with its domain
 * any {@code dot-atom-text}: §5.5 restricts the RFC 5322 pin to the {@code dot-atom "@" dot-atom} core, and judges
 * the domain as no host name. The facets, which judge the text, are this class's.
 *
 * <p>Host type is {@link String}: an address IS-A piece of text (it composes {@code text_type}), so like
 * {@code RegexParser} it hands back the text itself rather than a parsed structure, which also lets it bind
 * generically with no {@code DataBridge}.
 */
record EmailParser(EmailType constraints) implements AtomTypeParser<String> {

    /** net.tn's own name for this atom -- registered as a built-in despite §5.5's table, see this class's own Javadoc. */
    public static final String TYPENAME = "email";

    /** {@code email => !net.email_type {}} -- the unconstrained address, net.tn's own {@code email}. */
    public static final EmailParser UNCONSTRAINED = new EmailParser(EmailType.UNCONSTRAINED);

    /**
     * §5.5's {@code addr-spec}: RFC 5322's {@code dot-atom-text} on each side, whether it is one. A text past the
     * library's length, which no author moves, is §9.1's refusal and not this verdict.
     */
    private static final MailboxParser<Boolean> ADDR_SPEC = Mailbox.parser().allowDotAtomDomain(true)
            .reading((text, from, to, at) -> Boolean.TRUE, MailboxRefusal.of(
                    (text, from, to, reason, index) -> Boolean.FALSE,
                    (text, from, to, constraint, bound) -> {
                        throw LengthRefusal.of(TYPENAME, bound);
                    }))
            .build();

    @Override
    public String read(String written) {
        String text = constraints.normalization().apply(written);
        String subject = TextRefusal.subject(written, text, constraints.normalization());
        if (!ADDR_SPEC.parse(text)) {
            throw new AtomParseException(subject + " is not a valid email address -- expected RFC 5322's "
                    + "dot-atom form, local@domain (quoted local parts, domain literals and comments are not "
                    + "accepted; see EmailParser)", "an RFC 5322 dot-atom address");
        }
        validate(text, subject);
        return text;
    }

    @Override
    public String write(String value) {
        return value;
    }

    /**
     * The same length and pattern facets {@code TextParser} applies, on the same terms -- {@code email_type} composes
     * {@code text_type}.
     */
    private void validate(String text, String subject) {
        TextRefusal.checkLengths(text, subject, constraints.length(), constraints.minLength(),
                constraints.maxLength());
        // I-Regexp (RFC 9485) via ltr8-iregex -- linear-time and ReDoS-safe, not java.util.regex; already
        // validated well-formed when the schema resolved (see RegexParser).
        constraints.pattern().ifPresent(p -> {
            if (!IRegex.parse(p).matches(text)) {
                throw new AtomValidationException(subject + " does not match the required pattern " + p,
                        "matching " + p);
            }
        });
    }

    /** This family already reads to text, so a string target is its own value and nothing else is. */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return natural(String.class, target);
    }

}
