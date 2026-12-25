package dev.ember3d.assets.internal;

import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.assets.loaders.TextureLoader;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.utils.GdxRuntimeException;
import java.nio.ByteBuffer;

/**
 * Textures of the manifest read in colour (F3-077). libGDX loads an 8-bit grey PNG as an {@code Alpha} picture and a
 * grey one with alpha as {@code LuminanceAlpha}; a shader reading red then gets 0. Here such a picture is turned into
 * RGB (grey) or RGBA (grey and its alpha) before the upload, so a shader reads the grey in red, green and blue and 1 in
 * alpha. Colour pictures are left as they are. Fonts and atlases load their pages without {@link Parameter} and are
 * not touched.
 */
final class ColourTextures {

    private ColourTextures() {
    }

    /** Marks a texture of the manifest; its loader reads it in colour. */
    static final class Parameter extends TextureLoader.TextureParameter {
        /** A damaged .hdr file throws instead of being logged (F3-154). */
        boolean strict;
        /** The graphics card reads BC7 and BC5 (F3-160). */
        boolean blocks;
    }

    /** libGDX's texture loader, which for a {@link Parameter} reads the file through {@link ColourData}. */
    static final class Loader extends TextureLoader {

        Loader(FileHandleResolver resolver) {
            super(resolver);
        }

        @Override
        public void loadAsync(AssetManager manager, String fileName, FileHandle file, TextureParameter parameter) {
            if (parameter instanceof Parameter) {
                parameter.textureData = TextureSets.use(fileName) != null
                        ? new SurfaceData(file, ((Parameter) parameter).blocks)   // F3-160
                        : HdrData.is(fileName) ? new HdrData(file, ((Parameter) parameter).strict)
                        : new ColourData(file, parameter.genMipMaps);
            }
            super.loadAsync(manager, fileName, file, parameter);
        }

        @Override
        public Texture loadSync(AssetManager manager, String fileName, FileHandle file, TextureParameter parameter) {
            Texture out = super.loadSync(manager, fileName, file, parameter);
            if (parameter instanceof Parameter && TextureSets.use(fileName) != null) {
                out.setAnisotropicFilter(SurfaceData.anisotropy());
            }
            return out;
        }
    }

    /**
     * A picture file read as a texture in colour. It is managed: after a lost GL context (Android) the file is read and
     * turned again, so no copy of the pixels is kept.
     */
    static final class ColourData implements TextureData {
        private final FileHandle file;
        private final boolean mipMaps;
        private Pixmap pixmap;
        private int width;
        private int height;
        private Pixmap.Format format;

        ColourData(FileHandle file, boolean mipMaps) {
            this.file = file;
            this.mipMaps = mipMaps;
        }

        @Override
        public TextureDataType getType() {
            return TextureDataType.Pixmap;
        }

        @Override
        public boolean isPrepared() {
            return pixmap != null;
        }

        @Override
        public void prepare() {
            if (pixmap != null) {
                throw new GdxRuntimeException("Already prepared");
            }
            pixmap = inColour(new Pixmap(file));
            width = pixmap.getWidth();
            height = pixmap.getHeight();
            format = pixmap.getFormat();
        }

        @Override
        public Pixmap consumePixmap() {
            if (pixmap == null) {
                throw new GdxRuntimeException("Call prepare() before calling consumePixmap()");
            }
            Pixmap out = pixmap;
            pixmap = null;
            return out;
        }

        @Override
        public boolean disposePixmap() {
            return true;
        }

        @Override
        public void consumeCustomData(int target) {
            throw new GdxRuntimeException("A picture file is not custom data");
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
            return format;
        }

        @Override
        public boolean useMipMaps() {
            return mipMaps;
        }

        @Override
        public boolean isManaged() {
            return true;
        }
    }

    /**
     * The picture with grey in red, green and blue: an {@code Alpha} picture becomes RGB888, a {@code LuminanceAlpha}
     * one RGBA8888 with its alpha; others are returned as they are. A turned picture replaces (and disposes) the given
     * one.
     */
    static Pixmap inColour(Pixmap picture) {
        Pixmap.Format from = picture.getFormat();
        if (from != Pixmap.Format.Alpha && from != Pixmap.Format.LuminanceAlpha) {
            return picture;
        }
        boolean alpha = from == Pixmap.Format.LuminanceAlpha;
        int count = picture.getWidth() * picture.getHeight();
        Pixmap out = new Pixmap(picture.getWidth(), picture.getHeight(),
                alpha ? Pixmap.Format.RGBA8888 : Pixmap.Format.RGB888);
        ByteBuffer in = picture.getPixels();
        ByteBuffer to = out.getPixels();
        in.position(0);
        to.position(0);
        for (int i = 0; i < count; i++) {
            byte grey = in.get();
            to.put(grey).put(grey).put(grey);
            if (alpha) {
                to.put(in.get());
            }
        }
        in.position(0);
        to.position(0);
        picture.dispose();
        return out;
    }
}
