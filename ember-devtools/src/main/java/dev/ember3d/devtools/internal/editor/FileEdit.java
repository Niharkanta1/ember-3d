package dev.ember3d.devtools.internal.editor;

import dev.ember3d.core.Log;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A change of a document that also writes another file, such as the prefab an object's changes go to (F3-105). Undo
 * writes what was there before, unless something else has changed that file since: then only the document changes.
 */
record FileEdit(Edit change, Path file, String before, String after) implements Edit {

    private static final Log LOG = Log.get("editor");

    @Override
    public void apply() {
        write(before, after);
        change.apply();
    }

    @Override
    public void revert() {
        write(after, before);
        change.revert();
    }

    private void write(String expected, String text) {
        try {
            String now = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
            if (expected.equals(now)) {
                SafeWrite.write(file, text);
            } else if (!text.equals(now)) {
                LOG.warn(file.getFileName() + " was changed by something else since; it stays as it is");
            }
        } catch (IOException e) {
            LOG.error("Cannot write " + file, e);
        }
    }

    @Override
    public String label() {
        return change.label();
    }

    @Override
    public long bytes() {
        return change.bytes() + 2L * (before.length() + after.length());
    }

    @Override
    public boolean changesNothing() {
        return change.changesNothing() && before.equals(after);
    }
}
