package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.TextRefusal;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.units.Quote;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Objects;

/**
 * An enum -- an instance of the kernel's {@code enum_type} -- as the atom held in a definition's place, matching a
 * token's text against the members directly, never by base-type resolution, so a quoted {@code "true"} is a member.
 *
 * <p>Two atoms, picked by the value set as an integer's atom is by its range: {@link BooleanAtom} where the members
 * are {@code true} and {@code false} in either order (member order is no part of an enum's value set) and the form
 * admits no spelling of them but their own; {@link EnumAtom}, a member's text, otherwise. A canonical form admits
 * none, since no other text is canonically equivalent to an ASCII word; a compatibility or case-folding form admits
 * {@code TRUE} or a full-width spelling, which {@code boolean} refuses ([TSON-DATA] §4.2), so such an enum keeps its
 * text.
 *
 * <p>An enum's value is the token in its name type's {@code normalization} form ([TSON-SCHEMA] §5.5), which the body
 * does not carry -- the name type may live in the governing meta -- so {@link #construct(EnumBody, Normalization)}
 * takes the form linking recorded ({@code Entry.enumForm}), and {@link #construct(EnumBody)} keeps the text as
 * written.
 */
public final class EnumTypeConstructor extends AtomTypeConstructor<EnumBody, EnumTypeConstructor.EnumBodyAtom<?>> {

    @SuppressWarnings("unchecked") // the class of every EnumBodyAtom, whatever its natural type
    private static final Class<EnumBodyAtom<?>> ATOM = (Class<EnumBodyAtom<?>>) (Class<?>) EnumBodyAtom.class;

    /**
     * {@code boolean}'s other reads and writes, all handles: its {@code boolean}, which a lambda would box, and its
     * {@code String}, which an {@link EnumAtom} reads naturally, so no registration on the family's builder can offer
     * it to one class alone.
     */
    private static final AtomMethods<EnumBodyAtom<?>> METHODS;

    static {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        MethodType slice = MethodType.methodType(void.class, BooleanAtom.class, CharSequence.class, int.class,
                int.class);
        try {
            MethodHandle writeBoolean = MethodHandles.dropArguments(MethodHandles.publicLookup()
                    .findVirtual(StringBuilder.class, "append", MethodType.methodType(StringBuilder.class,
                            boolean.class)).asType(MethodType.methodType(void.class, StringBuilder.class,
                            boolean.class)), 0, BooleanAtom.class);
            METHODS = AtomMethods.stated(ATOM).atom(EnumAtom.class, String.class)
                    .atom(BooleanAtom.class, Boolean.class)
                    .reads(BooleanAtom.class, lookup.findVirtual(BooleanAtom.class, "value",
                            slice.dropParameterTypes(0, 1).changeReturnType(boolean.class)))
                    .reads(BooleanAtom.class, lookup.findStatic(BooleanAtom.class, "asGiven",
                            slice.changeReturnType(String.class)))
                    .writes(BooleanAtom.class, writeBoolean)
                    .writes(BooleanAtom.class, lookup.findStatic(BooleanAtom.class, "asGiven",
                            MethodType.methodType(void.class, BooleanAtom.class, StringBuilder.class, String.class)));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private EnumTypeConstructor(AtomMethods<EnumBodyAtom<?>> methods) {
        super(EnumBody.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<EnumBody, EnumBodyAtom<?>> builder() {
        return builder(METHODS, EnumTypeConstructor::new);
    }

    /** {@code definition}'s members matched as written. */
    @Override
    public EnumBodyAtom<?> construct(EnumBody definition) {
        return construct(definition, Normalization.NONE);
    }

    /** {@code definition}'s members matched in {@code form}, its name type's. */
    public EnumBodyAtom<?> construct(EnumBody definition, Normalization form) {
        Objects.requireNonNull(form, "form");
        if (isBoolean(definition.members(), form)) {
            return new BooleanAtom(definition, methods());
        }
        return new EnumAtom(definition, form, methods());
    }

    private static boolean isBoolean(List<String> members, Normalization form) {
        return members.size() == 2 && members.contains("true") && members.contains("false")
                && (form == Normalization.NONE || form == Normalization.NFC || form == Normalization.NFD);
    }

    /** An enum's atom, of either kind: what a registered read or write is handed. */
    public abstract static sealed class EnumBodyAtom<T> extends RuntimeAtom<EnumBody, T>
            permits EnumAtom, BooleanAtom {

        EnumBodyAtom(EnumBody definition, AtomMethods<?> methods) {
            super(definition, methods);
        }

        @Override
        public AtomCarriage carriage() {
            return AtomCarriage.ANY;
        }
    }

    /** An enum's atom: a member's text, in the name type's form. */
    public static final class EnumAtom extends EnumBodyAtom<String> {

        private final Normalization form;

        private EnumAtom(EnumBody definition, Normalization form, AtomMethods<?> methods) {
            this.form = form;
            super(definition, methods);
        }

        /** The form members are matched and values held in. */
        public Normalization normalization() {
            return form;
        }

        /**
         * Each member is put into the form as it is compared, and the two compare in NFC, the floor no text comparison
         * goes below ([TSON-SCHEMA] §5.5): neither step allocates for a member or a value already in it.
         */
        @Override
        public String read(CharSequence written, int begin, int end) {
            String text = written.subSequence(begin, end).toString();
            String value = form.apply(text);
            String compared = Unicode.nfc(value);
            List<String> members = definition().members();
            for (String member : members) {
                if (Unicode.nfc(form.apply(member)).equals(compared)) {
                    return value;
                }
            }
            throw new AtomValidationException(TextRefusal.subject(text, value, form)
                    + " is not a member of this enum -- expected one of " + members,
                    "one of (" + String.join(", ", members) + ")");
        }

        /** The member as it is, judged by nothing. */
        @Override
        public void write(StringBuilder sink, String value) {
            sink.append(value);
        }

        /** A value is in the form, and is then judged as a read of it is. */
        @Override
        public void validate(String value) {
            TextTypeConstructor.inForm(form, value);
            read(value);
        }

        /** No comparison goes below NFC ([TSON-SCHEMA] §5.5), whatever the form. */
        @Override
        protected Object key(String value) {
            return Unicode.nfc(value);
        }
    }

    /**
     * {@code boolean}'s atom: {@code true} and {@code false} only, lowercase ([TSON-DATA] §4.2), anything else a value
     * the type does not admit rather than a parse failure, as an enum refuses a label.
     */
    public static final class BooleanAtom extends EnumBodyAtom<Boolean> {

        private BooleanAtom(EnumBody definition, AtomMethods<?> methods) {
            super(definition, methods);
        }

        @Override
        public Boolean read(CharSequence text, int begin, int end) {
            return value(text, begin, end);
        }

        /** Compared in place, so no read copies its text. */
        private boolean value(CharSequence text, int begin, int end) {
            if (is("true", text, begin, end)) {
                return true;
            }
            if (is("false", text, begin, end)) {
                return false;
            }
            throw new AtomValidationException(
                    Quote.of(text, begin, end) + " is not a member of boolean -- expected one of [true, false]",
                    "one of (true, false)");
        }

        private static boolean is(String word, CharSequence text, int begin, int end) {
            if (end - begin != word.length()) {
                return false;
            }
            for (int i = 0; i < word.length(); i++) {
                if (text.charAt(begin + i) != word.charAt(i)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public void write(StringBuilder sink, Boolean value) {
            sink.append(value.booleanValue());
        }

        /** The text as given, once it reads: a {@code String} holds what the document wrote. */
        private static String asGiven(BooleanAtom atom, CharSequence text, int begin, int end) {
            atom.value(text, begin, end);
            return text.subSequence(begin, end).toString();
        }

        private static void asGiven(BooleanAtom atom, StringBuilder sink, String text) {
            atom.read(text);
            sink.append(text);
        }
    }
}
