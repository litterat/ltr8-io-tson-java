package io.ltr8.tson.library;

import io.ltr8.bind.annotation.Typename;

/** A library's own model class, outside the schema model's packages, bound under the entry it declares. */
@Typename(name = "geo.waypoint")
public record Waypoint(long x, long y) {
}
