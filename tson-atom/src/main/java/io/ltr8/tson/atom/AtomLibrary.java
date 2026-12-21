package io.ltr8.tson.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The atoms one schema document declares, for an {@link AtomVocabulary} to index.
 *
 * <p><b>Five kinds of statement, each made alone</b>, because a document declares them independently: its atom
 * families (the constructors it defines), its built-in names (instances, of its own families or another
 * document's: {@code numeric.tn}'s {@code int32} is an instance of the kernel's {@code numeric.integer_type}), the
 * host classes it reads, the host classes it writes, and what a host class it reads compares as. {@link
 * Builder#atom} states a name, a read and a write at once for an atom whose name, host class and unconstrained parser
 * agree.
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

    record Identity(Class<?> host, Function<Object, ?> reduction) {
    }

    private final String document;
    private final List<AtomFamily<?>> families;
    private final List<Named> names;
    private final List<Read> reads;
    private final List<Write> writes;
    private final List<Identity> identities;

    private AtomLibrary(Builder builder) {
        this.document = builder.document;
        this.families = List.copyOf(builder.families);
        this.names = List.copyOf(builder.names);
        this.reads = List.copyOf(builder.reads);
        this.writes = List.copyOf(builder.writes);
        this.identities = List.copyOf(builder.identities);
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

    List<Identity> identities() {
        return identities;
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
        private final List<Identity> identities = new ArrayList<>();

        private Builder(String document) {
            this.document = document;
        }

        /**
         * A family the document declares, whose resolved body is a {@code body}, read by the parser {@code parser}
         * builds from it, carried as a string and class-stable whatever the body.
         */
        public <B extends Atom> Builder family(Class<B> body, Function<? super B, ? extends AtomType<?>> parser) {
            return family(body, parser, AtomFamily.Form.STRING, resolved -> true);
        }

        /** {@link #family(Class, Function)} for a family carried as {@code form}, class-stable where it says. */
        public <B extends Atom> Builder family(Class<B> body, Function<? super B, ? extends AtomType<?>> parser,
                AtomFamily.Form form, Predicate<? super B> classStable) {
            families.add(new AtomFamily<>(body, parser, form, classStable));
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

        /** A value of {@code host} compares as what {@code identity} reduces it to. */
        public <H> Builder identity(Class<H> host, Function<? super H, ?> identity) {
            Objects.requireNonNull(host, "host");
            Objects.requireNonNull(identity, "identity");
            identities.add(new Identity(host, value -> identity.apply(host.cast(value))));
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
