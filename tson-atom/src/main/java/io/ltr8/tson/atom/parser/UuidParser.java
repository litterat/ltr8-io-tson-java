package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.schema.net.UuidType;
import io.ltr8.uuid.UuidConstraintException.Constraint;
import io.ltr8.uuid.UuidReader;
import io.ltr8.uuid.UuidRefusal;
import io.ltr8.uuid.UuidSyntaxException.Reason;
import io.ltr8.uuid.Uuids;
import java.util.Optional;
import java.util.UUID;

/**
 * Parses and validates against the kernel's {@code uuid_type} constructor (§5.5's {@code uuid} atom, RFC 9562): a
 * pure format check (§5.2) unless {@code version} is set, which no built-in instance does.
 *
 * <p>The text and the {@code version} facet are judged by a {@link io.ltr8.uuid.UuidParser} built once from
 * {@link #constraints()}, so the facet admits only a UUID of the variant in which a UUID has a version
 * ({@code SPEC-FEEDBACK.md} #4). Its refusals are bound to it as a function that throws this vocabulary's own
 * exceptions in this class's words, so a refused read builds one exception and not the library's as well.
 */
public final class UuidParser implements AtomTypeParser<UUID> {

    /** §5.5's built-in annotation name -- {@code !uuid}. */
    public static final String TYPENAME = "uuid";

    /** {@code uuid => !net.uuid_type {}} -- the unconstrained UUID, §5.5's {@code !uuid}. */
    public static final UuidParser UNCONSTRAINED = new UuidParser(UuidType.UNCONSTRAINED);

    private final UuidType constraints;
    private final UuidReader<UUID> reader;

    /** @throws IllegalStateException if {@code version} lies outside 0-15, which coherence refuses */
    public UuidParser(UuidType constraints) {
        this.constraints = constraints;
        this.reader = constraints.version().map(UuidParser::forVersion).orElse(io.ltr8.uuid.UuidParser.ANY)
                .reader(UUID::new, new Refusal(constraints.version()));
    }

    public UuidParser(Optional<Long> version) {
        this(new UuidType(version));
    }

    public UuidType constraints() {
        return constraints;
    }

    /** {@code tson-schema} refuses the version first ({@code UuidType}'s coherence), so a refusal here is a bug. */
    private static io.ltr8.uuid.UuidParser forVersion(long version) {
        try {
            return Uuids.parser().versions(Math.toIntExact(version)).build();
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalStateException("a version reached a reader without its coherence check", e);
        }
    }

    @Override
    public UUID read(String text) {
        return reader.read(text);
    }

    /** A constraint is refused only where {@code version} is set, the one option the parser is built from. */
    private record Refusal(Optional<Long> version) implements UuidRefusal<UUID> {

        @Override
        public UUID syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw new AtomParseException("'" + text.subSequence(from, to)
                    + "' is not a valid UUID -- expected RFC 9562's 8-4-4-4-12 hex-and-hyphen form (§5.5)", "a UUID");
        }

        @Override
        public UUID constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
            CharSequence quoted = text.subSequence(from, to);
            long v = version.orElseThrow();
            throw switch (constraint) {
                case VARIANT -> new AtomValidationException(
                        "'" + quoted + "' is not of RFC 9562's variant and has no version, expected version " + v,
                        "version " + v);
                case VERSION -> new AtomValidationException("'" + quoted + "' is version "
                        + Uuids.version(new UUID(most, least)).getAsInt() + ", expected version " + v, "version " + v);
            };
        }
    }

    @Override
    public String write(UUID value) {
        return value.toString();
    }

    /**
     * Its own value, or the hyphenated text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(UUID.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof UuidParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "UuidParser[constraints=" + constraints + "]";
    }
}
