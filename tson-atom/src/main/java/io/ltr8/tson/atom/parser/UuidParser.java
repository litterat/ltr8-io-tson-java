package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.schema.net.UuidType;
import io.ltr8.uuid.UuidSyntaxException;
import io.ltr8.uuid.Uuids;
import java.util.Optional;
import java.util.UUID;

/**
 * Parses and validates against the kernel's {@code uuid_type} constructor (§5.5's {@code uuid} atom, RFC 9562): a
 * pure format check (§5.2) unless {@code version} is set, which no built-in instance does.
 *
 * <p>The text is judged by {@link Uuids#parse}, never by {@link UUID#fromString}, which accepts text RFC 9562 does
 * not ({@code 1-2-3-4-5}).
 */
public record UuidParser(UuidType constraints) implements AtomTypeParser<UUID> {

    /** §5.5's built-in annotation name -- {@code !uuid}. */
    public static final String TYPENAME = "uuid";

    /** {@code uuid => !net.uuid_type {}} -- the unconstrained UUID, §5.5's {@code !uuid}. */
    public static final UuidParser UNCONSTRAINED = new UuidParser(UuidType.UNCONSTRAINED);

    public UuidParser(Optional<Long> version) {
        this(new UuidType(version));
    }

    @Override
    public UUID read(String text) {
        UUID value;
        try {
            value = Uuids.parse(text);
        } catch (UuidSyntaxException e) {
            throw new AtomParseException(
                    "'" + text + "' is not a valid UUID -- expected RFC 9562's 8-4-4-4-12 hex-and-hyphen form (§5.5)",
                    "a UUID");
        }
        constraints.version().ifPresent(v -> {
            if (value.version() != v) {
                throw new AtomValidationException(
                        "'" + text + "' is version " + value.version() + ", expected version " + v,
                        "version " + v);
            }
        });
        return value;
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

}
