package dev.ember3d.editor;

/**
 * One entry of a game's manifest, as the asset browser shows it (F3-106).
 *
 * @param path its file, relative to the assets
 * @param type the manifest's type; {@code json} files that hold a prefab or a map are {@code prefab} and {@code map}
 * @param bytes the file's size, or -1 when it is missing
 * @param isPrivate {@code .gitignore} keeps it out of git
 */
record AssetInfo(String id, String path, String type, long bytes, boolean isPrivate) {

    /** The folder of its file, empty for the assets themselves. */
    String folder() {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    boolean isMissing() {
        return bytes < 0;
    }
}
