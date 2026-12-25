package dev.ember3d.render.internal;

import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.MultisampleTextures;

/** What the graphics settings say about edges and lens effects (F3-158), for the chains of all views. */
final class PostSettings {

    /** Samples of a pixel: 1, 2 or 4. */
    int samples = 1;
    /** Edges are smoothed in the finished picture. */
    boolean fxaa;
    /** The player wants {@code ember.focus} and {@code ember.motion} where a game uses them. */
    boolean depthOfField = true;
    boolean motionBlur;
    /** Null where the platform has none: there is one sample then. */
    MultisampleTextures textures;

    void take(GraphicsSettings s) {
        samples = s.samples;
        fxaa = s.fxaa;
        depthOfField = s.depthOfField;
        motionBlur = s.motionBlur;
    }

    boolean allows(String shader) {
        return shader.equals(PostChain.FOCUS) ? depthOfField : !shader.equals(PostChain.MOTION) || motionBlur;
    }
}
