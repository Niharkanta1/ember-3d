package dev.ember3d.editor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds what a line of the log names, so that a click can open it (F3-118). */
final class LogLinks {

    /**
     * A part of a line that can be clicked: an asset, an object of a map, or a file.
     *
     * @param asset the asset's ID; for an object, its map; null for a file
     * @param object the object's name, or null
     * @param file the file, or null
     * @param line the line of the file, from 1, when it stands after the name; else 0
     */
    record Link(int from, int to, String asset, String object, Path file, int line) {
    }

    /** What there is in the open project. */
    interface Names {
        boolean isAsset(String id);

        /** The file of a name such as {@code Player.java} or {@code maps/yard.map.json}, or null. */
        Path file(String name);
    }

    // object "a name" or object name; or a word that may be an ID or a file; or a whole path with a line after it.
    private static final Pattern PART = Pattern.compile(
            "\\bobject (?:\"([^\"]+)\"|([A-Za-z0-9_][\\w.-]*))"
                    + "|((?:\\b[A-Za-z]:[/\\\\]|(?<![\\w./\\\\:-])/)[^:*?\"<>|]+\\.[a-z]+(?=:\\d)"
                    + "|[A-Za-z0-9_][\\w./\\\\-]*)");
    private static final Pattern LINE = Pattern.compile("\\G:(\\d{1,7})(?!\\d)");

    private LogLinks() {
    }

    static List<Link> find(String line, Names names) {
        List<Link> out = new ArrayList<>();
        String map = null;   // the asset named last: "map.yard, object crate-1"
        Matcher m = PART.matcher(line);
        while (m.find()) {
            int group = m.group(1) != null ? 1 : m.group(2) != null ? 2 : 3;
            String word = m.group(group);
            int end = m.end(group);
            while (group != 1 && !word.isEmpty() && ".-/\\".indexOf(word.charAt(word.length() - 1)) >= 0) {
                word = word.substring(0, word.length() - 1);   // the end of a sentence
                end--;
            }
            if (group != 3) {
                if (map != null) {
                    out.add(new Link(m.start(group), end, map, word, null, 0));
                }
            } else if (names.isAsset(word)) {
                map = word;
                out.add(new Link(m.start(group), end, word, null, null, 0));
            } else if (word.indexOf('.') > 0) {
                Path file = names.file(word);
                if (file != null) {
                    Matcher number = LINE.matcher(line);
                    int at = number.find(end) ? Integer.parseInt(number.group(1)) : 0;
                    out.add(new Link(m.start(group), end, null, null, file, at));
                }
            }
        }
        return out;
    }
}
