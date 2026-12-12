package io.ltr8.http;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A {@link MediaTypeValue} holding a fixed set of media types: where the media type a parse admits is equal to one it
 * holds, it returns that instance, and otherwise the media type {@link MediaType#of} makes. A text matches a held
 * media type exactly where {@link MediaType#equals} would say so of the value a parse builds, so the instance
 * returned is indistinguishable from that value but for its identity: {@code Application/JSON} and
 * {@code text/plain; Charset="UTF-8"} match the held {@code application/json} and {@code text/plain;charset=utf-8}.
 *
 * <p>The text is compared in place, so a match allocates nothing, and a text that matches none allocates what
 * {@link MediaType#parse} does. Immutable, and safe to share between threads.
 */
public final class HeldMediaTypes implements MediaTypeValue<MediaType> {

    /** A match marks each held parameter it has seen in a {@code long}, so that a repeated one is no match. */
    private static final int MAX_PARAMETERS = Long.SIZE;

    /**
     * The media types HTTP APIs and web servers exchange most, each registered with IANA but for
     * {@code text/event-stream}, which the HTML standard defines, and the {@code charset=utf-8} form of
     * {@code application/json}, {@code text/html} and {@code text/plain}.
     */
    public static final HeldMediaTypes COMMON = holding(List.of("application/atom+xml", "application/cbor",
            "application/x-www-form-urlencoded", "application/gzip", "application/json",
            "application/json;charset=utf-8", "application/ld+json", "application/octet-stream", "application/pdf",
            "application/problem+json", "application/problem+xml", "application/protobuf", "application/xhtml+xml",
            "application/xml", "application/yaml", "application/zip", "font/woff2", "image/avif", "image/gif",
            "image/jpeg", "image/png", "image/svg+xml", "image/webp", "multipart/form-data", "multipart/mixed",
            "multipart/related", "text/css", "text/csv", "text/event-stream", "text/html", "text/html;charset=utf-8",
            "text/javascript", "text/markdown", "text/plain", "text/plain;charset=utf-8", "text/xml").stream()
            .map(MediaType::parse).toList());

    private final Set<MediaType> mediaTypes;
    /** Open addressing by the folded {@code type/subtype}, at most half full, so that a probe ends at a null. */
    private final Subtype[] table;
    private final int mask;

    private HeldMediaTypes(Set<MediaType> mediaTypes) {
        this.mediaTypes = Collections.unmodifiableSet(mediaTypes);
        Map<String, List<MediaType>> bySubtype = new LinkedHashMap<>();
        for (MediaType mediaType : mediaTypes) {
            bySubtype.computeIfAbsent(mediaType.type() + "/" + mediaType.subtype(), name -> new ArrayList<>())
                    .add(mediaType);
        }
        int capacity = 2;
        while (capacity < 2 * bySubtype.size()) {
            capacity <<= 1;
        }
        this.table = new Subtype[capacity];
        this.mask = capacity - 1;
        bySubtype.forEach((name, held) -> {
            Subtype subtype = new Subtype(name, held.get(0).type().length(), held);
            int i = subtype.hash & mask;
            while (table[i] != null) {
                i = (i + 1) & mask;
            }
            table[i] = subtype;
        });
    }

    /**
     * The value function holding {@code mediaTypes}; of two equal media types, the first is held.
     *
     * @throws IllegalArgumentException if a media type has more than 64 parameters
     * @throws NullPointerException if {@code mediaTypes} or a media type in it is null
     */
    public static HeldMediaTypes holding(Collection<MediaType> mediaTypes) {
        Set<MediaType> held = new LinkedHashSet<>();
        for (MediaType mediaType : mediaTypes) {
            if (Objects.requireNonNull(mediaType, "a held media type").parameters().size() > MAX_PARAMETERS) {
                throw new IllegalArgumentException(Quoting.quote(mediaType.toString()) + " has more than " + MAX_PARAMETERS
                        + " parameters, the most a held media type may have");
            }
            held.add(mediaType);
        }
        return new HeldMediaTypes(held);
    }

    /** The value function holding {@code mediaTypes}, as {@link #holding(Collection)} takes them. */
    public static HeldMediaTypes holding(MediaType... mediaTypes) {
        return holding(List.of(mediaTypes));
    }

    /** The media types held, in the order given. */
    public Set<MediaType> mediaTypes() {
        return mediaTypes;
    }

    /**
     * {@link MediaType#parse(CharSequence)}, returning the instance held where the media type {@code text} spells is
     * equal to one.
     *
     * @throws MediaTypeSyntaxException if the text is not a media type
     * @throws NullPointerException if {@code text} is null
     */
    public MediaType parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * {@link #parse(CharSequence)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws MediaTypeSyntaxException if the text is not a media type
     * @throws NullPointerException if {@code text} is null
     */
    public MediaType parse(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        // The slash and the subtype's end are the parser's, so that a miss, which would miss again in of, goes to it
        // with MediaType::of.
        int slash = -1;
        int hash = 0;
        int subtypeEnd = from;
        for (; subtypeEnd < to; subtypeEnd++) {
            char c = text.charAt(subtypeEnd);
            if (c == ';' || c == ' ' || c == '\t') {
                break;
            }
            if (c == '/' && slash < 0) {
                slash = subtypeEnd;
            }
            hash = 31 * hash + lower(c);
        }
        if (slash >= 0) {
            MediaType held = held(text, from, to, slash, subtypeEnd, spread(hash));
            if (held != null) {
                return held;
            }
        }
        return MediaTypeParser.ANY.parse(text, from, to, MediaType::of, MediaTypeRefusal.throwing());
    }

    /**
     * The media type held that the components equal, and otherwise {@link MediaType#of} of them. Arguments a parse
     * would not give match nothing held, so {@code MediaType.of} refuses them.
     *
     * @throws IllegalArgumentException if those are not the components of a media type
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    @Override
    public MediaType of(CharSequence text, int from, int to, int slash, int subtypeEnd) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        MediaType held = slash >= from && subtypeEnd > slash && subtypeEnd <= to
                ? held(text, from, to, slash, subtypeEnd, hash(text, from, subtypeEnd)) : null;
        return held != null ? held : MediaType.of(text, from, to, slash, subtypeEnd);
    }

    /**
     * The media type held that the components equal, or null. A match is a media type by construction: the type and
     * subtype equal names held and the parameters are read by RFC 9110's grammar, so {@link #parse} returns a match
     * without the parser's judgement, and a text that matches none goes to the parser, whose components are these.
     */
    private MediaType held(CharSequence text, int from, int to, int slash, int subtypeEnd, int hash) {
        for (int i = hash & mask; table[i] != null; i = (i + 1) & mask) {
            Subtype subtype = table[i];
            if (subtype.hash == hash && subtype.typeLength == slash - from
                    && MediaTypeParser.isFolded(text, from, subtypeEnd, subtype.name)) {
                for (Held held : subtype.held) {
                    if (held.hasParameters(text, subtypeEnd, to)) {
                        return held.mediaType;
                    }
                }
                return null;
            }
        }
        return null;
    }

    /** The hash of the text over {@code [from, to)} with ASCII's capitals folded, spread over the low bits. */
    private static int hash(CharSequence text, int from, int to) {
        int hash = 0;
        for (int i = from; i < to; i++) {
            hash = 31 * hash + lower(text.charAt(i));
        }
        return spread(hash);
    }

    private static int spread(int hash) {
        return hash ^ (hash >>> 16);
    }

    private static char lower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    /**
     * A {@code type/subtype} held, with each media type held of it, so that the name is compared once however many
     * parameter sets are held for it.
     */
    private static final class Subtype {

        final String name;
        final int typeLength;
        final int hash;
        final Held[] held;

        Subtype(String name, int typeLength, List<MediaType> mediaTypes) {
            this.name = name;
            this.typeLength = typeLength;
            this.hash = HeldMediaTypes.hash(name, 0, name.length());
            this.held = mediaTypes.stream().map(Held::new).toArray(Held[]::new);
        }
    }

    /** A media type held, with its parameters laid out to be compared in place. */
    private static final class Held {

        final MediaType mediaType;
        final String[] names;
        final String[] values;
        /** Whether each value is a token, which alone may stand unquoted. */
        final boolean[] tokens;
        /** Whether each value folds, as {@code charset}'s does. */
        final boolean[] folds;

        Held(MediaType mediaType) {
            this.mediaType = mediaType;
            this.names = mediaType.parameters().keySet().toArray(String[]::new);
            this.values = mediaType.parameters().values().toArray(String[]::new);
            this.tokens = new boolean[names.length];
            this.folds = new boolean[names.length];
            for (int p = 0; p < names.length; p++) {
                tokens[p] = !values[p].isEmpty()
                        && MediaType.tokenEnd(values[p], 0, values[p].length()) == values[p].length();
                folds[p] = names[p].equals("charset");
            }
        }

        /**
         * Whether the parameters over {@code [i, to)} are, by RFC 9110's grammar, exactly this media type's: each
         * name once and without case, each value as held whether a token or quoted, {@code charset}'s without case.
         * Text the grammar refuses is no match, as {@link MediaType#parameters} would refuse it. A held name and an
         * unquoted value are compared where the text's would be read, with no scan for where the text's ends: what
         * follows must be {@code =} or a separator, which no token holds.
         */
        boolean hasParameters(CharSequence text, int i, int to) {
            long seen = 0;
            while (i < to) {
                i = MediaType.skipWhitespace(text, i, to);
                if (i == to || text.charAt(i) != ';') {
                    return false;
                }
                i = MediaType.skipWhitespace(text, i + 1, to);
                if (i == to || text.charAt(i) == ';') {
                    continue;
                }
                int p = nameAt(text, i, to);
                if (p < 0 || (seen & 1L << p) != 0) {
                    return false;
                }
                seen |= 1L << p;
                i = valueEnd(text, i + names[p].length() + 1, to, p);
                if (i < 0) {
                    return false;
                }
            }
            return Long.bitCount(seen) == names.length;
        }

        /** The held parameter whose name, then {@code =}, begins at {@code i}, or -1. */
        private int nameAt(CharSequence text, int i, int to) {
            for (int p = 0; p < names.length; p++) {
                int end = i + names[p].length();
                if (end < to && text.charAt(end) == '=' && MediaTypeParser.isFolded(text, i, end, names[p])) {
                    return p;
                }
            }
            return -1;
        }

        /** Where the value beginning at {@code i} ends, if it is held parameter {@code p}'s, and otherwise -1. */
        private int valueEnd(CharSequence text, int i, int to, int p) {
            String held = values[p];
            boolean fold = folds[p];
            if (i < to && text.charAt(i) == '"') {
                int k = 0;
                int j = i + 1;
                while (j < to) {
                    char c = text.charAt(j);
                    if (c == '"') {
                        return k == held.length() ? j + 1 : -1;
                    }
                    if (c == '\\') {
                        if (j + 1 >= to || !MediaType.isQuotedPairChar(text.charAt(j + 1))) {
                            return -1;
                        }
                        c = text.charAt(j + 1);
                        j += 2;
                    } else if (MediaType.isQdtext(c)) {
                        j++;
                    } else {
                        return -1;
                    }
                    if (k == held.length() || (fold ? lower(c) : c) != held.charAt(k)) {
                        return -1;
                    }
                    k++;
                }
                return -1;
            }
            int end = i + held.length();
            if (!tokens[p] || end > to) {
                return -1;
            }
            for (int j = i; j < end; j++) {
                if ((fold ? lower(text.charAt(j)) : text.charAt(j)) != held.charAt(j - i)) {
                    return -1;
                }
            }
            return end;
        }
    }
}
