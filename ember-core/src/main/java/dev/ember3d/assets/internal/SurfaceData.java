package dev.ember3d.assets.internal;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.GdxRuntimeException;
import dev.ember3d.core.Log;
import java.nio.ByteBuffer;

/**
 * A picture of a {@link TextureSets texture set} (F3-160): where the graphics card knows BC7, the {@link KtxFile} beside it
 * is handed over as it is, else the picture is read, on phones at half its size. A KTX file that was made of another
 * picture is not used.
 */
final class SurfaceData implements TextureData {

    private static final Log LOG = Log.get("assets");
    private static final int SMALL = 4;

    private final FileHandle file;
    private final boolean compressed;
    private KtxFile blocks;
    private Pixmap pixmap;
    private boolean prepared;
    private int width;
    private int height;

    /** @param compressed whether the graphics card reads BC7 and BC5 */
    SurfaceData(FileHandle file, boolean compressed) {
        this.file = file;
        this.compressed = compressed;
    }

    /** Asked on the thread with the graphics card. */
    static boolean cardReadsBlocks() {
        return Gdx.gl30 != null && Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Desktop
                && Gdx.graphics != null && (Gdx.graphics.supportsExtension("GL_ARB_texture_compression_bptc")
                || Gdx.graphics.supportsExtension("GL_EXT_texture_compression_bptc"));
    }

    @Override
    public void prepare() {
        blocks = compressed ? blocks() : null;
        if (blocks != null) {
            width = blocks.width;
            height = blocks.height;
        } else {
            pixmap = ColourTextures.inColour(new Pixmap(file));
            boolean phone = Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android;
            if (phone && pixmap.getWidth() > SMALL && pixmap.getHeight() > SMALL) {
                pixmap = half(pixmap);
            }
            width = pixmap.getWidth();
            height = pixmap.getHeight();
        }
        prepared = true;
    }

    private KtxFile blocks() {
        FileHandle beside = file.sibling(KtxFile.beside(file.name()));
        if (!beside.exists()) {
            return null;
        }
        try {
            KtxFile read = KtxFile.read(beside.readBytes());
            long length = file.length();
            if (length > 0 && read.source != length) {
                LOG.warn(beside.path() + " was made of an older picture and is not used; make it again with"
                        + " gradlew packTextures");
                return null;
            }
            return read;
        } catch (IllegalArgumentException e) {
            LOG.warn(beside.path() + " cannot be used (" + e.getMessage() + "); the picture is read instead");
            return null;
        }
    }

    static Pixmap half(Pixmap picture) {
        Pixmap out = new Pixmap(picture.getWidth() / 2, picture.getHeight() / 2, picture.getFormat());
        out.setBlending(Pixmap.Blending.None);
        out.setFilter(Pixmap.Filter.BiLinear);
        out.drawPixmap(picture, 0, 0, picture.getWidth(), picture.getHeight(), 0, 0, out.getWidth(), out.getHeight());
        picture.dispose();
        return out;
    }

    @Override
    public void consumeCustomData(int target) {
        for (int i = 0; i < blocks.levels.size(); i++) {
            byte[] level = blocks.levels.get(i);
            ByteBuffer data = BufferUtils.newByteBuffer(level.length);
            data.put(level).flip();
            Gdx.gl.glCompressedTexImage2D(target, i, blocks.format, Math.max(1, width >> i), Math.max(1, height >> i),
                    0, level.length, data);
        }
        blocks = null;
        prepared = false;
    }

    @Override
    public TextureDataType getType() {
        return blocks != null ? TextureDataType.Custom : TextureDataType.Pixmap;
    }

    @Override
    public boolean isPrepared() {
        return prepared;
    }

    @Override
    public Pixmap consumePixmap() {
        if (pixmap == null) {
            throw new GdxRuntimeException("Call prepare() before calling consumePixmap()");
        }
        Pixmap out = pixmap;
        pixmap = null;
        prepared = false;
        return out;
    }

    @Override
    public boolean disposePixmap() {
        return true;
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
        return pixmap == null ? Pixmap.Format.RGBA8888 : pixmap.getFormat();
    }

    @Override
    public boolean useMipMaps() {
        return true;
    }

    @Override
    public boolean isManaged() {
        return true;
    }

    /** The parameters every such picture is loaded with. */
    static int anisotropy() {
        return Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Desktop ? 8 : 2;
    }

}
