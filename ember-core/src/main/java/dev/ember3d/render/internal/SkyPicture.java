package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.utils.GdxRuntimeException;
import dev.ember3d.assets.internal.HdrData;
import dev.ember3d.assets.internal.HdrFile;
import dev.ember3d.core.Log;

/**
 * A sky's picture (F3-072): a texture all around from top to bottom, and its average colours, which stand in for it
 * when its group is unloaded and give the fog its colour.
 */
final class SkyPicture {

    private static final Log LOG = Log.get("render");
    /** Points looked at in each direction for the averages. */
    private static final int GRID = 64;
    /** The blurred copy's size. */
    static final int SMALL_WIDTH = 64;
    static final int SMALL_HEIGHT = 32;

    final String id;
    /** Degrees; the direction of the picture's middle. */
    final float turn;
    /** Average colours above, at the horizon and below, linear: three times r, g, b. Null until it was loaded. */
    float[] average;
    /** A small blurred copy for fog (F3-073), {@code rrggbbaa}; null until the picture was loaded. */
    int[] small;
    /** The texture of this frame; null while it is not loaded. */
    Texture texture;
    private Texture measured;
    /** Another number for each texture it had, so that what is made of it can follow (F3-154). */
    int version;
    private boolean missingReported;

    SkyPicture(String id, float turn) {
        this.id = id;
        this.turn = turn;
    }

    /** Takes this frame's texture, null when it is not loaded. */
    void use(Texture now) {
        texture = now;
        if (now != null && now == measured && average == DRAWN) {
            texture = null;
            return;
        }
        if (now == null) {
            if (!missingReported) {
                missingReported = true;
                LOG.warn("The sky's picture '" + id + "' is not loaded; the sky is drawn in "
                        + (average == null ? "the clear colour" : "its average colours"));
            }
            return;
        }
        missingReported = false;
        if (now == measured) {
            return;
        }
        measured = now;
        version++;
        if (now.getTextureData() instanceof HdrData hdr) {
            bright(hdr);
            return;
        }
        now.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.ClampToEdge);
        now.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        if (now.getWidth() != 2 * now.getHeight()) {
            LOG.warn("The sky's picture '" + id + "' is " + now.getWidth() + " x " + now.getHeight()
                    + "; a picture all around is twice as wide as high");
        }
        average = read(now.getTextureData());
    }

    /** The sky that is drawn for a damaged file: a day's, linear, as {@link #average}. */
    private static final float[] DRAWN = {0.07f, 0.27f, 0.65f, 0.62f, 0.78f, 0.87f, 0.35f, 0.38f, 0.38f};

    /** The averages and the blurred copy of a file with light brighter than white (F3-154), which is read again. */
    private void bright(HdrData data) {
        if (!data.damaged()) {
            data.prepare();
        }
        HdrFile file = data.picture();
        if (file == null) {
            average = DRAWN;
            small = null;
            texture = null;
            LOG.error("The sky's picture '" + id + "' is damaged; a drawn sky is used in its place");
            return;
        }
        Pixmap p = new Pixmap(SMALL_WIDTH * 4, SMALL_HEIGHT * 4, Pixmap.Format.RGBA8888);
        for (int y = 0; y < p.getHeight(); y++) {
            for (int x = 0; x < p.getWidth(); x++) {
                p.drawPixel(x, y, white(file, x, y, p.getWidth(), p.getHeight()));
            }
        }
        data.forget();
        small = blurred(p);
        average = averages(p);
        p.dispose();
    }

    /** The mean of up to 16 points of the file, cut off at white: the sun would make all the fog glare. */
    private static int white(HdrFile file, int x, int y, int width, int height) {
        float r = 0f;
        float g = 0f;
        float b = 0f;
        for (int i = 0; i < 16; i++) {
            int fx = Math.min(file.width - 1, (int) ((x + (i % 4 + 0.5f) / 4f) * file.width / width));
            int fy = Math.min(file.height - 1, (int) ((y + (i / 4 + 0.5f) / 4f) * file.height / height));
            r += Math.min(1f, file.value(fx, fy, 0));
            g += Math.min(1f, file.value(fx, fy, 1));
            b += Math.min(1f, file.value(fx, fy, 2));
        }
        return part(r * 4) << 24 | part(g * 4) << 16 | part(b * 4) << 8 | 255;
    }

    private float[] read(TextureData data) {
        try {
            if (data.getType() == TextureData.TextureDataType.Pixmap) {
                if (!data.isPrepared()) {
                    data.prepare();
                }
                Pixmap pixels = data.consumePixmap();
                try {
                    small = blurred(pixels);
                    return averages(pixels);
                } finally {
                    if (data.disposePixmap()) {
                        pixels.dispose();
                    }
                }
            }
        } catch (GdxRuntimeException e) {
            LOG.warn("The sky's picture '" + id + "' cannot be read again for its average colours: " + e.getMessage());
        }
        return average != null ? average : new float[] {0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f};
    }

    /** The picture at {@link #SMALL_WIDTH} x {@link #SMALL_HEIGHT}; each point is the average of 64 around it. */
    static int[] blurred(Pixmap p) {
        int[] out = new int[SMALL_WIDTH * SMALL_HEIGHT];
        for (int i = 0; i < out.length; i++) {
            double r = 0;
            double g = 0;
            double b = 0;
            for (int s = 0; s < 64; s++) {   // twice as wide and high as the point itself
                float u = (i % SMALL_WIDTH + (s % 8 - 3) / 4f) / SMALL_WIDTH;
                float v = (i / SMALL_WIDTH + (s / 8 - 3) / 4f) / SMALL_HEIGHT;
                int x = Math.floorMod((int) Math.floor(u * p.getWidth()), p.getWidth());
                int y = Math.max(0, Math.min(p.getHeight() - 1, (int) (v * p.getHeight())));
                int c = p.getPixel(x, y);
                r += EnvironmentFile.linear((c >>> 24) / 255f);
                g += EnvironmentFile.linear((c >>> 16 & 255) / 255f);
                b += EnvironmentFile.linear((c >>> 8 & 255) / 255f);
            }
            out[i] = part(r) << 24 | part(g) << 16 | part(b) << 8 | 255;
        }
        return out;
    }

    private static int part(double sum) {
        return Math.min(255, Math.round(EnvironmentFile.screen((float) (sum / 64)) * 255f));
    }

    /** The averages of the upper and lower quarter, and of the rows within 8 degrees of the middle. */
    static float[] averages(Pixmap p) {
        float[] out = new float[9];
        rows(p, 0f, 0.25f, out, 0);
        rows(p, 0.5f - 8f / 180f, 0.5f + 8f / 180f, out, 3);
        rows(p, 0.75f, 1f, out, 6);
        return out;
    }

    private static void rows(Pixmap p, float from, float to, float[] out, int at) {
        double r = 0;
        double g = 0;
        double b = 0;
        for (int j = 0; j < GRID / 4; j++) {
            int y = Math.min(p.getHeight() - 1,
                    (int) ((from + (to - from) * (j + 0.5f) / (GRID / 4f)) * p.getHeight()));
            for (int i = 0; i < GRID; i++) {
                int c = p.getPixel((int) ((i + 0.5f) / GRID * p.getWidth()), y);
                r += EnvironmentFile.linear((c >>> 24) / 255f);
                g += EnvironmentFile.linear((c >>> 16 & 255) / 255f);
                b += EnvironmentFile.linear((c >>> 8 & 255) / 255f);
            }
        }
        double n = GRID * (GRID / 4);
        out[at] = (float) (r / n);
        out[at + 1] = (float) (g / n);
        out[at + 2] = (float) (b / n);
    }
}
