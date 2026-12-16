package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;

/**
 * Marks an entity made by level loading (F3-021): the level asset and the glTF node or map object (F3-057) it came
 * from, and the node's
 * custom properties (its glTF {@code extras}) as compact JSON text, for systems that read properties the loader does
 * not use itself ({@code collider}, {@code trigger}, {@code socket}, game-specific keys). Plain data.
 */
@PublicApi
public final class LevelNode {

    /** The manifest ID of the model asset or map it is from; things of a map's base name the base. */
    public String level;
    /** The name of the glTF node or map object. */
    public String node;
    /** The node's custom properties as a JSON object, {@code "{}"} when it has none. */
    public String properties = "{}";
    /** For {@link Level#of}; null for a marker made by a game, and after the level was unloaded. */
    Level owner;

    /** An empty marker; for the component registry. */
    public LevelNode() {
    }

    public LevelNode(String level, String node, String properties) {
        this.level = level;
        this.node = node;
        this.properties = properties;
    }
}
