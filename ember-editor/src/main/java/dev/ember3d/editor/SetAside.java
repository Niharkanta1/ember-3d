package dev.ember3d.editor;

import dev.ember3d.core.Log;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** The editor's own files (F3-118): written whole, and put aside instead of deleted when they cannot be read. */
final class SetAside {

    private static final Log LOG = Log.get("editor");

    private SetAside() {
    }

    /** Renames a file that cannot be used to {@code <name>.broken} and says so in the log. */
    static void broken(Path file, String why) {
        Path aside = file.resolveSibling(file.getFileName() + ".broken");
        try {
            Files.move(file, aside, StandardCopyOption.REPLACE_EXISTING);
            LOG.warn(file + " cannot be used (" + why + "); it is now " + aside.getFileName()
                    + ", and the standard is used");
        } catch (IOException e) {
            LOG.warn(file + " cannot be used (" + why + "); the standard is used");
        }
    }

    /** Writes a file whole or not at all; a failure is only logged, for nothing of the user's work is in these. */
    static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Path part = file.resolveSibling(file.getFileName() + ".part");
            Files.writeString(part, text);
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.warn("Cannot write " + file + ": " + e.getMessage());
        }
    }
}
