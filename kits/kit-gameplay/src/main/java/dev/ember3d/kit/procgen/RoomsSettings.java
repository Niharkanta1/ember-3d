package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * How {@link Rooms} plays (F3-041): the player's team (others than it and 0 are hostile), how far inside a room the
 * player must be to have entered it, and the distances at which doors open and keys are picked up, in metres; the key
 * pickup prefab.
 */
@PublicApi
public record RoomsSettings(int playerTeam, float enterInset, float openDistance, float pickupDistance,
        String keyPrefab) {

    public RoomsSettings {
        if (playerTeam == 0) {
            throw new IllegalArgumentException("playerTeam must not be 0 (team 0 is for props)");
        }
        if (!(enterInset >= 0f)) {
            throw new IllegalArgumentException("enterInset must not be negative (was " + enterInset + ")");
        }
        if (!(openDistance > 0f)) {
            throw new IllegalArgumentException("openDistance must be above 0 (was " + openDistance + ")");
        }
        if (!(pickupDistance > 0f)) {
            throw new IllegalArgumentException("pickupDistance must be above 0 (was " + pickupDistance + ")");
        }
        if (keyPrefab == null || keyPrefab.isBlank()) {
            throw new IllegalArgumentException("keyPrefab must name a prefab");
        }
    }

    /** Team 1, 1.5 m inset, doors open at 2.5 m, keys picked up at 1.2 m. */
    public static RoomsSettings defaults(String keyPrefab) {
        return new RoomsSettings(1, 1.5f, 2.5f, 1.2f, keyPrefab);
    }
}
