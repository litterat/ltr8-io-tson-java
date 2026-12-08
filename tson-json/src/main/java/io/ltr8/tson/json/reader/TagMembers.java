package io.ltr8.tson.json.reader;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.json.JsonReadContext;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.json.stream.JsonEvent;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.MapBody;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.Top;

import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.identifier.Unicode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [TSON-JSON] §3.2's three annotation members -- {@code $import}, {@code $type}, {@code $value} -- and the peek that
 * asks which of them lead an object. They are the only member names the encoding gives a meaning: any other name,
 * {@code $}-initial or not, is a record's field name or a map's key, so a translated record's {@code $ref} is an
 * ordinary member.
 *
 * <p><b>The spec calls the construct an "annotation object" (§3.3) and this class does not</b>, naming it for the
 * tag its members carry, because in this codebase {@code Annotation} means an {@code @name} annotation and nothing
 * else -- two dozen types say so, from the {@code io.ltr8.bind.annotation} package through {@code Annotations}, {@code
 * TsonAnnotation} and the {@code AnnotationStart}/{@code AnnotationEnd} events. Those have no JSON carrier at all:
 * §4.3 declines one for v1 and makes encoding a value that carries them an encode error. A class named for §3.3
 * would be the one place the word meant something else, so it is named for the tag and cites §3.3 throughout.
 *
 * <p>What §3.3 defines is the JSON carrier for a type annotation, and at the top of the document for its binding,
 * the list of schemas it imports -- what TSON text attaches beside a value or writes as {@code !!import}s in its
 * header, and JSON has no beside or header for.
 *
 * <p>Two forms. The <b>wrapper</b> is an object whose members are these three only, with {@code $value} present
 * -- {@code {"$type": "age", "$value": 42}} -- and carries an annotation for a value of any shape. The
 * <b>inline</b> form lets {@code $import} and {@code $type} stand beside a record's own when the selected type reads the
 * value as a record, and {@code $value} is missing: {@code {"$type": "employee", "name": "Ada"}}.
 *
 * <p><b>The selectors lead, so a peek at the opening members answers the question.</b> §3.3 puts {@code
 * $import} first where present and {@code $type} after it, and §6.1.5 puts a sealed position's discriminators
 * next. {@link #lead} reads those members and no others, rewinding so the read that follows sees a stream
 * nothing has touched -- what it holds is bounded by the schema, never by the document (§10.1). A valid
 * wrapper's only members are the annotation members, so its {@code $value} directly follows them, and the peek
 * sees it there; a {@code $value} anywhere else is an extra member of an invalid object, which whoever reads
 * the object refuses. A selector's value is held only when it is a scalar: one that is not stops the peek,
 * so a sender cannot make it hold an arbitrary value. A leading {@code $import} stops the peek too: it stands at the
 * top of the document alone, so every value position that meets one refuses the object and needs nothing past it.
 */
final class TagMembers {

    /** §3.2's closed set: the names this encoding gives a meaning, and there is no fourth. */
    static final String TYPE = "$type";
    static final String VALUE = "$value";
    static final String IMPORT = "$import";
    static final List<String> MEMBERS = List.of(IMPORT, TYPE, VALUE);

    private TagMembers() {
    }

    /**
     * What an object's leading members say about it.
     *
     * @param imports   whether {@code $import} leads -- the document's binding (§3.4), refused at every value position
     * @param typed     whether a {@code $type} member leads, whatever its value
     * @param type      that member's string content, or null where it is missing or not a string
     * @param wrapper   whether {@code $value} follows the annotation members -- §3.3's wrapper form
     * @param selectors the scalar value of each requested member found leading after the annotation members, by
     *                  NFC name; a requested member not among them is missing here
     */
    record Lead(boolean imports, boolean typed, String type, boolean wrapper, Map<String, JsonEvent> selectors) {

        static final Lead NONE = new Lead(false, false, null, false, Map.of());

        /** Whether the object leads with a annotation member -- §3.3's recognition test, and §8.3.1's. */
        boolean present() {
            return imports || typed || wrapper;
        }
    }

    /** The leading annotation members of the object at {@code ctx}'s cursor, which must be an {@code ObjectStart}. */
    static Lead lead(JsonReadContext ctx) {
        return lead(ctx, Set.of(), Normalization.NFC);
    }

    /**
     * {@link #lead}, additionally capturing the members named in {@code wanted} where they lead after the
     * annotation members, in any order among themselves -- a sealed position's discriminators (§6.1.5).
     *
     * <p>Nothing is reported from here: a peek is a question, and what a wrong answer means depends on the
     * position that asked. The names in {@code wanted} are in {@code form}, the base's name form (§5.5), and a
     * member's name is put into it after NFC, as every member-name comparison in this encoding is ([TSON-DATA]
     * §2.5); the selectors come back keyed in that form.
     */
    static Lead lead(JsonReadContext ctx, Set<String> wanted, Normalization form) {
        return JsonReadContext.lookingAhead(ctx, ahead -> readLead(ahead, wanted, form));
    }

    private static Lead readLead(JsonReadContext ctx, Set<String> wanted, Normalization form) {
        if (!(ctx.next() instanceof JsonEvent.ObjectStart)) {
            return Lead.NONE;
        }
        JsonEvent event = ctx.next();
        if (named(event, IMPORT)) {
            return new Lead(true, false, null, false, Map.of());
        }
        boolean typed = false;
        String type = null;
        if (named(event, TYPE)) {
            typed = true;
            type = ctx.peek() instanceof JsonEvent.StringValue string ? string.value() : null;
            if (!skipScalar(ctx)) {
                return new Lead(false, true, null, false, Map.of());
            }
            event = ctx.next();
        }
        if (named(event, VALUE)) {
            return new Lead(false, typed, type, true, Map.of());
        }
        Map<String, JsonEvent> selectors = wanted.isEmpty() ? Map.of() : new LinkedHashMap<>();
        while (selectors.size() < wanted.size() && event instanceof JsonEvent.MemberName member) {
            String name = form.apply(Unicode.nfc(member.name()));
            JsonEvent value = ctx.peek();
            if (!wanted.contains(name) || selectors.containsKey(name) || !isScalar(value)) {
                break;
            }
            selectors.put(name, value);
            ctx.next();
            event = ctx.next();
        }
        return new Lead(false, typed, type, false, selectors);
    }

    private static boolean named(JsonEvent event, String name) {
        return event instanceof JsonEvent.MemberName member && name.equals(member.name());
    }

    /** Steps past a scalar member value, answering false -- and consuming nothing -- where it is not one. */
    private static boolean skipScalar(JsonReadContext ctx) {
        if (!isScalar(ctx.peek())) {
            return false;
        }
        ctx.next();
        return true;
    }

    private static boolean isScalar(JsonEvent event) {
        return event instanceof JsonEvent.StringValue || event instanceof JsonEvent.NumberValue
                || event instanceof JsonEvent.BooleanValue || event instanceof JsonEvent.NullValue;
    }

    /**
     * §3.3's wrapper form, read: the annotated value is the {@code $value} member, read at {@code target} --
     * the reader for whatever {@code $type} selected. "In wrapper form, any member other than the three
     * annotation members is a resolver error -- the wrapper is apparatus, not a record, and admits nothing
     * else."
     *
     * <p>Member order carries no meaning here either (§6.1.6), so this walks the object rather than assuming
     * {@code $value} last, and reads the value where it is found.
     *
     * <p>Shared by every position that can be tagged -- a record under subsumption (§6.1.5) and a choice
     * variant (§8.1) -- because the wrapper is one form and a second reading of it is a second chance to
     * disagree about what it admits. Returns what {@code target} produced, or null where there was no
     * {@code $value} to read: the wrapper builds nothing of its own, so it serves every mode.
     *
     * @param keyed whether the selected type is map-typed ({@link #keyed(Top)}), so {@code $value}'s members are keys
     */
    static Object readWrapped(JsonReadContext ctx, JsonTypeReader<?> target, boolean keyed) {
        ctx.next();   // ObjectStart
        return walkWrapper(ctx, target, keyed, IMPORT, false, null);
    }

    /**
     * The rest of a wrapper whose leading members have been read and whose {@code $value} name was just
     * consumed: the value, read at {@code target}, and then whatever follows it, which a wrapper admits none of.
     * For a record reader that met {@code $value} straight after its leading {@code $type}, a record being no map.
     */
    static Object readWrappedValue(JsonReadContext ctx, JsonTypeReader<?> target) {
        return walkWrapper(ctx, target, false, null, true, readValue(ctx, target, false));
    }

    /**
     * The wrapper's member loop, from wherever the caller left it.
     *
     * @param next  the leading member that may still come -- {@code $import}, then {@code $type} (§3.3) --
     *              or null once another member has come
     * @param found whether {@code $value} has already been read, {@code value} being what it read
     */
    private static Object walkWrapper(JsonReadContext ctx, JsonTypeReader<?> target, boolean keyed, String next,
                                      boolean found, Object value) {
        while (true) {
            JsonEvent event = ctx.next();
            if (event instanceof JsonEvent.ObjectEnd) {
                if (!found) {
                    ctx.report(Diagnostic.Code.TYPE_MISMATCH,
                            "this is an annotation object in wrapper form and carries no '$value' to annotate",
                            "a '$value' member", "no $value");
                }
                return value;
            }
            if (!(event instanceof JsonEvent.MemberName member)) {
                throw new IllegalStateException("a member name or '}' was due and the stream produced " + event);
            }
            String name = member.name();
            if (VALUE.equals(name)) {
                value = readValue(ctx, target, keyed);
                found = true;
                continue;
            }
            // The leading members were judged before this was reached; one found here, after them, is out of place.
            boolean leading = !found && next != null && (name.equals(next) || TYPE.equals(name));
            next = leading && IMPORT.equals(name) ? TYPE : null;
            if (IMPORT.equals(name) || TYPE.equals(name)) {
                if (!leading) {
                    refuseMisplaced(ctx, name);
                }
            } else {
                ctx.field(member.name()).report(Diagnostic.Code.UNRECOGNIZED_FIELD,
                        "'%s' stands beside '$value' in an annotation object, which is apparatus and not a record "
                                .formatted(member.name()) + "-- it admits '$import', '$type' and '$value' and nothing "
                                + "else (§3.3)", String.join(" | ", MEMBERS), member.name());
            }
            EventSkip.nextValue(ctx.field(member.name()));
        }
    }

    /**
     * A wrapper's {@code $value}, read at {@code target}. It is the annotated value itself and no annotation object
     * (§3.3), so where the selected type is not map-typed an object there leading with an annotation member is
     * refused before {@code target} sees it: the value's type is the wrapper's one {@code $type}, and a second would
     * be a second tag in text, which has none. At a map-typed selection its members are keys (§3.2, §8.3.1).
     */
    private static Object readValue(JsonReadContext ctx, JsonTypeReader<?> target, boolean keyed) {
        JsonReadContext at = ctx.field(VALUE);
        if (!keyed && at.peek() instanceof JsonEvent.ObjectStart) {
            Lead lead = lead(at);
            if (lead.present()) {
                if (lead.imports()) {
                    Tags.refuseScope(at, VALUE, "is the annotated value itself, and no annotation object");
                } else {
                    String member = lead.typed() ? TYPE : VALUE;
                    at.field(member).report(Diagnostic.Code.UNRECOGNIZED_FIELD, "'$value' is the annotated value "
                                    + "itself, and no annotation object: a value's type is written once, in the "
                                    + "wrapper's '$type', which names a subtype directly (§3.3)",
                            "the value, with no annotation member of its own", member);
                }
                EventSkip.nextValue(at);
                return null;
            }
        }
        return target.read(at);
    }

    /**
     * Whether a value of {@code definition} is a map, whose object's members are keys and never annotation members
     * (§3.3): a map, or a namespace type, whose value is the map it describes.
     */
    static boolean keyed(Top definition) {
        return definition instanceof MapBody || definition instanceof NamespaceBody;
    }

    /** {@link #keyed(Top)} of what {@code name} lands on, past its aliases and its extern. */
    static boolean keyed(TsonSchema linked, String name) {
        return AliasChain.landed(linked, name).map(landed -> keyed(landed.definition())).orElse(false);
    }

    /**
     * Whether {@code name} is one of the three: true of {@code $type}, and false of {@code $ref}, which a record
     * whose {@code name_type} admits it declares as any other field.
     */
    static boolean isTagMember(String name) {
        return MEMBERS.contains(name);
    }

    /**
     * Reports an {@code $import} or {@code $type} that does not lead its object (§3.3) -- a resolver error, the
     * selectors having a fixed place so that no decoder holds more than the schema bounds before dispatch.
     */
    static void refuseMisplaced(JsonReadContext ctx, String name) {
        ctx.field(name).report(Diagnostic.Code.UNRECOGNIZED_FIELD,
                "'%s' must lead its object -- '$import' first where present, then '$type' (§3.3) -- and here it "
                        .formatted(name) + "follows another member", "'" + name + "' as a leading member", name);
    }
}
