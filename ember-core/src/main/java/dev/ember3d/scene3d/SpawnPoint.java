package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;

/**
 * A place to spawn something, from a level node with the custom property {@code spawn} (F3-021). The entity's
 * {@code Transform} is the place and facing; {@link Level#spawnPoints(String, com.badlogic.gdx.utils.IntArray)} finds
 * them by tag. Plain data.
 */
@PublicApi
public final class SpawnPoint {

    /** What spawns here, for example {@code "player"} or {@code "enemy"}. */
    public String tag;

    /** A spawn point without a tag; for the component registry. */
    public SpawnPoint() {
    }

    public SpawnPoint(String tag) {
        this.tag = tag;
    }
}
