package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.internet.HostName;
import io.ltr8.internet.HostNameConstraintException;
import io.ltr8.internet.HostNameRefusal;
import io.ltr8.internet.HostSyntaxException;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.base.diagnostics.HostDiagnostics;
import io.ltr8.tson.schema.net.HostnameType;
import io.ltr8.unicode.units.Quote;

import java.util.Optional;

/**
 * Parses and validates against net.tn's {@code net.hostname_type} (net.tn's {@code hostname}): a domain name in either
 * label form, read to an {@link HostName}, whose rules -- IDNA2008, the ASCII fold, the boundaries -- are
 * {@code io.ltr8.internet}'s, and {@code allow_idn} the option of an {@link io.ltr8.internet.HostNameParser} built
 * once from {@link #constraints()}. A token that is not a host name is outside the family's grammar and so a parse
 * failure; {@code allow_idn} false refusing an internationalized name is a constraint violation, the name being one.
 *
 * <p>A {@code String} target receives the canonical text -- the name's U-labels -- so a list of names declared
 * {@code List<String>} compares by name in either spelling.
 */
public final class HostnameParser implements AtomTypeParser<HostName> {

    /** net.tn's annotation name -- {@code !hostname}. */
    public static final String TYPENAME = "hostname";

    /** {@code hostname => !net.hostname_type {}}. */
    public static final HostnameParser UNCONSTRAINED = new HostnameParser(HostnameType.UNCONSTRAINED);

    private final HostnameType constraints;
    private final io.ltr8.internet.HostNameParser<HostName> parser;

    public HostnameParser(HostnameType constraints) {
        this.constraints = constraints;
        this.parser = HostName.parser().allowIdn(constraints.allowIdn()).reading(HostName.value(), Refusal.INSTANCE)
                .build();
    }

    public HostnameType constraints() {
        return constraints;
    }

    @Override
    public HostName read(String text) {
        return parser.parse(text);
    }

    @Override
    public String write(HostName value) {
        return value.unicode();
    }

    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(HostName.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof HostnameParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "HostnameParser[constraints=" + constraints + "]";
    }

    /** Each refusal as this vocabulary's diagnostic, the one exception a refused text builds. */
    private enum Refusal implements HostNameRefusal<HostName> {
        INSTANCE;

        @Override
        public HostName syntax(CharSequence text, int from, int to, HostSyntaxException.Reason reason, int index) {
            throw new AtomParseException(Quote.of(text, from, to) + " is not a host name: it "
                    + HostDiagnostics.detail(text, from, to, reason, index), "a host name");
        }

        @Override
        public HostName constraint(CharSequence text, int from, int to,
                HostNameConstraintException.Constraint constraint) {
            throw switch (constraint) {
                case ALLOW_IDN -> new AtomValidationException(Quote.of(text, from, to)
                        + " is an internationalized host name, and this type admits only names of ASCII labels "
                        + "(allow_idn: false)",
                        "a host name with no internationalized label");
            };
        }
    }
}
