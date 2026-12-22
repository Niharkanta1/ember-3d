package dev.ember3d.render;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Materials and shaders (F3-011), from {@code renderer.materials()}. Built-in shaders need no manifest entry:
 * {@code ember.pbr}, {@code ember.toon}, {@code ember.unlit} and {@code ember.emissive}.
 */
@PublicApi
public interface Materials {

    /**
     * The shared material of a {@code material} asset; its group must be loaded. Changes affect every model that uses
     * it. Looked up once per call; keep the result rather than calling this every frame.
     *
     * @throws IllegalArgumentException for an unknown ID or an invalid file (with every problem)
     */
    Material get(String materialId);

    /**
     * Uses other content than the file's for a {@code material} asset, on every model that has it, for the editor's
     * unsaved changes (F3-107). It is read as the file would be and lasts until {@code null}, which brings the file's
     * back. Materials from {@link #get} are to be asked for again.
     *
     * @throws IllegalArgumentException for an unknown ID or content that is no valid material (with every problem);
     *     nothing changes then
     */
    void preview(String materialId, JsonValue content);

    /** The IDs of the shaders a material can use: the engine's own and the loaded {@code shader} assets. */
    java.util.List<String> shaders();

    /**
     * A new material of a shader with the shader's defaults. The caller owns it and calls {@link #destroy}. It holds
     * no GL objects. ({@code Model.material} takes asset IDs, so models cannot use it yet.)
     *
     * @throws IllegalArgumentException for an unknown shader ID (with the closest IDs)
     */
    Material create(String shaderId);

    /**
     * Destroys a material from {@link #create}.
     *
     * @throws IllegalArgumentException for an asset material
     */
    void destroy(Material material);

    /**
     * Compiles the shader variants the world's models need now, instead of on their first frame: one compile per
     * variant not compiled yet (milliseconds each). Call it behind a loading screen. Needs OpenGL; does nothing
     * without it.
     */
    void warmUp(World world);

    /**
     * One line per shader drawn so far (F3-020, dev tools): its ID and compiled variants, the shader drawn instead
     * when the quality tier needs a fallback, and the first line of a problem; then the post effects. Sorted by ID.
     * Returns {@code out}.
     */
    java.util.List<String> shaderReport(java.util.List<String> out);
}
