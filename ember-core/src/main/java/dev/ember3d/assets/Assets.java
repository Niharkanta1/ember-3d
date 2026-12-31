package dev.ember3d.assets;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * Assets by logical ID (F-008), available as {@code context.assets()}. IDs, paths, types and groups come from
 * the manifest ({@code manifest.json} at the assets root). The engine loads the {@code global} group at boot;
 * other groups are loaded with {@link #loadGroup(String)} and released with {@link #unloadGroup(String)}.
 * Games never load by path and never dispose assets.
 * <p>
 * A texture of the manifest that is a grey picture is read in colour: a shader finds its grey in red, green and blue
 * and 1 in alpha, or the picture's own alpha for grey with alpha (F3-077).
 */
@PublicApi
public interface Assets {

    /**
     * A loaded asset.
     *
     * @throws IllegalArgumentException for an unknown ID (with the closest IDs) or a wrong type
     * @throws IllegalStateException if the asset's group is not loaded (names the group)
     */
    <T> T get(String id, Class<T> type);

    /**
     * A region: {@code "atlasId/regionName"}, or a texture ID for the whole texture. A missing atlas region
     * returns a magenta region and logs one warning per ID. Results are cached.
     */
    TextureRegion region(String id);

    /**
     * Starts loading a group in the background; the engine advances loading every frame. Loading a group that
     * is already loaded or loading returns its existing load.
     *
     * @throws IllegalArgumentException for an unknown group (lists the known groups)
     * @throws AssetLoadException if required files are missing (lists every missing ID and path)
     */
    AsyncLoad loadGroup(String group);

    /** Releases a group's assets; assets also in another loaded group stay loaded. */
    void unloadGroup(String group);

    /** Whether the asset is loaded (or replaced by its fallback). */
    boolean isLoaded(String id);

    /**
     * Whether the manifest lists this ID, or something made by {@link #createModel} or {@link #createMaterial} has it.
     */
    boolean contains(String id);

    /**
     * Registers a model made from code under {@code id} (F3-078), loaded at once: a {@code Model} component can name
     * it like a model of the manifest, with its material set on the component. Makes one GL mesh; release it with
     * {@link #unload(String)}.
     *
     * @throws IllegalArgumentException if the id is taken (by the manifest or another made model) or the mesh does not
     *     fit its counts
     */
    default void createModel(String id, MeshData mesh) {
        throw new UnsupportedOperationException("these assets cannot make models");
    }

    /**
     * Registers one model made of copies of other models under {@code id} (F3-109), loaded at once: a mesh for each
     * material, so that hundreds of copies are a few draw calls. The copies are baked in; the sources may be used
     * elsewhere and must stay loaded, as their textures are drawn. Release it with {@link #unload(String)}.
     *
     * @param copies at least one
     * @param oneMaterial true when the {@code Model} component names a material for all of it: then the materials of
     *     the copies do not part the meshes
     * @throws IllegalArgumentException if the id is taken, a source is no loaded model or has a skeleton, or nothing
     *     has triangles
     */
    default void createModel(String id, List<ModelCopy> copies, boolean oneMaterial) {
        throw new UnsupportedOperationException("these assets cannot make models");
    }

    /**
     * Registers one model made of several meshes under {@code id} (F3-170), loaded at once, each drawn with its {@link
     * MeshData#material}; the {@code Model} component then names none. It cannot be rewritten. Makes one GL mesh;
     * release it with {@link #unload(String)}.
     *
     * @throws IllegalArgumentException if the id is taken, a mesh does not fit its counts, or together they have more
     *     than 65,536 vertices
     */
    default void createModel(String id, List<MeshData> parts) {
        throw new UnsupportedOperationException("these assets cannot make models");
    }

    /**
     * Rewrites a made model's vertices and indices in its GL mesh; nothing is allocated. Entities that draw the model
     * show the change at once; a {@code Model} component added after the call gets bounds that fit it.
     *
     * @throws IllegalArgumentException if no model was made under {@code id}, or the vertex or index count, or having
     *     texture coordinates, differs from the made one
     */
    default void updateModel(String id, MeshData mesh) {
        throw new UnsupportedOperationException("these assets cannot make models");
    }

    /**
     * Registers a material made from code under {@code id} (F3-113), loaded at once: a {@code Model} component can name
     * it like one of the manifest. Release it with {@link #unload(String)}.
     *
     * @param content what a {@code .material.json} would say; not copied
     * @throws IllegalArgumentException if the id is taken
     */
    default void createMaterial(String id, JsonValue content) {
        throw new UnsupportedOperationException("these assets cannot make materials");
    }

    /**
     * Releases a model made by {@link #createModel}, or a material; its id is free again. Entities that still name it
     * are reported as missing their model.
     *
     * @throws IllegalArgumentException if no model was made under {@code id}
     */
    default void unload(String id) {
        throw new UnsupportedOperationException("these assets cannot make models");
    }

    /** Increases with every {@link #unload}: whoever keeps a model by its id looks again, as the id may be reused. */
    default int unloads() {
        return 0;
    }

    /**
     * Increases with every hot reload (dev builds, F-008). Caches of resolved assets compare it to notice a reload;
     * it stays 0 when nothing is ever reloaded.
     */
    default int generation() {
        return 0;
    }

    /** Every manifest ID, in manifest order (dev tools, F-018). */
    default List<String> ids() {
        return List.of();
    }

    /** The groups the manifest puts an asset in, for {@link #loadGroup}; none if it does not list it. */
    default List<String> groups(String id) {
        return List.of();
    }

    /** The file path of an asset ID, for messages; the ID itself if the manifest does not list it. */
    default String path(String id) {
        return id;
    }

    /**
     * The manifest type of an asset ID ({@code "model"}, {@code "prefab"}, ...), or null if the manifest does not list
     * it (dev tools, F3-055).
     */
    default String type(String id) {
        return null;
    }
}
