package io.ltr8.internet;

import io.ltr8.internet.HostNameConstraintException.Constraint;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a host name and judges it against the options: from {@link HostName#parser()}. Immutable, and safe to share
 * between threads.
 *
 * <p>Text is any {@link CharSequence}, read as {@link HostName} reads it: a {@code String} is not copied, and any
 * other sequence once, and the value may hold that {@code String}. It must not change during a call, and nothing
 * else retains it after the call returns.
 */
public final class HostNameParser {

    /** The parser of every host name: no option set. */
    public static final HostNameParser ANY = HostName.parser().build();

    private final boolean allowIdn;

    private HostNameParser(Builder builder) {
        this.allowIdn = builder.allowIdn;
    }

    /**
     * The host name {@code text} spells, if the options admit it.
     *
     * @throws HostSyntaxException if the text is not a host name
     * @throws HostNameConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public HostName parse(CharSequence text) {
        String written = text.toString();
        HostName name = HostName.parse(written);
        Constraint broken = judge(name);
        if (broken != null) {
            throw new HostNameConstraintException(broken, name, written);
        }
        return name;
    }

    /** The host name {@code text} spells, or empty where it is not one or an option refuses it. */
    public Optional<HostName> tryParse(CharSequence text) {
        return HostName.judge(text.toString()) instanceof HostName name && judge(name) == null ? Optional.of(name)
                : Optional.empty();
    }

    /** Whether {@link #parse} would return a host name. */
    public boolean isValid(CharSequence text) {
        return HostName.judge(text.toString()) instanceof HostName name && judge(name) == null;
    }

    /** The first option {@code name} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(HostName name) {
        return Optional.ofNullable(judge(Objects.requireNonNull(name, "name")));
    }

    public boolean allowIdn() {
        return allowIdn;
    }

    private Constraint judge(HostName name) {
        return !allowIdn && name.isIdn() ? Constraint.IDN : null;
    }

    /** The options of a {@link HostNameParser}, each at its default until given; an option given twice is the second. */
    public static final class Builder {

        private boolean allowIdn = true;

        Builder() {
        }

        /**
         * Whether a name may hold an internationalized label, written as a U-label or an A-label alike; true, the
         * default, admits one.
         */
        public Builder allowIdn(boolean allow) {
            allowIdn = allow;
            return this;
        }

        /** The parser of these options, which no combination of makes incoherent. */
        public HostNameParser build() {
            return new HostNameParser(this);
        }
    }
}
