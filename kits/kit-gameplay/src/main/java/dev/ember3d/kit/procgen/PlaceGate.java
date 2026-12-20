package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;

/**
 * A way into a hand-made place (F3-090): the side of its footprint and how far along it, in metres from the footprint's
 * -X corner (north and south) or -Z corner (east and west). North is +Z, east +X, south -Z and west -X; the area's
 * paths and gate pads meet it there.
 *
 * @param side a {@link RoomGrid} side: {@link RoomGrid#PLUS_Z} and so on
 */
@PublicApi
public record PlaceGate(int side, float offset) {

    private static final String[] NAMES = {"north", "east", "south", "west"};

    /** "north", "east", "south" or "west". */
    public String sideName() {
        return NAMES[side];
    }

    /** The side named {@code name} ("north" or "+Z", and so on), or -1. */
    static int side(String name) {
        return switch (name) {
            case "north", "+Z" -> RoomGrid.PLUS_Z;
            case "east", "+X" -> RoomGrid.PLUS_X;
            case "south", "-Z" -> RoomGrid.MINUS_Z;
            case "west", "-X" -> RoomGrid.MINUS_X;
            default -> -1;
        };
    }
}
