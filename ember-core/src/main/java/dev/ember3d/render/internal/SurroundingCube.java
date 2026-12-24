package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.GLTexture;

/** A cube of light with levels that are drawn into (F3-154). Not kept over a lost context: phones have none. */
final class SurroundingCube extends GLTexture {

    final int size;
    final int levels;

    /**
     * @param small three floats of 10 and 11 bits, a half of four half floats
     */
    SurroundingCube(int size, int levels, boolean small) {
        super(GL20.GL_TEXTURE_CUBE_MAP);
        this.size = size;
        this.levels = levels;
        bind();
        for (int level = 0; level < levels; level++) {
            for (int side = 0; side < 6; side++) {
                Gdx.gl.glTexImage2D(GL20.GL_TEXTURE_CUBE_MAP_POSITIVE_X + side, level,
                        small ? GL30.GL_R11F_G11F_B10F : GL30.GL_RGBA16F, size >> level, size >> level, 0,
                        small ? GL20.GL_RGB : GL20.GL_RGBA, GL20.GL_FLOAT, null);
            }
        }
        Gdx.gl.glTexParameteri(glTarget, GL30.GL_TEXTURE_MAX_LEVEL, levels - 1);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_LINEAR_MIPMAP_LINEAR);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_LINEAR);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_S, GL20.GL_CLAMP_TO_EDGE);
        Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_T, GL20.GL_CLAMP_TO_EDGE);
        Gdx.gl.glTexParameteri(glTarget, GL30.GL_TEXTURE_WRAP_R, GL20.GL_CLAMP_TO_EDGE);
    }

    @Override
    public int getWidth() {
        return size;
    }

    @Override
    public int getHeight() {
        return size;
    }

    @Override
    public int getDepth() {
        return 0;
    }

    @Override
    public boolean isManaged() {
        return false;
    }

    @Override
    protected void reload() {
        throw new UnsupportedOperationException("Surroundings are made anew, not loaded");
    }
}
