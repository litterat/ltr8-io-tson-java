package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.schema.net.UuidType;
import io.ltr8.uuid.UuidConstraintException;
import io.ltr8.uuid.UuidSyntaxException;
import io.ltr8.uuid.Uuids;
import java.util.Optional;
import java.util.UUID;

/**
 * Parses and validates against the kernel's {@code uuid_type} constructor (§5.5's {@code uuid} atom, RFC 9562): a
 * pure format check (§5.2) unless {@code version} is set, which no built-in instance does.
 *
 * <p>The text and the {@code version} facet are judged by a {@link io.ltr8.uuid.UuidParser} built once from
 * {@link #constraints()}, so the facet admits only a UUID of the variant in which a UUID has a version
 * ({@code SPEC-FEEDBACK.md} #4); this class words its refusals.
 */
public final class UuidParser implements AtomTypeParser<UUID> {

    /** §5.5's built-in annotation name -- {@code !uuid}. */
    public static final String TYPENAME = "uuid";

    /** {@code uuid => !net.uuid_type {}} -- the unconstrained UUID, §5.5's {@code !uuid}. */
    public static final UuidParser UNCONSTRAINED = new UuidParser(UuidType.UNCONSTRAINED);

    private final UuidType constraints;
    private final io.ltr8.uuid.UuidParser parser;

    /** @throws IllegalStateException if {@code version} lies outside 0-15, which coherence refuses */
    public UuidParser(UuidType constraints) {
        this.constraints = constraints;
        this.parser = constraints.version().map(UuidParser::forVersion).orElse(io.ltr8.uuid.UuidParser.ANY);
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
        try {
            return parser.parse(text);
        } catch (UuidSyntaxException e) {
            throw new AtomParseException(
                    "'" + text + "' is not a valid UUID -- expected RFC 9562's 8-4-4-4-12 hex-and-hyphen form (§5.5)",
                    "a UUID");
        } catch (UuidConstraintException e) {
            long v = constraints.version().orElseThrow();
            throw switch (e.constraint()) {
                case VARIANT -> new AtomValidationException(
                        "'" + text + "' is not of RFC 9562's variant and has no version, expected version " + v,
                        "version " + v);
                case VERSION -> new AtomValidationException("'" + text + "' is version "
                        + Uuids.version(e.uuid()).getAsInt() + ", expected version " + v, "version " + v);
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
