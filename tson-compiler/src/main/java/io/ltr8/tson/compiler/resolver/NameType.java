package io.ltr8.tson.compiler.resolver;

import io.ltr8.tson.schema.KernelNames;
import io.ltr8.unicode.identifier.IdentifierProfile;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.schema.EntryFacts;

import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.FieldRole;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;

import io.ltr8.tson.schema.unicode.TextFamily;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.schema.meta.TypeRef;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Where an entry's {@code name_type} resolves, and whether what it resolves to may stand there: an enum's, which its
 * members are values of ([TSON-SCHEMA] §7.4), and a record's, which its field names are values of ([TSON-SCHEMA] §5.2).
 * A value the entry's constructor wrote resolves where that constructor is declared, whose closure is in the schema's
 * -- so {@code !enum [A B]} names the kernel's {@code meta.identifier}, as does a record that says nothing, a name no
 * schema reaching the kernel may redeclare; one an author wrote resolves in the schema's own namespace first. Shared
 * by the linker's enum and field name checks.
 *
 * <p><b>What may stand there is the slot's kind's to say</b> ([TSON-SCHEMA] §4.2). The kernel types both slots
 * {@code meta.identifier_ref}, the names of the types built with {@code identifier_type}, and {@link #admits} reads that
 * kind off the constructor the entry is built with -- the {@code name_type} field's own type -- and asks {@link
 * KindMembers} whether the referent is a member. The resolution above is the store and the kind the judgment: the
 * referent is found first, and the kind refuses the one found. Where the slot's kind is out of reach -- a schema
 * assembled by hand whose closure holds no kernel -- the kernel's {@code meta.identifier_ref} is what the slot is typed
 * by in every schema this library loads, and its {@code of} is used.
 */
public final class NameType {

    private static final String NAME_TYPE = "name_type";

    /** The {@code of} of the kernel's {@code meta.identifier_ref}, for a slot whose own kind is out of reach. */
    private static final String IDENTIFIER_TYPE = KernelNames.of(KernelNames.UNICODE, "identifier_type");

    private NameType() {
    }

    /** The name type's value, and the namespace its own names resolve in. */
    public record Resolved(Top definition, Function<String, Top> lookup) {
    }

    /**
     * {@code entry}'s name type, given the constructor its value applies (an enum's decides whether its {@code
     * name_type} is the constructor's pin), and two lookups, the schema's own namespace and the one holding the
     * constructor -- the same namespace, from the linker. Empty for a body that is neither an enum nor a record, open
     * or closed, and for a {@code name_type} that resolves in neither namespace.
     */
    public static Optional<Resolved> of(Top entry, Optional<String> constructor, Function<String, Top> local,
                                        Function<String, Top> structure) {
        if (entry instanceof EnumBody body) {
            return ofEnum(constructor, body, local, structure);
        }
        return entry instanceof RecordBody record ? ofRecord(record.nameType(), local, structure) : Optional.empty();
    }

    /**
     * The profile {@code entry}'s names are judged under by [TSON-DATA] §8.2's per-name rules: its name type's, whose
     * added characters -- a {@code start_add}, a {@code continue_add}, a {@code medial} -- are the profile's own.
     * Empty where the type resolves to nothing or is not a member of the slot's kind, each refused on its own.
     */
    public static Optional<IdentifierProfile> profile(Top entry, Optional<String> constructor,
                                                      Function<String, Top> local, Function<String, Top> structure) {
        return of(entry, constructor, local, structure)
                .filter(type -> admits(entry, constructor, type, local, structure))
                .map(type -> type.definition() instanceof IdentifierType identifiers ? identifiers.profile() : null);
    }

    /**
     * Whether {@code type}, {@code entry}'s resolved name type, is a member of the kind its {@code name_type} slot
     * is typed by -- read off {@code constructor}, the one {@code entry}'s value applies: {@code meta.identifier_ref}
     * for both of the kernel's slots. A referent that resolved to nothing is no member. The referent's own
     * constructor is its body's ({@link EntryFacts#constructorOf}), the resolved value being all a name type is
     * resolved to here.
     */
    public static boolean admits(Top entry, Optional<String> constructor, Resolved type, Function<String, Top> local,
                                 Function<String, Top> structure) {
        if (type.definition() == null) {
            return false;
        }
        String of = slotKind(entry, constructor, local, structure).map(reference -> reference.of().name())
                .orElse(IDENTIFIER_TYPE);
        return KindMembers.isMember(type.definition(), EntryFacts.constructorOf(type.definition()), of,
                type.lookup(), structure);
    }

    /**
     * The kind {@code entry}'s {@code name_type} slot is typed by: the {@code name_type} field of the constructor
     * {@code entry}'s value applies -- read in {@code structure} first, then {@code local}; the linker hands both the
     * schema's one namespace. Empty where no such constructor or kind is in reach.
     */
    private static Optional<RefBody> slotKind(Top entry, Optional<String> constructor, Function<String, Top> local,
                                              Function<String, Top> structure) {
        Function<String, Top> constructors = fallingBackTo(structure, local);
        Optional<String> head = constructor.or(() -> Optional.of(EntryFacts.constructorOf(entry)));
        return head.flatMap(name -> slotKindOf(constructors.apply(AliasChain.terminal(name, constructors)),
                constructors));
    }

    private static Optional<RefBody> slotKindOf(Top constructor, Function<String, Top> constructors) {
        if (!(constructor instanceof RecordBody record)) {
            return Optional.empty();
        }
        return Optional.ofNullable(record.fields().get(NAME_TYPE))
                .flatMap(RecordField::ownType)
                .<Top>flatMap(type -> switch (type) {
                    case TypeRef name -> Optional.ofNullable(
                            constructors.apply(AliasChain.terminal(name.name(), constructors)));
                    // A reference written in place, `meta.ref<…>`, is the kind itself.
                    case TypeInline inline -> Optional.of(inline.of());
                })
                .filter(RefBody.class::isInstance)
                .map(RefBody.class::cast);
    }

    /**
     * The form {@code enumeration} matches its members in: its name type's {@code normalization}
     * ([TSON-SCHEMA] §5.5). {@code NONE} for a body that is not an enum, a type that resolves to nothing, or one
     * that is no identifier family -- each refused or reported on its own.
     */
    public static Normalization form(Top enumeration, Optional<String> constructor, Function<String, Top> local,
                                     Function<String, Top> structure) {
        if (!(enumeration instanceof EnumBody)) {
            return Normalization.NONE;
        }
        return of(enumeration, constructor, local, structure)
                .map(type -> type.definition() instanceof TextFamily family
                        ? family.normalization()
                        : Normalization.NONE)
                .orElse(Normalization.NONE);
    }

    /**
     * Whether {@code type} is the kernel's {@code meta.identifier} -- an enum's default and a record's -- whose names
     * a refusal calls identifiers, where it names any other type, the author's own.
     */
    public static boolean isIdentifier(Resolved type, Function<String, Top> structure) {
        return type.definition() != null
                && type.definition() == structure.apply(AliasChain.terminal(EnumBody.IDENTIFIER, structure));
    }

    /**
     * Why {@code type}'s {@code normalization} cannot judge names, or empty when it can. Names are compared in a
     * form that implies NFC: under one that does not, two canonically equivalent spellings are two names that
     * render alike, the confusion §8.2's rules exist to refuse, and no reader could match a document's name to a
     * declared one without choosing a form the type never stated. {@code NONE} implies none; {@code ASCII_CASEFOLD}
     * implies NFC only of ASCII text, so it names a type whose every character is ASCII -- an {@code ASCII} or
     * empty base, and additions within ASCII.
     */
    public static Optional<String> formRefusal(IdentifierType type) {
        return switch (type.normalization()) {
            case NONE -> Optional.of("its normalization is NONE, under which two canonically equivalent spellings "
                    + "are two names; a name type's form implies NFC");
            case ASCII_CASEFOLD -> asciiOnly(type) ? Optional.empty() : Optional.of("its normalization is "
                    + "ASCII_CASEFOLD, which leaves text beyond ASCII unnormalized, and its profile admits such text; "
                    + "a name type's form implies NFC -- use NFKC_CASEFOLD, or admit only ASCII "
                    + "('start: ASCII  continue: ASCII')");
            // unicode.normalization offers neither decomposed form, so no schema reaches these; the refusal is the
            // one either would earn.
            case NFD, NFKD -> Optional.of("its normalization is " + type.normalization() + ", a decomposed form, "
                    + "under which no name holding a composite character is in NFC; a name type's form implies NFC");
            case NFC, NFKC, NFKC_CASEFOLD -> Optional.empty();
        };
    }

    /**
     * Why {@code type} cannot type the names a qualified name's segments are matched against -- a record's field
     * names, a namespace's keys -- or empty when it can: the segments are split at {@code .} before any family is
     * consulted ([TSON-SCHEMA] §5.12), so a family admitting U+002E holds names no segment can spell.
     */
    public static Optional<String> dotRefusal(IdentifierType type) {
        return type.profile().isIdentifierCharacter('.') ? Optional.of("its profile admits '.' (U+002E), which "
                + "joins the segments of a qualified name, so a name holding one could not be reached by a reference "
                + "([TSON-SCHEMA] §5.12)") : Optional.empty();
    }

    private static boolean asciiOnly(IdentifierType type) {
        return asciiBase(type.start()) && asciiBase(type.continueBase())
                && Stream.of(type.startAdd(), type.continueAdd(), type.medial())
                        .flatMap(Optional::stream).allMatch(text -> text.chars().allMatch(c -> c < 0x80));
    }

    private static boolean asciiBase(IdentifierProfile.Base base) {
        return base == IdentifierProfile.Base.ASCII || base == IdentifierProfile.Base.NONE;
    }

    private static Optional<Resolved> ofEnum(Optional<String> constructor, EnumBody body,
                                             Function<String, Top> local,
                                             Function<String, Top> structure) {
        if (pinned(constructor, body, fallingBackTo(local, structure)) && structure.apply(body.nameType()) != null) {
            return Optional.of(new Resolved(structure.apply(AliasChain.terminal(body.nameType(), structure)),
                    structure));
        }
        if (local.apply(body.nameType()) != null) {
            return Optional.of(new Resolved(local.apply(AliasChain.terminal(body.nameType(), local)),
                    fallingBackTo(local, structure)));
        }
        return Optional.empty();
    }

    /**
     * A name type the record states was written by its author, so it resolves in the schema's own namespace first,
     * as an enum's does; the absent default is the kernel's {@code meta.identifier}, resolved in the structure first.
     */
    private static Optional<Resolved> ofRecord(Optional<String> nameType, Function<String, Top> local,
                                               Function<String, Top> structure) {
        String name = nameType.orElse(RecordBody.DEFAULT_NAME_TYPE);
        Function<String, Top> first = nameType.isEmpty() ? structure : local;
        Function<String, Top> second = first == structure ? local : structure;
        for (Function<String, Top> namespace : List.of(first, second)) {
            if (namespace.apply(name) != null) {
                Function<String, Top> other = namespace == first ? second : first;
                return Optional.of(new Resolved(namespace.apply(AliasChain.terminal(name, namespace)),
                        fallingBackTo(namespace, other)));
            }
        }
        return Optional.empty();
    }

    /**
     * Whether {@code name_type} is the value the enum's {@code constructor} pins.
     */
    private static boolean pinned(Optional<String> constructor, EnumBody body, Function<String, Top> lookup) {
        return constructor.map(lookup).filter(RecordBody.class::isInstance).map(RecordBody.class::cast)
                .flatMap(record -> Optional.ofNullable(record.fields().get(NAME_TYPE)))
                .filter(field -> field.role() == FieldRole.FIXED)
                .flatMap(RecordField::value)
                .filter(value -> value.text().equals(body.nameType())).isPresent();
    }

    private static Function<String, Top> fallingBackTo(Function<String, Top> primary,
                                                                  Function<String, Top> fallback) {
        return name -> {
            Top found = primary.apply(name);
            return found != null ? found : fallback.apply(name);
        };
    }
}
