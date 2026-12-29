package io.ltr8.tson.schema.atom;

import java.util.Objects;

/**
 * How an atom's values are carried, in every encoding: the content each is written as. An atom's discrimination
 * class ([TSON-SCHEMA] §5.4) follows from it, since a class is given only where every value is carried alike: a
 * number's class for {@link #NUMBER}, a string's for {@link #STRING}, and none for the other two.
 */
public enum AtomCarriage {
    /** A number: the exact tier ([TSON-JSON] §5.3). */
    NUMBER,
    /** A number or a string: the approximate tier whatever its facets ([TSON-JSON] §5.4). */
    NUMBER_OR_STRING,
    /** A string's content ([TSON-JSON] §5.5, §5.6). */
    STRING,
    /**
     * Whichever scalar carries it, a string's content, a number's lexeme or a boolean's literal: an enum's, whose
     * members are matched on content and never on kind ([TSON-JSON] §5.2), and whose class is read off its members.
     */
    ANY;

    /**
     * Whether a value carried as {@code kind} is one of this carriage's: a check on the atom already chosen, never a
     * filter on the candidates, since a type contract reads text whatever form carried it ([TSON-DATA] §2). Only an
     * encoding whose kinds are distinct values, JSON's ([TSON-JSON] §5), has a use for it.
     */
    public boolean admits(AtomLibrary.Content kind) {
        return switch (Objects.requireNonNull(kind, "kind")) {
            case TYPED -> true;
            case STRING -> this != NUMBER;
            case NUMBER -> this != STRING;
        };
    }
}
