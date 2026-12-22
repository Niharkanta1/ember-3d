package dev.ember3d.assets;

import dev.ember3d.core.PublicApi;

/**
 * Files that are read in place of those in {@code EngineConfig.assetsDir} (F3-108): the editor plays maps with changes
 * that are not saved. Dev builds only. It may be asked by the thread that loads assets.
 */
@PublicApi
public interface AssetOverlay {

    /** The content to use for a file, by its path relative to the assets folder with '/'; null: as it is on disk. */
    byte[] read(String path);
}
