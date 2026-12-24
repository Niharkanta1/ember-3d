package dev.ember3d.assets.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.GdxRuntimeException;
import dev.ember3d.core.Log;
import java.nio.IntBuffer;

/**
 * A texture of the manifest that is a {@code .hdr} file (F3-154). Its colours are those of a screen (gamma 2.2) as in
 * any other picture, so that every shader can read it, but they go above 1. A damaged file is logged and becomes one
 * black point, marked {@link #damaged()}.
 */
public final class HdrData implements TextureData {

    private static final Log LOG = Log.get("assets");
    /** What nine bits and a common exponent of five can hold. */
    private static final float MOST = 65408f;

    private final FileHandle file;
    private final boolean strict;
    private HdrFile picture;
    private int width = 1;
    private int height = 1;
    private boolean damaged;

    /** @param strict a damaged file throws, as when a hot reload tries it */
    HdrData(FileHandle file, boolean strict) {
        this.file = file;
        this.strict = strict;
    }

    static boolean is(String path) {
        return path.toLowerCase(java.util.Locale.ROOT).endsWith(".hdr");
    }

    public boolean damaged() {
        return damaged;
    }

    /** The picture; after {@link #prepare} and until the upload. Null for a damaged one. */
    public HdrFile picture() {
        return picture;
    }

    /** Lets go of what {@link #prepare} read. */
    public void forget() {
        picture = null;
        prepared = false;
    }

    private boolean prepared;

    @Override
    public void prepare() {
        damaged = false;
        try {
            picture = HdrFile.read(file.readBytes());
            width = picture.width;
            height = picture.height;
        } catch (HdrFile.Damaged e) {
            String message = file.path() + " cannot be used: " + e.getMessage();
            if (strict) {
                throw new GdxRuntimeException(message);
            }
            LOG.error(message);
            damaged = true;
            picture = null;
            width = 1;
            height = 1;
        }
        prepared = true;
    }

    @Override
    public void consumeCustomData(int target) {
        IntBuffer pixels = BufferUtils.newIntBuffer(width * height);
        for (int y = 0; y < height && picture != null; y++) {
            for (int x = 0; x < width; x++) {
                pixels.put(packed(screen(picture.value(x, y, 0)), screen(picture.value(x, y, 1)),
                        screen(picture.value(x, y, 2))));
            }
        }
        pixels.position(0);
        pixels.limit(width * height);
        Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 4);
        Gdx.gl.glTexImage2D(target, 0, GL30.GL_RGB9_E5, width, height, 0, GL20.GL_RGB,
                GL30.GL_UNSIGNED_INT_5_9_9_9_REV, pixels);
        forget();
    }

    static float screen(float light) {
        return (float) Math.pow(light, 1.0 / 2.2);
    }

    /** Three values in the bits of {@code GL_RGB9_E5}: nine for each, five for the exponent. */
    static int packed(float r, float g, float b) {
        r = Math.min(MOST, r);
        g = Math.min(MOST, g);
        b = Math.min(MOST, b);
        float most = Math.max(r, Math.max(g, b));
        if (!(most > 0f)) {
            return 0;
        }
        int e = Math.max(-16, Math.getExponent(most)) + 1;
        if (Math.round(Math.scalb(most, 9 - e)) == 512) {
            e++;
        }
        return (e + 15) << 27 | Math.round(Math.scalb(b, 9 - e)) << 18 | Math.round(Math.scalb(g, 9 - e)) << 9
                | Math.round(Math.scalb(r, 9 - e));
    }

    @Override
    public TextureDataType getType() {
        return TextureDataType.Custom;
    }

    @Override
    public boolean isPrepared() {
        return prepared;
    }

    @Override
    public Pixmap consumePixmap() {
        throw new GdxRuntimeException("A .hdr picture is no pixmap");
    }

    @Override
    public boolean disposePixmap() {
        return false;
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public Pixmap.Format getFormat() {
        return Pixmap.Format.RGB888;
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
