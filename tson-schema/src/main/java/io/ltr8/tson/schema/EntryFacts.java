package io.ltr8.tson.schema;

import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ValueEntry;

import java.util.Optional;

/**
 * An entry's facts beyond its value, which the value's Java shape cannot hold. {@code position} is where the
 * declaration's name sits in the schema text it was resolved from. {@code annotations} are those written after
 * {@code =>}, on the value (§6): the value's own Java shape has no slot for them, and the ones written before the
 * name are the key's. {@code constructor} is the constructor the value applies -- the tag resolved output writes,
 * {@code !numeric.integer_type}, {@code !meta.enum_type}, a schema's own {@code !list_type} -- which binding erases
 * into a class that several constructors share. All of it is provenance: none of it is a field of any constructor,
 * so binding a value never fills it, and none of it is written ([TSON-SCHEMA] §8.1).
 */
public record EntryFacts(Optional<SourcePosition> position, Annotations annotations,
                         Optional<String> constructor) {

    /** An entry with none of the three. */
    public static final EntryFacts NONE = new EntryFacts(Optional.empty(), Annotations.empty(), Optional.empty());

    public EntryFacts {
        position = position == null ? Optional.empty() : position;
        annotations = annotations == null ? Annotations.empty() : annotations;
        constructor = constructor == null ? Optional.empty() : constructor;
    }

    /** Whether this holds nothing at all -- the facts a schema need not record. */
    public boolean isEmpty() {
        return position.isEmpty() && annotations.isEmpty() && constructor.isEmpty();
    }

    public EntryFacts withPosition(Optional<SourcePosition> position) {
        return new EntryFacts(position, annotations, constructor);
    }

    public EntryFacts withAnnotations(Annotations annotations) {
        return new EntryFacts(position, annotations, constructor);
    }

    public EntryFacts withConstructor(Optional<String> constructor) {
        return new EntryFacts(position, annotations, constructor);
    }

    /** An entry declared at {@code position}. */
    public static EntryFacts at(Optional<SourcePosition> position) {
        return NONE.withPosition(position);
    }

    /** An entry whose value applies {@code constructor}. */
    public static EntryFacts constructedBy(String constructor) {
        return NONE.withConstructor(Optional.of(constructor));
    }

    /**
     * The constructor {@code value}'s class is named for, by its {@link Typename}: the constructor past its alias
     * hops, where an entry's own facts record the tag as written, which is why they are asked first. A
     * value entry names its own: the type it is a value of; an incomplete entry the constructor it builds.
     */
    public static String constructorOf(Top value) {
        if (value instanceof ValueEntry entry) {
            return entry.type();
        }
        if (value instanceof IncompleteEntry incomplete) {
            return incomplete.constructor();
        }
        Typename typename = value.getClass().getAnnotation(Typename.class);
        if (typename == null) {
            throw new IllegalStateException(value.getClass() + " has no @Typename -- every Top leaf carries one, "
                    + "naming the constructor it is the body of");
        }
        return typename.name();
    }
}
