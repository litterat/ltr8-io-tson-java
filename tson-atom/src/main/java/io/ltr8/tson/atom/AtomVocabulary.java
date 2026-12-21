package io.ltr8.tson.atom;

import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.Top;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The atoms a set of {@link AtomLibrary libraries} declares, indexed by the questions a reader or writer asks: which
 * parser reads a resolved body, a built-in name, or a host class, and how a host class is written.
 *
 * <p><b>Each index is built from the libraries' own statements, and refuses a key stated twice</b>, so a family is
 * declared once, by the document that defines it, and two documents claiming one name or one host class is a
 * failure to build rather than a silent precedence.
 */
public final class AtomVocabulary {

    /** The bundled documents' atoms: the kernel's, {@code numeric.tn}'s, {@code temporal.tn}'s and {@code net.tn}'s. */
    public static final AtomVocabulary STANDARD = of(List.of(
            KernelAtoms.LIBRARY, NumericAtoms.LIBRARY, TemporalAtoms.LIBRARY, NetAtoms.LIBRARY));

    private final Map<Class<?>, AtomFamily<?>> families;
    private final Map<String, AtomType<?>> names;
    private final Map<Class<?>, AtomType<?>> stringContent;
    private final Map<Class<?>, AtomType<?>> numberContent;
    private final Map<Class<?>, AtomType<?>> typedPosition;
    private final Map<Class<?>, VocabularyAtoms.Entry> writes;

    private AtomVocabulary(Map<Class<?>, AtomFamily<?>> families, Map<String, AtomType<?>> names,
            Map<Class<?>, AtomType<?>> stringContent, Map<Class<?>, AtomType<?>> numberContent,
            Map<Class<?>, AtomType<?>> typedPosition, Map<Class<?>, VocabularyAtoms.Entry> writes) {
        this.families = Map.copyOf(families);
        this.names = Map.copyOf(names);
        this.stringContent = Map.copyOf(stringContent);
        this.numberContent = Map.copyOf(numberContent);
        this.typedPosition = Map.copyOf(typedPosition);
        this.writes = Map.copyOf(writes);
    }

    /**
     * The vocabulary {@code libraries} declare.
     *
     * @throws IllegalStateException where two statements claim one body class, one name, one host class in one read
     *         index, or one written host class, naming it and the documents that claim it
     */
    public static AtomVocabulary of(List<AtomLibrary> libraries) {
        Index<Class<?>, AtomFamily<?>> families = new Index<>("the family of body");
        Index<String, AtomType<?>> names = new Index<>("the name");
        Index<Class<?>, AtomType<?>> stringContent = new Index<>("the string-content host class");
        Index<Class<?>, AtomType<?>> numberContent = new Index<>("the number-content host class");
        Index<Class<?>, AtomType<?>> typedPosition = new Index<>("the typed-position host class");
        Index<Class<?>, VocabularyAtoms.Entry> writes = new Index<>("the written host class");
        for (AtomLibrary library : libraries) {
            String document = library.document();
            for (AtomFamily<?> family : library.families()) {
                families.put(family.body(), family, document);
            }
            for (AtomLibrary.Named named : library.names()) {
                names.put(named.name(), named.parser(), document);
            }
            for (AtomLibrary.Read read : library.reads()) {
                switch (read.content()) {
                    case STRING -> stringContent.put(read.host(), read.parser(), document);
                    case NUMBER -> numberContent.put(read.host(), read.parser(), document);
                    case TYPED -> {
                    }
                }
                typedPosition.put(read.host(), read.parser(), document);
            }
            for (AtomLibrary.Write write : library.writes()) {
                writes.put(write.host(), write.entry(), document);
            }
        }
        return new AtomVocabulary(families.entries, names.entries, stringContent.entries, numberContent.entries,
                typedPosition.entries, writes.entries);
    }

    /** The family whose resolved body is a {@code body}, or empty where no library declares one. */
    public Optional<AtomFamily<?>> family(Class<?> body) {
        return Optional.ofNullable(families.get(body));
    }

    /** The parser that reads against {@code body}, or empty where no library declares its family. */
    public Optional<AtomType<?>> forBody(Top body) {
        return body instanceof Atom atom
                ? Optional.ofNullable(families.get(atom.getClass())).map(family -> family.parserFor(atom))
                : Optional.empty();
    }

    /** The parser the built-in name {@code name} denotes, or empty where no library declares it. */
    public Optional<AtomType<?>> forName(String name) {
        return Optional.ofNullable(names.get(name));
    }

    /** The parser that reads {@code host} from a string's content, or empty. */
    public Optional<AtomType<?>> forStringContent(Class<?> host) {
        return Optional.ofNullable(stringContent.get(host));
    }

    /** The parser that reads {@code host} from a number, or empty. */
    public Optional<AtomType<?>> forNumberContent(Class<?> host) {
        return Optional.ofNullable(numberContent.get(host));
    }

    /** The parser that reads {@code host} at a position it types, or empty. */
    public Optional<AtomType<?>> forTypedPosition(Class<?> host) {
        return Optional.ofNullable(typedPosition.get(host));
    }

    /** How each host class is written, keyed by that class. */
    public Map<Class<?>, VocabularyAtoms.Entry> writes() {
        return writes;
    }

    private static final class Index<K, V> {

        private final String subject;
        private final Map<K, V> entries = new HashMap<>();
        private final Map<K, String> documents = new HashMap<>();

        Index(String subject) {
            this.subject = subject;
        }

        void put(K key, V value, String document) {
            String first = documents.putIfAbsent(key, document);
            if (first != null) {
                throw new IllegalStateException(subject + " '" + render(key) + "' is declared twice, by " + first
                        + (first.equals(document) ? "" : " and by " + document));
            }
            entries.put(key, value);
        }

        private static String render(Object key) {
            return key instanceof Class<?> type ? type.getName() : key.toString();
        }
    }
}
