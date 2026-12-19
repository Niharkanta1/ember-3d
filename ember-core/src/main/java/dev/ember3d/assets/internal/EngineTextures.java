package dev.ember3d.assets.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;

/** Opens the pictures that come with the engine, {@code ember/textures/<name>.png} in its resources (F3-081). */
public final class EngineTextures {

    private EngineTextures() {
    }

    /**
     * Loads the engine's picture {@code name}, filtered linearly. It is read from its file again when Android loses
     * the GL context; the caller disposes it. Needs GL.
     */
    public static Texture load(String name) {
        Texture t = new Texture(Gdx.files.classpath("ember/textures/" + name + ".png"));
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return t;
    }
}
