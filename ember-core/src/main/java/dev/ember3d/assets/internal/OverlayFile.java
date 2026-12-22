package dev.ember3d.assets.internal;

import com.badlogic.gdx.files.FileHandle;
import java.io.ByteArrayInputStream;
import java.io.InputStream;

/** A file with content from memory in the place of one on disk, which may not exist (F3-108). */
final class OverlayFile extends FileHandle {

    private final byte[] content;

    OverlayFile(FileHandle place, byte[] content) {
        super(place.file(), place.type());
        this.content = content;
    }

    @Override
    public InputStream read() {
        return new ByteArrayInputStream(content);
    }

    @Override
    public boolean exists() {
        return true;
    }

    @Override
    public boolean isDirectory() {
        return false;
    }

    @Override
    public long length() {
        return content.length;
    }
}
