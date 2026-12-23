package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.render.GroundShade;
import java.nio.ByteBuffer;

/** The renderer's {@link GroundShade}: eases what is shown towards the cells and keeps it in a texture of one byte. */
final class ShadePicture implements GroundShade, TextureData, Disposable {

    static final int MOST = 1024;
    /** The picture changes this often at most: easing is slow enough. */
    private static final float EVERY = 0.05f;
    private static final int GL_R8 = 0x8229;
    private static final int GL_RED = 0x1903;

    float x;
    float z;
    float cell = 1f;
    private int width;
    private int depth;
    private ByteBuffer cells;
    private ByteBuffer shown;
    private float fade = 0.6f;
    private float waited;
    private boolean moving;
    private boolean dirty;
    private boolean active;
    private boolean fresh;
    private Texture texture;

    @Override
    public void set(float x, float z, int width, int depth, float cell) {
        if (width <= 0 || depth <= 0 || width > MOST || depth > MOST || !(cell > 0f)) {
            throw new IllegalArgumentException("a ground shade needs 1 to " + MOST + " cells each way and a cell above "
                    + "0 (was " + width + " x " + depth + ", " + cell + " m)");
        }
        if (width != this.width || depth != this.depth) {
            dispose();
            cells = BufferUtils.newByteBuffer(width * depth);
            shown = BufferUtils.newByteBuffer(width * depth);
        }
        this.x = x;
        this.z = z;
        this.width = width;
        this.depth = depth;
        this.cell = cell;
        for (int i = 0; i < width * depth; i++) {
            cells.put(i, (byte) 255);
            shown.put(i, (byte) 255);
        }
        moving = false;
        dirty = true;
        active = true;
        fresh = true;
    }

    @Override
    public ByteBuffer cells() {
        if (!active) {
            throw new IllegalStateException("call set first");
        }
        return cells;
    }

    @Override
    public void changed() {
        moving = active;
    }

    @Override
    public void setFadeSeconds(float seconds) {
        fade = Math.max(0f, seconds);
    }

    @Override
    public void finish() {
        if (active) {
            advanceBy(255);
            moving = false;
        }
    }

    @Override
    public void clear() {
        active = false;
    }

    @Override
    public boolean active() {
        return active;
    }

    /** Another world is drawn: off, unless its scene has set it since the last frame, while it was entered. */
    void worldChanged() {
        if (!fresh) {
            clear();
        }
    }

    /** Eases for one frame. */
    void advance(float delta) {
        fresh = false;
        if (!active || !moving) {
            return;
        }
        waited += delta;
        if (waited < EVERY && fade > 0f) {
            return;
        }
        int step = fade <= 0f ? 255 : Math.max(1, Math.min(255, Math.round(waited / fade * 255f)));
        waited = 0f;
        moving = advanceBy(step);
    }

    /** Whether some are not there yet. */
    private boolean advanceBy(int step) {
        boolean left = false;
        for (int i = 0, n = width * depth; i < n; i++) {
            int to = cells.get(i) & 255;
            int now = shown.get(i) & 255;
            if (to != now) {
                now = to > now ? Math.min(to, now + step) : Math.max(to, now - step);
                shown.put(i, (byte) now);
                left |= now != to;
                dirty = true;
            }
        }
        return left;
    }

    /** What is shown of a cell, 0 to 255 (tests). */
    int shown(int index) {
        return shown.get(index) & 255;
    }

    float sizeX() {
        return width * cell;
    }

    float sizeZ() {
        return depth * cell;
    }

    /** The texture with this frame's picture; needs GL. */
    Texture texture() {
        if (texture == null) {
            texture = new Texture(this);
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            texture.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
            dirty = false;
        } else if (dirty) {
            dirty = false;
            texture.bind();
            shown.position(0);
            Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1);
            Gdx.gl.glTexSubImage2D(GL20.GL_TEXTURE_2D, 0, 0, 0, width, depth, GL_RED, GL20.GL_UNSIGNED_BYTE, shown);
            Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 4);
        }
        return texture;
    }

    @Override
    public void dispose() {
        if (texture != null) {
            texture.dispose();
            texture = null;
        }
    }

    @Override
    public TextureDataType getType() {
        return TextureDataType.Custom;
    }

    @Override
    public boolean isPrepared() {
        return true;
    }

    @Override
    public void prepare() {
    }

    @Override
    public Pixmap consumePixmap() {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean disposePixmap() {
        return false;
    }

    @Override
    public void consumeCustomData(int target) {
        shown.position(0);
        Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1);
        Gdx.gl.glTexImage2D(target, 0, GL_R8, width, depth, 0, GL_RED, GL20.GL_UNSIGNED_BYTE, shown);
        Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 4);
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return depth;
    }

    @Override
    public Pixmap.Format getFormat() {
        return Pixmap.Format.Alpha;
    }

    @Override
    public boolean useMipMaps() {
        return false;
    }

    @Override
    public boolean isManaged() {
        return true;
    }
}
