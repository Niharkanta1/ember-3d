package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import dev.ember3d.HeadlessGdx;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Grey pictures of the manifest are read in colour; colour pictures, atlases and fonts are left alone (F3-077). */
class GreyTextureTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "tex.grey", "path": "textures/grey.png", "type": "texture", "group": "g" },
              { "id": "tex.grey-alpha", "path": "textures/grey-alpha.png", "type": "texture", "group": "g" },
              { "id": "tex.colour", "path": "square.png", "type": "texture", "group": "g" },
              { "id": "atlas.sheet", "path": "sheet.atlas", "type": "atlas", "group": "g" }
            ] }
            """;

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    private static int at(ByteBuffer pixels, int index) {
        return pixels.get(index) & 0xff;
    }

    @Test
    void anAlphaPictureBecomesGreyInRgb() {
        Pixmap grey = new Pixmap(2, 2, Pixmap.Format.Alpha);
        ByteBuffer in = grey.getPixels();
        for (int i = 0; i < 4; i++) {
            in.put(i, (byte) (60 * i));
        }

        Pixmap out = ColourTextures.inColour(grey);

        assertThat(out.getFormat()).isEqualTo(Pixmap.Format.RGB888);
        ByteBuffer p = out.getPixels();
        for (int i = 0; i < 4; i++) {
            assertThat(new int[] {at(p, i * 3), at(p, i * 3 + 1), at(p, i * 3 + 2)}).as("pixel " + i)
                    .containsExactly(60 * i, 60 * i, 60 * i);
        }
        out.dispose();
    }

    @Test
    void greyWithAlphaKeepsItsAlpha() {
        Pixmap grey = new Pixmap(2, 1, Pixmap.Format.LuminanceAlpha);
        ByteBuffer in = grey.getPixels();
        in.put(0, (byte) 200).put(1, (byte) 50).put(2, (byte) 10).put(3, (byte) 255);

        Pixmap out = ColourTextures.inColour(grey);

        assertThat(out.getFormat()).isEqualTo(Pixmap.Format.RGBA8888);
        ByteBuffer p = out.getPixels();
        assertThat(new int[] {at(p, 0), at(p, 1), at(p, 2), at(p, 3)}).containsExactly(200, 200, 200, 50);
        assertThat(new int[] {at(p, 4), at(p, 5), at(p, 6), at(p, 7)}).containsExactly(10, 10, 10, 255);
        out.dispose();
    }

    @Test
    void colourPicturesAreLeftAsTheyAre() {
        for (Pixmap.Format format : new Pixmap.Format[] {Pixmap.Format.RGB888, Pixmap.Format.RGBA8888}) {
            Pixmap colour = new Pixmap(2, 2, format);
            assertThat(ColourTextures.inColour(colour)).isSameAs(colour);
            colour.dispose();
        }
    }

    @Test
    void theManifestsGreyFilesAreReadInColourAndNothingElseChanges() {
        GdxAssets assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test"), RESOLVER);
        try {
            assets.loadGroup("g").finish();

            TextureData grey = assets.get("tex.grey", Texture.class).getTextureData();
            assertThat(grey).isInstanceOf(ColourTextures.ColourData.class);
            assertThat(grey.getFormat()).isEqualTo(Pixmap.Format.RGB888);
            assertThat(grey.isManaged()).as("read again after a lost context").isTrue();
            assertThat(assets.get("tex.grey-alpha", Texture.class).getTextureData().getFormat())
                    .isEqualTo(Pixmap.Format.RGBA8888);
            assertThat(assets.get("tex.colour", Texture.class).getTextureData().getFormat())
                    .isNotIn(Pixmap.Format.Alpha, Pixmap.Format.LuminanceAlpha);
            Texture page = assets.get("atlas.sheet", TextureAtlas.class).getTextures().first();
            assertThat(page.getTextureData()).as("atlas pages are not material textures")
                    .isNotInstanceOf(ColourTextures.ColourData.class);
        } finally {
            assets.dispose();
        }
    }

    @Test
    void theFilesValuesReachTheUploadAndCanBeReadAgain() {
        ColourTextures.ColourData data = new ColourTextures.ColourData(RESOLVER.resolve("textures/grey.png"), false);
        for (int round = 0; round < 2; round++) {   // the second time as after a lost GL context
            data.prepare();
            Pixmap pixels = data.consumePixmap();
            assertThat(pixels.getFormat()).isEqualTo(Pixmap.Format.RGB888);
            ByteBuffer p = pixels.getPixels();
            for (int i = 0; i < 16; i++) {
                assertThat(new int[] {at(p, i * 3), at(p, i * 3 + 1), at(p, i * 3 + 2)}).as("pixel " + i)
                        .containsExactly(16 * i, 16 * i, 16 * i);
            }
            pixels.dispose();
        }
    }
}
