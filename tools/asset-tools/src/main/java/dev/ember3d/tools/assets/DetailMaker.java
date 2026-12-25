package dev.ember3d.tools.assets;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Makes the simpler models that {@code DetailLevels} takes, with the user's own Blender (F3-159): {@code rock.glb} gets
 * {@code rock-middle.glb} and {@code rock-far.glb} beside it, and these get entries in the manifest, in the group of the
 * model and with the clips it bakes.
 */
public final class DetailMaker {

    /** The shares of the triangles that are left, if nothing else is said. */
    public static final float MIDDLE = 0.3f;
    public static final float FAR = 0.08f;
    private static final String SCRIPT = "make_detail.py";
    private static final long MINUTES = 10;

    /** A model that was made: its ID, its file in the assets, and its triangles beside those of the whole model. */
    public record Level(String id, String path, int triangles, int before) {

        public String line() {
            return id + "  " + triangles + " of " + before + " triangles";
        }
    }

    private DetailMaker() {
    }

    /**
     * Makes both levels of a model.
     *
     * @param model the ID in the manifest
     * @param middle the share of the triangles that the middle one keeps, above 0 and below 1
     * @param far that of the far one, below the other
     * @param replace whether files of these names may be written over
     * @param blender the program that the user chose, or null to look for it
     */
    public static List<Level> make(Path assets, String model, float middle, float far, boolean replace, String blender)
            throws IOException {
        if (!(middle > 0f && middle < 1f && far > 0f && far < middle)) {
            throw new IOException("The shares must be above 0 and below 1, and that of the far model the smaller one");
        }
        Path manifest = assets.resolve(ManifestTool.MANIFEST);
        JsonValue entry = entry(manifest, "id", model);
        if (entry == null || !ManifestTool.MODEL_TYPE.equals(entry.getString("type", ""))) {
            throw new IOException("The manifest has no model \"" + model + "\"");
        }
        String path = entry.getString("path");
        int dot = path.lastIndexOf('.');
        if (path.startsWith("-middle", dot - 7) || path.startsWith("-far", dot - 4)) {
            throw new IOException("\"" + model + "\" is a simpler model itself");
        }
        Path source = assets.resolve(path).toAbsolutePath();
        String[] names = {"middle", "far"};
        List<Object> levels = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            String to = path.substring(0, dot) + '-' + names[i] + path.substring(dot);
            if (Files.exists(assets.resolve(to)) && !replace) {
                throw new IOException(to + " is there already; say that it may be replaced");
            }
            Map<String, Object> level = new LinkedHashMap<>();
            level.put("target", assets.resolve(to).toAbsolutePath().toString());
            level.put("share", i == 0 ? middle : far);
            levels.add(level);
        }
        Path program = BlenderFinder.find(blender);
        if (program == null) {
            throw new IOException("Simpler models need Blender, which was not found; set where it is");
        }
        Path work = Files.createTempDirectory("ember-detail");
        try {
            JsonValue done = run(program, work, source, clips(entry), levels);
            List<Level> out = new ArrayList<>();
            List<Map<String, Object>> entries = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                JsonValue line = done.get(i);
                String to = path.substring(0, dot) + '-' + names[i] + path.substring(dot);
                JsonValue known = entry(manifest, "path", to);
                String id = known != null ? known.getString("id") : model + '.' + names[i];
                if (known == null) {
                    entries.add(entryFor(entry, id, to));
                }
                out.add(new Level(id, to, line.getInt("after"), line.getInt("before")));
            }
            ManifestTool.add(assets, entries);
            return out;
        } finally {
            deleteAll(work);
        }
    }

    private static JsonValue entry(Path manifest, String key, String value) throws IOException {
        JsonValue all = new JsonReader().parse(Files.readString(manifest, StandardCharsets.UTF_8)).get("assets");
        for (JsonValue e = all == null ? null : all.child; e != null; e = e.next) {
            if (value.equals(e.getString(key, null))) {
                return e;
            }
        }
        return null;
    }

    /** As the entry of the model itself, so that both are loaded together. */
    private static Map<String, Object> entryFor(JsonValue model, String id, String path) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (JsonValue v = model.child; v != null; v = v.next) {
            out.put(v.name, v);
        }
        out.put("id", id);
        out.put("path", path);
        return out;
    }

    /** Crowds need the clips in every level's model; any other takes the pose of the whole model. */
    private static List<Object> clips(JsonValue entry) {
        List<Object> out = new ArrayList<>();
        JsonValue bake = entry.get("bake");
        for (JsonValue v = bake == null ? null : bake.child; v != null; v = v.next) {
            out.add(v.isString() ? v.asString() : v.name);
        }
        return out;
    }

    private static JsonValue run(Path blender, Path work, Path source, List<Object> clips, List<Object> levels)
            throws IOException {
        Path script = work.resolve(SCRIPT);
        try (InputStream in = DetailMaker.class.getResourceAsStream(SCRIPT)) {
            Files.copy(in, script);
        }
        Path report = work.resolve("report.jsonl");
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("source", source.toString());
        job.put("clips", clips);
        job.put("levels", levels);
        job.put("report", report.toString());
        Path jobFile = work.resolve("job.json");
        Files.writeString(jobFile, Json.write(job));
        Path log = work.resolve("blender.log");
        Process process = new ProcessBuilder(blender.toString(), "--background", "--factory-startup",
                "--python-exit-code", "1", "--python", script.toString(), "--", jobFile.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        boolean ended = false;
        try {
            ended = process.waitFor(MINUTES, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (!ended) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        }
        List<String> lines = Files.exists(report) ? Files.readAllLines(report) : List.of();
        if (!ended || process.exitValue() != 0 || lines.size() != levels.size()) {
            List<String> said = Files.readString(log, StandardCharsets.ISO_8859_1).strip().lines().toList();
            throw new IOException("Blender did not make them: "
                    + (ended ? String.join(" / ", said.subList(Math.max(0, said.size() - 3), said.size()))
                    : "it was stopped"));
        }
        return new JsonReader().parse('[' + String.join(",", lines) + ']');
    }

    private static void deleteAll(Path folder) throws IOException {
        try (var files = Files.walk(folder)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        }
    }
}
