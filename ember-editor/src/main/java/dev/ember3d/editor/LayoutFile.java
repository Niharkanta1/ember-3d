package dev.ember3d.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Where the panels stand, in ImGui's own form behind a line with a version (F3-118). */
final class LayoutFile {

    /** Goes up when the standard layout changes so much that old ones no longer fit. */
    static final int VERSION = 1;
    private static final String HEAD = "; Ember3D editor layout ";

    private final Path file;

    LayoutFile(Path file) {
        this.file = file;
    }

    /** The layout for {@code ImGui.loadIniSettingsFromMemory}, or null for the standard one. */
    String read() {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        String text;
        try {
            text = Files.readString(file);
        } catch (IOException e) {
            SetAside.broken(file, e.toString());
            return null;
        }
        String problem = problem(text);
        if (problem != null) {
            SetAside.broken(file, problem);
            return null;
        }
        return text.startsWith(HEAD + VERSION + "\n") ? text : null;   // another version: the panels are others
    }

    void write(String ini) {
        SetAside.write(file, HEAD + VERSION + "\n" + ini);
    }

    /** What is wrong with the text, or null: every line is a heading or has a value. */
    private static String problem(String text) {
        if (!text.startsWith(HEAD)) {
            return "it does not begin with \"" + HEAD.trim() + "\"";
        }
        int number = 0;
        for (String line : text.split("\r?\n")) {
            number++;
            if (!line.isBlank() && !line.startsWith(";") && !line.matches("\\[[^]]+]\\[.*]")
                    && !line.matches("[\\w ]+=.*")) {
                return "line " + number;
            }
        }
        return text.contains("[Docking]") ? null : "it has no docked panels";
    }
}
