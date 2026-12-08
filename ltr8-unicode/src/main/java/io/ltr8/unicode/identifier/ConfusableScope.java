/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.unicode.identifier;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Skeleton distinctness over a set of names: whether two names in one set share a UTS #39
 * {@linkplain Unicode#skeleton skeleton}, and so read alike while differing. A scope is filled a name at a time
 * ({@link #add}), for a reader that meets the names as it goes -- the keys of a map, say -- and can report a pair
 * at the second name's own position; {@link Unicode#confusableScope()} makes one over that version's skeletons, and
 * {@link Unicode#firstCollision} judges a set known whole.
 *
 * <p><b>The set is the caller's, and it is what makes the question decidable.</b> UTS #39's confusable detection
 * is a relation between strings and answers nothing about a single identifier; over a closed set of names -- the
 * fields of one record, the members of one enum -- it answers exactly.
 *
 * <p>Because it is a relation it has no false positives on a lone name: {@code id_пользователя} collides
 * with nothing and passes. That is the property a per-name restriction level ({@link RestrictionLevel}) cannot
 * have.
 */
public final class ConfusableScope {

    /**
     * Up to this many names are compared pairwise rather than through a scope: at most 120 string comparisons,
     * against a map, its table and an entry per name.
     */
    private static final int PAIRWISE = 16;

    private final Map<String, String> bySkeleton = new HashMap<>();

    private final Unicode unicode;

    ConfusableScope(Unicode unicode) {
        this.unicode = unicode;
    }

    /**
     * Adds {@code name}, answering the earlier name it reads alike with, or empty. A name equal to one already
     * added collides with nothing: a repeat is a duplicate, which is another rule's to report.
     */
    public Optional<Collision> add(String name) {
        String previous = bySkeleton.putIfAbsent(unicode.skeleton(name), name);
        return previous == null || previous.equals(name) ? Optional.empty()
                : Optional.of(new Collision(previous, name));
    }

    /**
     * {@link Unicode#firstCollision}. <b>A small scope is compared pairwise.</b> The common scope is one record's
     * field names, a handful, checked once per record read -- and a skeleton is free for a name that maps nothing,
     * which is most of them, so a map built per record was nearly the whole cost of the rule. Pairwise, a record
     * costs one array of its names and their skeletons; past {@link #PAIRWISE} names the map's linear time wins.
     */
    static Optional<Collision> firstCollision(Collection<String> names, Unicode unicode) {
        int size = names.size();
        if (size < 2) {
            if (size == 1) {
                Objects.requireNonNull(names instanceof List<String> list ? list.getFirst() : names.iterator().next(),
                        "names holds null");
            }
            return Optional.empty();
        }
        if (size > PAIRWISE) {
            ConfusableScope scope = new ConfusableScope(unicode);
            for (String name : names) {
                Optional<Collision> collision = scope.add(name);
                if (collision.isPresent()) {
                    return refusal(names, collision.get());
                }
            }
            return Optional.empty();
        }
        // Each name at an even index and its skeleton at the odd one after it: one array per scope.
        String[] seen = new String[2 * size];
        int count = 0;
        for (String name : names) {
            String skeleton = unicode.skeleton(name);
            for (int i = 0; i < count; i += 2) {
                if (seen[i + 1].equals(skeleton) && !seen[i].equals(name)) {
                    return refusal(names, new Collision(seen[i], name));
                }
            }
            seen[count] = name;
            seen[count + 1] = skeleton;
            count += 2;
        }
        return Optional.empty();
    }

    /** The names after a collision are not judged, but a null among them is still the caller's error. */
    private static Optional<Collision> refusal(Collection<String> names, Collision collision) {
        for (String name : names) {
            Objects.requireNonNull(name, "names holds null");
        }
        return Optional.of(collision);
    }

    /**
     * Two names a reader cannot tell apart. {@code first} is the one that appeared earlier, so a message can
     * report the second as the offender and the first as what it collides with.
     */
    public record Collision(String first, String second) {

        public Collision {
            Objects.requireNonNull(first, "first");
            Objects.requireNonNull(second, "second");
        }
    }
}
