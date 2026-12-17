package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;

/** Small blurred copies of the sky's pictures, which give fog the colour of the sky behind it (F3-073). */
final class SkyBlurs implements Disposable {

    private static final class Blur {
        SkyPicture of;
        int[] from;
        Pixmap pixels;
        Texture texture;

        void dispose() {
            texture.dispose();
            pixels.dispose();
        }
    }

    private final Array<Blur> blurs = new Array<>(false, 4);

    /** Makes the copies this look needs and drops the others. */
    void prepare(EnvironmentStage.Look look) {
        for (int i = blurs.size - 1; i >= 0; i--) {
            Blur b = blurs.get(i);
            boolean used = false;
            for (int j = 0; j < look.pictureCount; j++) {
                used |= look.pictures[j] == b.of && b.from == b.of.small;
            }
            if (!used) {
                b.dispose();
                blurs.removeIndex(i);
            }
        }
        for (int j = 0; j < look.pictureCount; j++) {
            SkyPicture p = look.pictures[j];
            if (p.small != null && of(p) == null) {
                blurs.add(make(p));
            }
        }
    }

    /** The copy, or null when there is none. */
    Texture of(SkyPicture picture) {
        for (int i = 0; i < blurs.size; i++) {
            if (blurs.get(i).of == picture) {
                return blurs.get(i).texture;
            }
        }
        return null;
    }

    private static Blur make(SkyPicture p) {
        Blur b = new Blur();
        b.of = p;
        b.from = p.small;
        b.pixels = new Pixmap(SkyPicture.SMALL_WIDTH, SkyPicture.SMALL_HEIGHT, Pixmap.Format.RGB888);
        for (int i = 0; i < p.small.length; i++) {
            b.pixels.drawPixel(i % SkyPicture.SMALL_WIDTH, i / SkyPicture.SMALL_WIDTH, p.small[i]);
        }
        b.texture = new Texture(new PixmapTextureData(b.pixels, null, false, false, true));
        b.texture.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.ClampToEdge);
        b.texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return b;
    }

    @Override
    public void dispose() {
        for (Blur b : blurs) {
            b.dispose();
        }
        blurs.clear();
    }
}
