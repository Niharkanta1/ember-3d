package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * Makes textures that hold several samples of each pixel, which libGDX has no call for (F3-158). The desktop launcher
 * gives one to {@code EngineConfig.multisample}; games need not know about it.
 */
@PublicApi
@FunctionalInterface
public interface MultisampleTextures {

    /** Gives the texture that is bound to {@code GL_TEXTURE_2D_MULTISAMPLE} its memory. */
    void allocate(int samples, int format, int width, int height);
}
