package io.ltr8.tson.internet;

import io.ltr8.internet.InternetTextException;
import io.ltr8.internet.EuiFormat;
import io.ltr8.internet.MacAddressSyntaxException.Reason;
import io.ltr8.tson.internet.schema.MacType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * net.tn's {@code mac_type} as the atom held in a definition's place: its natural type {@link String}, the text as
 * written. Neither net.tn nor RFC 9542 makes one separator canonical, so a text is never respelled; the value is the
 * octets, so two spellings of one address are one value ({@link MacAtom#key}). The octets are not offered as a class:
 * a write chooses its atom by the value's class, and {@code byte[]} is {@code bytes}' natural type, so a write of one
 * would never reach this atom. {@code width} picks the format.
 */
public final class MacTypeConstructor extends AtomTypeConstructor<MacType, MacTypeConstructor.MacAtom> {

    private static final EuiFormat EUI_48 = format(EuiFormat.Width.EUI_48);

    private static final EuiFormat EUI_64 = format(EuiFormat.Width.EUI_64);

    private static final AtomMethods<MacAtom> METHODS = AtomMethods.stated(MacAtom.class)
            .atom(MacAtom.class, String.class);

    private MacTypeConstructor(AtomMethods<MacAtom> methods) {
        super(MacType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<MacType, MacAtom> builder() {
        return builder(METHODS, MacTypeConstructor::new);
    }

    private static EuiFormat format(EuiFormat.Width width) {
        return EuiFormat.builder().width(width).readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE).build();
    }

    @Override
    public MacAtom construct(MacType definition) {
        return new MacAtom(definition, switch (definition.width()) {
            case EUI_48 -> EUI_48;
            case EUI_64 -> EUI_64;
        }, methods());
    }

    /** A MAC address's atom: its own read and write, and those registered for its constructor beside them. */
    public static final class MacAtom extends RuntimeAtom<MacType, String> {

        private final EuiFormat format;

        private MacAtom(MacType definition, EuiFormat format, AtomMethods<MacAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public EuiFormat format() {
            return format;
        }

        @Override
        public String read(CharSequence text, int begin, int end) {
            return format.readString(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, String value) {
            format.write(sink, value);
        }

        /** The octets, with the width: an EUI-48 and an EUI-64 are never one value, whatever their numbers. */
        @Override
        protected Object key(String value) {
            return new Address(format.width(), format.readLong(value));
        }
    }

    private record Address(EuiFormat.Width width, long octets) {
    }

    /** The format's refusals as this family's diagnostics, the one exception a refused text builds. */
    private enum Refusal implements EuiFormat.ReadRefusal, EuiFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, EuiFormat format, Reason reason,
                int index) {
            String width = "EUI-" + format.width().bits();
            return new AtomParseException(Quote.of(text, from, to) + " is not a valid MAC address -- expected RFC "
                    + "9542's " + width + " form, " + (format.width() == EuiFormat.Width.EUI_48 ? "six" : "eight")
                    + " hex octets separated consistently by ':' or by '-' (§5.5)", "an " + width + " MAC address");
        }

        @Override
        public RuntimeException syntax(CharSequence text, EuiFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        /** Only a text is offered, and every text has one: octets of the wrong width are no write of this atom. */
        @Override
        public RuntimeException unwritable(EuiFormat format, InternetTextException.Reason reason) {
            return new IllegalStateException("a MAC address of no text reached a write of a text: " + reason);
        }
    }
}
