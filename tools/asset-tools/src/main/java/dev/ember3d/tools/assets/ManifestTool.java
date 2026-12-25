package dev.ember3d.tools.assets;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Updates a game's {@code manifest.json} from the files in its assets folder (F3-007; Ember2D F-028): existing entries
 * stay as they are, new files are appended with a type and ID from the folder conventions, missing files are reported
 * (and removed with {@code prune}). glTF models get {@code model} entries (F3-010); shader files, GLSL files and
 * materials get {@code shader}, {@code glsl} and {@code material} entries (F3-011); HDR environments are recognised
 * but only listed as waiting until {@code ember.assets} loads them (Phase 1).
 */
public final class ManifestTool {

    static final String MANIFEST = "manifest.json";

    private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg");
    private static final Set<String> AUDIO = Set.of("wav", "ogg", "mp3");
    private static final Set<String> IGNORED = Set.of("txt", "md", "tsx", "tiled-project", "tiled-session", "ase",
            "aseprite", "blend", "blend1");
    /** glTF model files (ADR3-001). */
    private static final Set<String> MODELS = Set.of("gltf", "glb");
    /** HDR environment images (ADR3-001). */
    private static final Set<String> ENVIRONMENTS = Set.of("hdr");
    /** glTF models, loaded by {@code ember.assets} since F3-010. */
    static final String MODEL_TYPE = "model";
    /**
     * A type the tool recognises but does not add yet, because {@code ember.assets} rejects unknown types. The Phase 1
     * environment spec moves it into {@link #entryFor}; the type name is reserved for it (F3-007).
     */
    static final String ENVIRONMENT_TYPE = "environment";
    /** Folders of string tables (F-025): their files get the ID {@code strings.<language>}. */
    private static final Set<String> STRING_FOLDERS = Set.of("i18n", "strings", "lang");
    /** A frame size in a file name, as asset packs write it: {@code Run (32x32).png}. */
    private static final Pattern FRAME_SIZE = Pattern.compile("\\s*\\(\\s*\\d+\\s*[xX]\\s*\\d+\\s*\\)");
    private static final Pattern XML_IMAGE = Pattern.compile("<image[^>]*\\ssource=\"([^\"]+)\"");
    /** A BMFont page line: {@code page id=0 file="pixel.png"}. */
    private static final Pattern FNT_PAGE = Pattern.compile("^page\\s.*\\sfile=\"([^\"]+)\"", Pattern.MULTILINE);

    private ManifestTool() {
    }

    /** What an update did. */
    public record Result(List<String> added, List<String> missing, List<String> removed, List<String> waiting,
            boolean written) {
    }

    /** Adds new files to {@code assetsDir/manifest.json}; with {@code prune} removes entries whose file is gone. */
    public static Result update(Path assetsDir, boolean prune) throws IOException {
        return update(assetsDir, prune, Set.of());
    }

    /**
     * As {@link #update(Path, boolean)}; new entries of the files in {@code optional} get {@code "optional": true}, so
     * that a game also starts where they are missing: files that stay out of git (F3-106).
     */
    public static Result update(Path assetsDir, boolean prune, Set<String> optional) throws IOException {
        if (!Files.isDirectory(assetsDir)) {
            throw new IOException("Assets folder not found: " + assetsDir);
        }
        Path manifestFile = assetsDir.resolve(MANIFEST);
        List<JsonValue> entries = new ArrayList<>();
        int version = 1;
        if (Files.exists(manifestFile)) {
            JsonValue root;
            try {
                root = new JsonReader().parse(Files.readString(manifestFile, StandardCharsets.UTF_8));
            } catch (RuntimeException e) {
                throw new IOException(MANIFEST + " cannot be read (" + e.getMessage() + "); fix it first", e);
            }
            version = root.getInt("version", 1);
            JsonValue assets = root.get("assets");
            if (assets != null) {
                for (JsonValue e = assets.child; e != null; e = e.next) {
                    entries.add(e);
                }
            }
        }

        List<String> files = files(assetsDir);
        Set<String> loadedByOthers = loadedByOthers(assetsDir, files);
        Set<String> known = new HashSet<>();
        Set<String> ids = new HashSet<>();
        for (JsonValue e : entries) {
            known.add(e.getString("path", ""));
            ids.add(e.getString("id", ""));
        }

        boolean prefixed = ids.stream().anyMatch(id -> id.startsWith("prefab."));

        List<String> missing = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        Set<String> present = new HashSet<>(files);
        List<JsonValue> kept = new ArrayList<>();
        for (JsonValue e : entries) {
            String path = e.getString("path", "");
            if (present.contains(path)) {
                kept.add(e);
            } else if (prune) {
                removed.add(e.getString("id", "?") + " (" + path + ")");
            } else {
                missing.add(e.getString("id", "?") + " (" + path + ")");
                kept.add(e);
            }
        }

        List<String> added = new ArrayList<>();
        List<String> waiting = new ArrayList<>();
        List<Map<String, Object>> newEntries = new ArrayList<>();
        for (String path : files) {
            if (known.contains(path) || loadedByOthers.contains(path)) {
                continue;
            }
            String waitingType = waitingType(path);
            if (waitingType != null) {
                waiting.add(path + " (" + waitingType + ")");
                continue;
            }
            Map<String, Object> entry = entryFor(assetsDir, path);
            if (entry == null) {
                continue;
            }
            String id = (String) entry.get("id");
            if (entry.get("type").equals("prefab") && prefixed && !id.startsWith("prefab.")) {
                id = "prefab." + id;   // as the game's other prefabs, and as the editor names new ones (F3-106)
            }
            entry.put("id", id);
            String unique = id;
            for (int n = 2; ids.contains(unique); n++) {
                unique = id + "_" + n;
            }
            if (!unique.equals(id)) {
                System.out.println("warning: ID " + id + " is taken; " + path + " gets " + unique);
                entry.put("id", unique);
            }
            ids.add(unique);
            if (optional.contains(path)) {
                entry.put("optional", true);
            }
            newEntries.add(entry);
            added.add(unique + " (" + path + ", " + entry.get("type") + ")");
        }

        boolean changed = !added.isEmpty() || !removed.isEmpty() || !Files.exists(manifestFile);
        if (changed) {
            StringBuilder out = new StringBuilder();
            out.append("{ \"version\": ").append(version).append(", \"assets\": [\n");
            List<String> lines = new ArrayList<>();
            for (JsonValue e : kept) {
                lines.add("  " + Json.write(e));
            }
            for (Map<String, Object> e : newEntries) {
                lines.add("  " + Json.write(e));
            }
            out.append(String.join(",\n", lines));
            out.append("\n] }\n");
            write(manifestFile, out.toString());
        }
        return new Result(added, missing, removed, waiting, changed);
    }

    /** Adds entries at the end; what is there stays as it is. */
    static void add(Path assetsDir, List<Map<String, Object>> more) throws IOException {
        if (more.isEmpty()) {
            return;
        }
        Path file = assetsDir.resolve(MANIFEST);
        JsonValue root = new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
        List<String> lines = new ArrayList<>();
        for (JsonValue e = root.get("assets").child; e != null; e = e.next) {
            lines.add("  " + Json.write(e));
        }
        more.forEach(e -> lines.add("  " + Json.write(e)));
        write(file, "{ \"version\": " + root.getInt("version", 1) + ", \"assets\": [\n" + String.join(",\n", lines)
                + "\n] }\n");
    }

    /** Whole at once: a game that runs reads the file as soon as it changes. */
    private static void write(Path file, String text) throws IOException {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.writeString(part, text, StandardCharsets.UTF_8);
        try {
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {   // Windows refuses while another program reads the old one
            Files.writeString(file, text, StandardCharsets.UTF_8);
            Files.deleteIfExists(part);
        }
    }

    /** The ID a new file gets, or null when it is no asset of its own (F3-106). */
    public static String idFor(Path assetsDir, String path) {
        Map<String, Object> entry = entryFor(assetsDir, path);
        return entry == null ? null : (String) entry.get("id");
    }

    /** What a file's name becomes in an ID: lower case, without signs that IDs do not have. */
    public static String nameInId(String name) {
        return clean(name);
    }

    /** The files that other files load themselves, such as the pictures of a model. */
    public static Set<String> partsOfOthers(Path assetsDir) throws IOException {
        return loadedByOthers(assetsDir, files(assetsDir));
    }

    /**
     * The type a file will get once {@code ember.assets} loads it ({@value #ENVIRONMENT_TYPE}), or null for every
     * other file. Their IDs will be {@code env.<path>}.
     */
    static String waitingType(String path) {
        String ext = extension(path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT));
        if (ENVIRONMENTS.contains(ext)) {
            return ENVIRONMENT_TYPE;
        }
        return null;
    }

    /** The manifest entry for a new file, or null when the file is not an asset of its own or is still waiting. */
    static Map<String, Object> entryFor(Path assetsDir, String path) {
        String file = path.substring(path.lastIndexOf('/') + 1);
        String lower = file.toLowerCase(Locale.ROOT);
        String ext = extension(lower);
        if (path.equals(MANIFEST) || ext.isEmpty() || IGNORED.contains(ext) || waitingType(path) != null
                || lower.endsWith(".graph.json")   // the editor's; the game reads the shader made of it (F3-119)
                || lower.startsWith("ofl")
                || lower.startsWith("license") || lower.startsWith("licence")) {
            return null;
        }
        String type;
        String id;
        String group = "global";
        Map<String, Object> extra = new LinkedHashMap<>();
        if (MODELS.contains(ext)) {
            type = MODEL_TYPE;   // F3-010
            id = "model." + name(file, "." + ext);
        } else if (ext.equals("navmesh")) {
            type = "binary";   // written by bakeNavMeshes (F3-099)
            id = "nav." + name(file, ".navmesh");
        } else if (path.toLowerCase(Locale.ROOT).endsWith(".probe.hdr")) {
            type = "binary";   // the picture of a reflection probe, taken by the editor (F3-154)
            id = "probe." + name(file, ".probe.hdr");
        } else if (path.startsWith("prefabs/") && ext.equals("json")) {
            type = "prefab";
            id = path.substring("prefabs/".length(), path.length() - ".json".length());
        } else if (lower.endsWith(".clips.json")) {
            type = "clips";
            id = "anim." + name(file, ".clips.json");
        } else if (lower.endsWith(".asm.json")) {
            type = "asm";
            id = "asm." + name(file, ".asm.json");
        } else if (lower.endsWith(".env.json")) {
            type = "environment";   // F3-072
            id = "env." + name(file, ".env.json");
        } else if (lower.endsWith(".effect.json")) {
            type = "effect";   // F3-074
            id = "effect." + name(file, ".effect.json");
        } else if (lower.endsWith(".trail.json")) {
            type = "trail";   // F3-121
            id = "trail." + name(file, ".trail.json");
        } else if (lower.endsWith(".material.json")) {
            type = "material";   // F3-011
            id = "material." + name(file, ".material.json");
        } else if (lower.endsWith(".shader.json")) {
            type = "shader";   // F3-011
            id = "shader." + name(file, ".shader.json");
        } else if (ext.equals("frag") || ext.equals("vert") || ext.equals("glsl")) {
            type = "glsl";   // F3-011
            id = "glsl." + file;
        } else if (ext.equals("json") && Files.exists(assetsDir.resolve(withoutExtension(path) + ".atlas"))) {
            type = "skin";
            id = "skin." + name(file, ".json");
        } else if (path.startsWith("maps/") && lower.endsWith(".map.json")) {
            type = "json";   // a map of placed objects (F3-057); the type "map" is a Tiled map
            id = "map." + name(file, ".map.json");
        } else if (lower.endsWith(".ink.json")) {
            type = "json";
            id = "ink." + name(file, ".ink.json");
        } else if (ext.equals("json") && STRING_FOLDERS.contains(String.valueOf(topFolder(path)))) {
            type = "json";
            id = "strings." + name(file, ".json");   // string tables (F-025): strings.<language>
        } else if (ext.equals("json")) {
            type = "json";
            id = generalId(path);
        } else if (ext.equals("tmx") || ext.equals("tmj")) {
            type = "map";
            id = "map." + name(file, "." + ext);
            group = name(file, "." + ext);
        } else if (ext.equals("atlas")) {
            type = "atlas";
            id = "atlas." + name(file, ".atlas");
        } else if (ext.equals("p")) {
            type = "particle";
            id = "fx." + name(file, ".p");
        } else if (ext.equals("ttf") || ext.equals("otf")) {
            type = "freetype";
            id = "font." + name(file, "." + ext);
            Map<String, Object> font = new LinkedHashMap<>();
            font.put("size", 16);
            extra.put("font", font);
        } else if (ext.equals("fnt")) {
            type = "font";
            id = "font." + name(file, ".fnt");
        } else if (AUDIO.contains(ext)) {
            boolean music = ("/" + path).contains("/music/");
            type = music ? "music" : "sound";
            String top = topFolder(path);
            id = (music ? "music" : top == null || top.equals("sfx") || top.equals("sounds") ? "sfx" : singular(top))
                    + "." + rest(path, music ? "music" : top);
        } else if (IMAGES.contains(ext) || ext.equals("hdr")) {   // .hdr: a sky (F3-154)
            type = "texture";
            id = generalId(path);
        } else {
            return null;
        }
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", id);
        entry.put("path", path);
        entry.put("type", type);
        entry.put("group", group);
        entry.putAll(extra);
        return entry;
    }

    /** {@code <singular top folder>.<rest>}; {@code gfx} becomes {@code tex}; top-level files use their name. */
    static String generalId(String path) {
        String top = topFolder(path);
        String file = path.substring(path.lastIndexOf('/') + 1);
        if (top == null) {
            return name(file, "." + extension(file.toLowerCase(Locale.ROOT)));
        }
        String prefix = top.equals("gfx") || top.equals("images") || top.equals("textures") ? "tex" : singular(top);
        return prefix + "." + rest(path, top);
    }

    private static String rest(String path, String top) {
        String rest = top == null ? path : path.substring(path.indexOf(top + "/") + top.length() + 1);
        String noExt = rest;
        String lower = noExt.toLowerCase(Locale.ROOT);
        for (String compound : List.of(".ink.json", ".clips.json", ".asm.json")) {
            if (lower.endsWith(compound)) {
                noExt = noExt.substring(0, noExt.length() - compound.length());
                return clean(noExt);
            }
        }
        return clean(withoutExtension(noExt));
    }

    private static String clean(String s) {
        String out = FRAME_SIZE.matcher(s).replaceAll("").trim().toLowerCase(Locale.ROOT).replace('/', '_')
                .replace(' ', '_').replaceAll("[^a-z0-9_.-]", "");
        return out.replaceAll("_+", "_").replaceAll("^_|_$", "");
    }

    static String singular(String folder) {
        String f = folder.toLowerCase(Locale.ROOT);
        return f.length() > 2 && f.endsWith("s") && !f.endsWith("ss") ? f.substring(0, f.length() - 1) : f;
    }

    private static String topFolder(String path) {
        int slash = path.indexOf('/');
        return slash < 0 ? null : path.substring(0, slash);
    }

    private static String name(String file, String suffix) {
        return clean(file.substring(0, file.length() - suffix.length()));
    }

    static String extension(String file) {
        int dot = file.lastIndexOf('.');
        return dot < 0 ? "" : file.substring(dot + 1);
    }

    private static String withoutExtension(String path) {
        int dot = path.lastIndexOf('.');
        return dot < path.lastIndexOf('/') + 1 ? path : path.substring(0, dot);
    }

    /** Every file under {@code dir} as a '/'-separated relative path, sorted; dot files and folders are left out. */
    static List<String> files(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile)
                    .map(p -> dir.relativize(p).toString().replace('\\', '/'))
                    .filter(p -> !p.startsWith(".") && !p.contains("/."))
                    .sorted()
                    .toList();
        }
    }

    /**
     * Files another asset loads itself: atlas pages, particle images, map and tileset images, skin atlases, and the
     * buffers and images a {@code .gltf} model names ({@code .glb} models embed theirs).
     */
    static Set<String> loadedByOthers(Path assetsDir, List<String> files) throws IOException {
        Set<String> out = new HashSet<>();
        for (String path : files) {
            String lower = path.toLowerCase(Locale.ROOT);
            String folder = path.contains("/") ? path.substring(0, path.lastIndexOf('/') + 1) : "";
            if (lower.endsWith(".atlas")) {
                for (String line : Files.readAllLines(assetsDir.resolve(path), StandardCharsets.UTF_8)) {
                    String t = line.trim();
                    if (!t.contains(":") && IMAGES.contains(extension(t.toLowerCase(Locale.ROOT)))) {
                        out.add(normalise(folder + t));
                    }
                }
            } else if (lower.endsWith(".p")) {
                boolean images = false;
                for (String line : Files.readAllLines(assetsDir.resolve(path), StandardCharsets.UTF_8)) {
                    String t = line.trim();
                    if (t.startsWith("- ")) {
                        images = t.startsWith("- Image Path");
                    } else if (images && !t.isEmpty()) {
                        String image = t.replace('\\', '/');
                        out.add(normalise(folder + image.substring(image.lastIndexOf('/') + 1)));
                    }
                }
            } else if (lower.endsWith(".fnt")) {   // a bitmap font loads its page images
                Matcher m = FNT_PAGE.matcher(Files.readString(assetsDir.resolve(path), StandardCharsets.UTF_8));
                while (m.find()) {
                    out.add(normalise(folder + m.group(1)));
                }
            } else if (lower.endsWith(".gltf")) {
                gltfReferences(assetsDir, path, folder, out);
            } else if (lower.endsWith(".tmx") || lower.endsWith(".tsx")) {
                Matcher m = XML_IMAGE.matcher(Files.readString(assetsDir.resolve(path), StandardCharsets.UTF_8));
                while (m.find()) {
                    out.add(normalise(folder + m.group(1)));
                }
            }
        }
        return out;
    }

    /** The {@code buffers[].uri} and {@code images[].uri} of a glTF file; {@code data:} URIs are embedded. */
    private static void gltfReferences(Path assetsDir, String path, String folder, Set<String> out) throws IOException {
        JsonValue root;
        try {
            root = new JsonReader().parse(Files.readString(assetsDir.resolve(path), StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            System.out.println("warning: " + path + " is not valid glTF JSON (" + e.getMessage()
                    + "); the files next to it are treated as assets of their own");
            return;
        }
        for (String list : new String[] {"buffers", "images"}) {
            JsonValue items = root == null ? null : root.get(list);
            if (items == null || !items.isArray()) {
                continue;
            }
            for (JsonValue item = items.child; item != null; item = item.next) {
                String uri = item.isObject() ? item.getString("uri", null) : null;
                if (uri != null && !uri.startsWith("data:")) {
                    out.add(normalise(folder + uri.replace("%20", " ")));
                }
            }
        }
    }

    /** Resolves {@code ..} and {@code .} in a '/'-separated path. */
    static String normalise(String path) {
        List<String> parts = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.equals("..")) {
                if (!parts.isEmpty()) {
                    parts.remove(parts.size() - 1);
                }
            } else if (!part.isEmpty() && !part.equals(".")) {
                parts.add(part);
            }
        }
        return String.join("/", parts);
    }
}
