package dev.ember3d.devtools.internal.editor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The files of the Open panel in groups (F3-125): by kind, then by the folders they are in, then by the first word of
 * their names. Draws nothing itself.
 */
final class OpenTree {

    /** So many files whose names begin with the same word are a group. */
    static final int LEAST_BY_NAME = 3;

    /** The kinds of files, in the order they are shown. */
    enum Kind {
        MAP("Maps", "map."), PREFAB("Prefabs", "prefab."), MATERIAL("Materials", "material."),
        ENVIRONMENT("Environments", "env."), TILE_MAP("Tile maps", "tilemap."), TILE_SET("Tile sets", "tileset."),
        DUNGEON("Dungeons", "dungeon."), TERRAIN("Terrain", "terrain."), LAND("Lands", "land."),
        SHADER("Shaders", "shader."), EFFECT("Effects", "effect."), TRAIL("Trails and beams", "trail."),
        MODEL("Models", "model.");

        final String title;
        final String prefix;

        Kind(String title, String prefix) {
            this.title = title;
            this.prefix = prefix;
        }
    }

    /** @param path the file below the assets folder, with {@code /} */
    record Entry(String id, Kind kind, String path) {

        /** The ID without what its group says already. */
        String label() {
            return id.startsWith(kind.prefix) ? id.substring(kind.prefix.length()) : id;
        }

        private String folder() {
            int end = path.lastIndexOf('/');
            return end < 0 ? "" : path.substring(0, end);
        }

        private String word() {
            return label().split("[.\\-]", 2)[0];
        }
    }

    /**
     * A line that opens.
     *
     * @param key names it for ImGui and for what the user opened and closed; always the same for the same group
     * @param count its files, with those of the groups in it
     */
    record Group(String key, String title, List<Group> groups, List<Entry> files, int count) {
    }

    private OpenTree() {
    }

    /**
     * @param byName whether names that begin alike make groups
     * @param filter a part of the IDs to show, in any case; empty for all
     */
    static List<Group> of(List<Entry> entries, boolean byName, String filter) {
        String wanted = filter.trim().toLowerCase(Locale.ROOT);
        List<Group> out = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            List<Entry> all = entries.stream().filter(e -> e.kind() == kind)
                    .sorted(Comparator.comparing(Entry::id)).toList();
            // The shared folder and the words come from all files, so that a filter moves nothing.
            Group group = group(kind.title, kind.title, all, sharedFolder(all), byName, wanted);
            if (group.count() > 0) {
                out.add(group);
            }
        }
        return out;
    }

    private static Group group(String key, String title, List<Entry> all, String folder, boolean byName,
            String wanted) {
        Map<String, List<Entry>> folders = new TreeMap<>();
        Map<String, List<Entry>> words = new TreeMap<>();
        for (Entry e : all) {
            if (e.folder().equals(folder)) {
                words.computeIfAbsent(e.word(), w -> new ArrayList<>()).add(e);
            } else {
                String below = folder.isEmpty() ? e.folder() : e.folder().substring(folder.length() + 1);
                folders.computeIfAbsent(below.split("/", 2)[0], f -> new ArrayList<>()).add(e);
            }
        }
        List<Group> groups = new ArrayList<>();
        folders.forEach((name, files) -> add(groups, group(key + "/" + name, name, files,
                folder.isEmpty() ? name : folder + "/" + name, byName, wanted)));
        List<Entry> alone = new ArrayList<>();
        words.forEach((word, files) -> {
            List<Entry> shown = files.stream().filter(e -> e.id().toLowerCase(Locale.ROOT).contains(wanted)).toList();
            if (byName && files.size() >= LEAST_BY_NAME && files.size() < all.size()) {
                add(groups, new Group(key + ":" + word, word, List.of(), shown, shown.size()));
            } else {
                alone.addAll(shown);
            }
        });
        alone.sort(Comparator.comparing(Entry::id));
        return new Group(key, title, groups, alone, alone.size() + groups.stream().mapToInt(Group::count).sum());
    }

    private static void add(List<Group> groups, Group group) {
        if (group.count() > 0) {
            groups.add(group);
        }
    }

    /** The deepest folder that all the files are in. */
    private static String sharedFolder(List<Entry> all) {
        String shared = all.isEmpty() ? "" : all.get(0).folder();
        for (Entry e : all) {
            while (!shared.isEmpty() && !(e.folder() + "/").startsWith(shared + "/")) {
                shared = shared.contains("/") ? shared.substring(0, shared.lastIndexOf('/')) : "";
            }
        }
        return shared;
    }
}
