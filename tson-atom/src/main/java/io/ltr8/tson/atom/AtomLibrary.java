package io.ltr8.tson.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The atoms one schema document declares, for an {@link AtomVocabulary} to index.
 *
 * <p><b>Four kinds of statement, each made alone</b>, because a document declares them independently: its atom
 * families (the constructors it defines), its built-in names (instances, of its own families or another
 * document's: {@code numeric.tn}'s {@code int32} is an instance of the kernel's {@code numeric.integer_type}), the
 * host classes it reads, and the host classes it writes. {@link Builder#atom} states the last three at once for an
 * atom whose name, host class and unconstrained parser agree.
 *
 * <p>A library states nothing twice and checks nothing itself: the vocabulary built from it refuses what two
 * statements, in one library or two, both claim.
 */
public final class AtomLibrary {

    /** Which content a host class is read from. Every class read is also answered at a position it types. */
    public enum Content {
        /** A string's content: [TSON-JSON] §5.6's string families. */
        STRING,
        /** A number: the exact tier ([TSON-JSON] §5.3) and the approximate one (§5.4). */
        NUMBER,
        /** Neither: only at a position the class types, whatever form the token took. */
        TYPED
    }

    record Named(String name, AtomType<?> parser) {
    }

    record Read(Class<?> host, Content content, AtomType<?> parser) {
    }

    record Write(Class<?> host, VocabularyAtoms.Entry entry) {
    }

    private final String document;
    private final List<AtomFamily<?>> families;
    private final List<Named> names;
    private final List<Read> reads;
    private final List<Write> writes;

    private AtomLibrary(Builder builder) {
        this.document = builder.document;
        this.families = List.copyOf(builder.families);
        this.names = List.copyOf(builder.names);
        this.reads = List.copyOf(builder.reads);
        this.writes = List.copyOf(builder.writes);
    }

    /** A library for the document {@code document} names, the name a duplicate is reported under. */
    public static Builder declaredBy(String document) {
        return new Builder(Objects.requireNonNull(document, "document"));
    }

    public String document() {
        return document;
    }

    public List<AtomFamily<?>> families() {
        return families;
    }

    List<Named> names() {
        return names;
    }

    List<Read> reads() {
        return reads;
    }

    List<Write> writes() {
        return writes;
    }

    @Override
    public String toString() {
        return "AtomLibrary[" + document + "]";
    }

    public static final class Builder {

        private final String document;
        private final List<AtomFamily<?>> families = new ArrayList<>();
        private final List<Named> names = new ArrayList<>();
        private final List<Read> reads = new ArrayList<>();
        private final List<Write> writes = new ArrayList<>();

        private Builder(String document) {
            this.document = document;
        }

        /** The family whose resolved body is a {@code body}, read by the parser {@code parser} builds from it. */
        public <B extends Atom> Builder family(Class<B> body, Function<? super B, ? extends AtomType<?>> parser) {
            families.add(new AtomFamily<>(body, parser));
            return this;
        }

        /** The built-in name {@code name}, read with the constraints the document fixes for it. */
        public Builder name(String name, AtomType<?> parser) {
            names.add(new Named(Objects.requireNonNull(name, "name"), Objects.requireNonNull(parser, "parser")));
            return this;
        }

        /** Values of {@code host}, read by {@code parser} from {@code content}. */
        public Builder reads(Class<?> host, Content content, AtomType<?> parser) {
            reads.add(new Read(Objects.requireNonNull(host, "host"), Objects.requireNonNull(content, "content"),
                    Objects.requireNonNull(parser, "parser")));
            return this;
        }

        /** Values of {@code host}, written by {@code parser} under the type-ref {@code typeRef}. */
        public Builder writes(Class<?> host, String typeRef, AtomType<?> parser) {
            return writes(host, new VocabularyAtoms.Entry(Objects.requireNonNull(typeRef, "typeRef"),
                    Objects.requireNonNull(parser, "parser")));
        }

        /** Values of {@code host}, written as {@code entry} says. */
        public Builder writes(Class<?> host, VocabularyAtoms.Entry entry) {
            writes.add(new Write(Objects.requireNonNull(host, "host"), Objects.requireNonNull(entry, "entry")));
            return this;
        }

        /** {@link #name}, {@link #reads} and {@link #writes} for one atom, under one name and one parser. */
        public Builder atom(String name, Class<?> host, Content content, AtomType<?> parser) {
            return name(name, parser).reads(host, content, parser).writes(host, name, parser);
        }

        public AtomLibrary build() {
            return new AtomLibrary(this);
        }
    }
}
