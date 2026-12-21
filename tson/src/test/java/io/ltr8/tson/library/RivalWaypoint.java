package io.ltr8.tson.library;

import io.ltr8.bind.annotation.Typename;

/** A second class declaring {@link Waypoint}'s name. */
@Typename(name = "geo.waypoint")
public record RivalWaypoint(long x, long y) {
}
