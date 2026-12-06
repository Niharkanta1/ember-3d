package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;

/**
 * Marks an entity made by level loading (F3-021): the level asset and the glTF node it came from, and the node's
 * custom properties (its glTF {@code extras}) as compact JSON text, for systems that read properties the loader does
 * not use itself ({@code collider}, {@code trigger}, {@code socket}, game-specific keys). Plain data.
 */
@PublicApi
public final class LevelNode {

    /** The manifest ID of the level's model asset. */
    public String level;
    /** The glTF node's name. */
    public String node;
    /** The node's custom properties as a JSON object, {@code "{}"} when it has none. */
    public String properties = "{}";

    /** An empty marker; for the component registry. */
    public LevelNode() {
    }

    public LevelNode(String level, String node, String properties) {
        this.level = level;
        this.node = node;
        this.properties = properties;
    }
}
