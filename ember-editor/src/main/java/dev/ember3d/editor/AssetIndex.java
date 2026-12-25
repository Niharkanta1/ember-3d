package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Log;
import dev.ember3d.tools.assets.PrivateFiles;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * A game's assets and where each is used (F3-106), as they were on disk when it was read. It never changes, needs no
 * running game and may be read on any thread.
 */
final class AssetIndex {

    /** Where an ID stands. */
    enum Kind {
        /** A JSON file of the assets; renaming changes it. */
        DATA,
        /** The properties inside a glTF model, which come from Blender. */
        MODEL,
        /** The game's Java code. */
        CODE
    }

    /** @param file relative to the assets, or for code to the project; {@code line} counts from 1 */
    record Use(Kind kind, String file, int line) {
        @Override
        public String toString() {
            return file + (kind == Kind.MODEL ? "" : ":" + line);
        }
    }

    /** A text in quotes in a JSON or Java file. {@code key} is the key it belongs to; null for a key itself. */
    record Quoted(String text, String key, boolean isKey, int start, int line) {
    }

    /** Keys whose texts are names of objects or words for people, not assets. */
    private static final Set<String> NAMES = Set.of("name", "tag", "spawn", "parent", "comment", "to", "clip", "node");
    private static final Log LOG = Log.get("editor");

    private final Path assets;
    private final List<AssetInfo> all = new ArrayList<>();
    private final Map<String, AssetInfo> byId = new LinkedHashMap<>();
    private final Map<String, List<Use>> uses = new HashMap<>();
    private final Set<String> privateFiles;

    private AssetIndex(Path assets, Set<String> privateFiles) {
        this.assets = assets;
        this.privateFiles = privateFiles;
    }

    /**
     * @param project the project's folder, for its Java code; null for none
     * @param shared sources of other modules that the project is made of (F3-168)
     * @throws IOException when the manifest cannot be read
     */
    static AssetIndex read(Path assets, Path project, List<Path> shared) throws IOException {
        JsonValue entries;
        try {
            entries = new JsonReader().parse(Files.readString(assets.resolve("manifest.json"))).get("assets");
        } catch (RuntimeException e) {
            throw new IOException("manifest.json cannot be read: " + e.getMessage(), e);
        }
        List<String> files;
        try (Stream<Path> walk = Files.walk(assets)) {
            files = walk.filter(Files::isRegularFile).map(f -> relative(assets, f)).sorted().toList();
        }
        AssetIndex out = new AssetIndex(assets, PrivateFiles.of(assets, files));
        for (JsonValue e = entries == null ? null : entries.child; e != null; e = e.next) {
            out.add(e.getString("id", ""), e.getString("path", ""), e.getString("type", ""));
        }
        for (String file : files) {
            if (file.equals("manifest.json")) {
                continue;
            }
            try {
                if (file.endsWith(".json")) {
                    out.collect(Kind.DATA, file, Files.readString(assets.resolve(file)));
                } else if (file.endsWith(".gltf")) {
                    out.collect(Kind.MODEL, file, Files.readString(assets.resolve(file)));
                } else if (file.endsWith(".glb")) {
                    out.collect(Kind.MODEL, file, glbText(assets.resolve(file)));
                }
            } catch (IOException e) {
                LOG.warn(file + " was not searched for assets: " + e.getMessage());
            }
        }
        if (project != null) {
            out.collectCode(project, project);
            for (Path folder : shared) {
                if (!folder.startsWith(project) && Files.isDirectory(folder)) {
                    out.collectCode(project, folder);
                }
            }
        }
        return out;
    }

    private void add(String id, String path, String type) {
        Path file = assets.resolve(path);
        long bytes = -1;
        String shown = type;
        try {
            if (Files.isRegularFile(file)) {
                bytes = Files.size(file);
                shown = type.equals("json") ? kindOfJson(file, path) : type;
            }
        } catch (IOException e) {
            LOG.warn(path + " cannot be read: " + e.getMessage());
        }
        AssetInfo info = new AssetInfo(id, path, shown, bytes, privateFiles.contains(path));
        all.add(info);
        byId.put(id, info);
    }

    /** Older games have prefabs and maps as plain JSON. */
    private static String kindOfJson(Path file, String path) throws IOException {
        if (path.endsWith(".map.json")) {
            return "map";
        }
        try {
            JsonValue json = new JsonReader().parse(Files.readString(file));
            if (json != null && json.isObject()) {
                if (json.has("components") && json.get("components").isObject()) {
                    return "prefab";
                }
                if (json.has("objects") && json.has("version")) {
                    return "map";
                }
                if (json.has("set") && json.has("storeys")) {
                    return "tile map";
                }
                if (json.has("version") && json.has("cell") && json.has("groups")) {
                    return "tile set";
                }
                if (json.has("roles") && json.has("rooms") && json.has("tiles")) {
                    return "dungeon";
                }
                if (json.has("data") && json.has("layers")) {
                    return "terrain";
                }
            }
        } catch (RuntimeException e) {
            return "json";   // broken; the game says so
        }
        return "json";
    }

    private void collect(Kind kind, String file, String text) {
        for (Quoted q : quoted(text)) {
            if (names(q)) {
                uses.computeIfAbsent(q.text(), id -> new ArrayList<>()).add(new Use(kind, file, q.line()));
            }
        }
    }

    /** Whether a text means the asset with this ID, and is not just the same word. */
    boolean names(Quoted q) {
        return byId.containsKey(q.text())
                && (q.isKey() ? q.text().contains(".") : q.key() == null || !NAMES.contains(lastWord(q.key())));
    }

    private static String lastWord(String key) {
        return key.substring(key.lastIndexOf('.') + 1);   // "Joint.to" of a set
    }

    private void collectCode(Path project, Path folder) throws IOException {
        List<Path> java;
        try (Stream<Path> walk = Files.walk(folder)) {
            java = walk.filter(f -> f.toString().endsWith(".java") && !relative(folder, f).contains("build/"))
                    .sorted().toList();
        }
        for (Path file : java) {
            for (Quoted q : quoted(Files.readString(file))) {
                if (byId.containsKey(q.text())) {
                    uses.computeIfAbsent(q.text(), id -> new ArrayList<>())
                            .add(new Use(Kind.CODE, relative(project, file), q.line()));
                }
            }
        }
    }

    /** Every text in double quotes, with the JSON key it belongs to. */
    static List<Quoted> quoted(String text) {
        List<Quoted> out = new ArrayList<>();
        int line = 1;
        String key = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                line++;
            } else if (c == '"') {
                int end = i + 1;
                while (end < text.length() && text.charAt(end) != '"' && text.charAt(end) != '\n') {
                    end += text.charAt(end) == '\\' ? 2 : 1;
                }
                if (end >= text.length() || text.charAt(end) == '\n') {
                    continue;   // a single quote sign, as in a comment
                }
                String inside = text.substring(i + 1, end);
                int after = end + 1;
                while (after < text.length() && Character.isWhitespace(text.charAt(after))) {
                    after++;
                }
                boolean isKey = after < text.length() && text.charAt(after) == ':';
                out.add(new Quoted(inside, isKey ? null : key, isKey, i, line));
                key = isKey ? inside : key;
                i = end;
            }
        }
        return out;
    }

    private static String glbText(Path file) throws IOException {
        ByteBuffer data = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        if (data.capacity() < 20 || data.getInt(12) > data.capacity() - 20) {
            throw new IOException("it is no glTF");
        }
        return new String(data.array(), 20, data.getInt(12), StandardCharsets.UTF_8);
    }

    private static String relative(Path folder, Path file) {
        return folder.relativize(file).toString().replace('\\', '/');
    }

    // ---- Questions ----

    Path assets() {
        return assets;
    }

    List<AssetInfo> all() {
        return all;
    }

    /** The asset with this ID, or null. */
    AssetInfo get(String id) {
        return byId.get(id);
    }

    /** The asset of a file, or null. */
    AssetInfo ofFile(String path) {
        return all.stream().filter(a -> a.path().equals(path)).findFirst().orElse(null);
    }

    /**
     * The assets whose ID or path has every word of {@code text}, in the order of their IDs.
     *
     * @param type only of this type; null or empty for all
     */
    List<AssetInfo> find(String text, String type) {
        String[] words = text.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<AssetInfo> out = new ArrayList<>();
        for (AssetInfo a : all) {
            if (type != null && !type.isEmpty() && !type.equals(a.type())) {
                continue;
            }
            String in = (a.id() + " " + a.path()).toLowerCase(Locale.ROOT);
            boolean fits = true;
            for (String word : words) {
                fits &= in.contains(word);
            }
            if (fits) {
                out.add(a);
            }
        }
        out.sort((a, b) -> a.id().compareToIgnoreCase(b.id()));
        return out;
    }

    /** Where an asset is used. */
    List<Use> usesOf(String id) {
        return uses.getOrDefault(id, List.of());
    }

    /** The types there are. */
    List<String> types() {
        Set<String> out = new TreeSet<>();
        all.forEach(a -> out.add(a.type()));
        return List.copyOf(out);
    }

    /** The folders with assets, and the folders above them. */
    List<String> folders() {
        Set<String> out = new TreeSet<>();
        for (AssetInfo a : all) {
            for (String f = a.folder(); !f.isEmpty(); f = f.contains("/") ? f.substring(0, f.lastIndexOf('/')) : "") {
                out.add(f);
            }
        }
        return List.copyOf(out);
    }

    /** Files in git that use private assets, which others will not have: {@code file uses id}. */
    List<String> leaks() {
        Set<String> out = new TreeSet<>();
        Set<String> seen = new HashSet<>();
        for (AssetInfo a : all) {
            for (Use use : a.isPrivate() ? usesOf(a.id()) : List.<Use>of()) {
                if ((use.kind() == Kind.CODE || !privateFiles.contains(use.file())) && seen.add(use.file() + a.id())) {
                    out.add(use.file() + " uses " + a.id());
                }
            }
        }
        return List.copyOf(out);
    }
}
