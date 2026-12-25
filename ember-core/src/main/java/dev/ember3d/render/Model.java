package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * Shows a glTF model, a manifest asset of type {@code "model"}, at the entity's {@code Transform} (F3-010). Plain
 * data: the engine's world pass draws every entity that has both a {@code Transform} and a {@code Model}, at its world
 * matrix blended between fixed steps.
 *
 * <pre>{@code
 * int crate = world.create();
 * world.add(crate, new Transform());
 * world.add(crate, new Model("model.crate"));
 * }</pre>
 *
 * <p>The model's asset group must be loaded when the entity is drawn. In dev runs a wrong ID fails on the first frame
 * that draws it, naming the entity; release builds log it once and skip the entity. Registered with the engine's
 * component registry, so prefabs can use it: {@code "Model": { "asset": "model.crate" }}.
 *
 * <p>Each part of the model is drawn with a material (F3-011): {@link #material} if set, else the one its glTF
 * material names in {@code extras} ({@code {"ember": {"material": "material.crate"}}}), else a manifest material
 * named {@code material.<glTF material name>}, else the glTF material's own values with the game's default shader
 * ({@code EngineConfig.defaultShader}).
 */
@PublicApi
public final class Model {

    /** The manifest ID of a {@code "model"} asset. Changing it swaps the model on the next frame. */
    public String asset;
    /**
     * Optional: the manifest ID of a {@code "material"} asset used for every part of the model, instead of the
     * materials its glTF file chooses. Changing it takes effect on the next frame.
     */
    public String material;
    /** Whether the model is drawn. Hidden models keep their instance, so showing them again is cheap. */
    public boolean visible = true;
    /**
     * How much of the model is there, from 1 to 0 (F3-161): below 1 it is drawn in that share of its points, so that a
     * character before the camera fades without being sorted; at 0 it is not drawn. Its shadow stays. Not for models
     * that are {@link #instanced} or change between {@code DetailLevels} at the moment.
     */
    public float shown = 1f;
    /**
     * Whether the model may be skipped when its bounds are outside the camera's view or the shadow box (F3-036; on
     * by default). Set it to false for a model whose shader moves its vertices far from its bounds (a waving flag, a
     * sky dome), so it does not vanish at the screen's edge.
     */
    public boolean cull = true;
    /**
     * A colour the model is mixed towards after lighting, for hit flashes (F3-016): alpha is the strength, from 0 (off,
     * the default) to 1 (only the flash colour). Every shader that writes its colour through {@code ember_writeColor}
     * shows it, the built-in ones included; outlines do not. {@code kit.common.HitFlashSystem} sets it from
     * {@code HitFlash}. Read every frame; changing it does not allocate.
     */
    public final Color flash = new Color(1f, 1f, 1f, 0f);
    /**
     * A colour the model's own colours are multiplied by, for teams (F3-143); white (the default) changes nothing. Only
     * parts whose material sets the parameter {@code tinted} to 1 take it on. Read every frame.
     */
    public final Color tint = new Color(1f, 1f, 1f, 1f);
    /**
     * Draws this model together with every other instanced model of the same {@link #asset} and {@link #material}, in
     * one instanced draw per model part (F3-018): for many identical objects such as projectiles. Instanced models do
     * not get their entity's {@code MaterialParams} or {@link #flash}, an {@code Outline}, or their own point and
     * spot lights (they get the sun, ambient light and fog); dev runs log once when one is set anyway. They cast
     * shadows only when the graphics level says so ({@code GraphicsSettings.instancedShadows}, {@code unitShadows}). Each
     * has its own {@link #tint}. A skinned model takes part with a {@code BakedAnimator} (F3-143); without one, or with
     * a material whose shader does not list the feature {@code "instanced"}, it is drawn one entity at a time.
     * Changing it takes effect on the next frame.
     */
    public boolean instanced;
    /**
     * Never moves (F3-159): the engine may join it with others that are fixed and share its material into one mesh for
     * every 16 metres, which spares draw calls. It is picked, hidden and destroyed as any other. One that moves after
     * all is drawn by itself from then on, after a warning. Models that are {@link #instanced}, animated or see-through,
     * and those with a {@code DetailLevels}, {@code MaterialParams} or {@code Outline}, stay by themselves. On {@code
     * LOW_POLY} the lamps that reach a joined mesh are chosen for all of it. Off at start; the editor sets it for models
     * it puts into a map of a semirealistic game.
     */
    public boolean fixed;
    /**
     * Optional: the name of one node of the asset (F3-021). Only that node's own meshes are drawn, without its
     * children, at the entity's transform (the node's own transform in the file is not used). Level loading sets it
     * for every mesh node of a level. Models with a node are drawn one by one, never {@link #instanced}; picking uses
     * the node's box. Null (the default) draws the whole asset. Changing it swaps the model on the next frame.
     */
    public String node;

    /**
     * The render layer, 0 to 31 (F3-123): a {@link RenderView} draws only the layers of its mask, so that a map from
     * above can leave out roofs, or show signs that nothing else does. Shadows do not look at it. 0 at start.
     */
    public int layer;

    /** A model with no asset yet; for the component registry and prefabs. */
    public Model() {
    }

    /** A visible model showing the asset with this manifest ID. */
    public Model(String asset) {
        this.asset = asset;
    }
}
