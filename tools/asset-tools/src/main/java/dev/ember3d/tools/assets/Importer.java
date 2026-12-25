package dev.ember3d.tools.assets;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.TextureSets;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Brings files into a game's assets (F3-106): glTF, pictures and sounds are checked and copied to the folder of their
 * type; FBX and OBJ go through the user's own Blender, without a window, and become glTF with their textures. One file
 * that fails does not stop the others. New files get manifest entries from {@link ManifestTool}.
 *
 * <p>Needs no window and may run on any thread; one import at a time for a game.
 */
public final class Importer {

    /**
     * How to import.
     *
     * @param assets the game's assets folder
     * @param into a folder in it that holds everything imported, in folders by type; empty for the assets themselves
     * @param scale makes FBX and OBJ larger or smaller: 0.01 for a file in centimetres that does not say so
     * @param toBase moves the origin of FBX and OBJ to the middle of the base
     * @param replace writes over files that are there already
     * @param music sounds are music, played from the file
     * @param colliderPrefabs makes a prefab with a fixed body of every model that has a collision mesh
     * @param corners bakes the dark corners of models into them, see {@link CornerBaker}
     * @param blender the program that the user chose, or null to look for it
     */
    public record Settings(Path assets, String into, float scale, boolean toBase, boolean replace, boolean music,
            boolean colliderPrefabs, boolean corners, String blender) {

        /** Without dark corners. */
        public Settings(Path assets, String into, float scale, boolean toBase, boolean replace, boolean music,
                boolean colliderPrefabs, String blender) {
            this(assets, into, scale, toBase, replace, music, colliderPrefabs, false, blender);
        }

        public Settings {
            into = into == null ? "" : into.trim().replace('\\', '/').replaceAll("^/+|/+$", "");
            if (!into.isEmpty() && !into.matches("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*")) {
                throw new IllegalArgumentException("A folder's name may have letters, digits, _ and - (was \"" + into
                        + "\")");
            }
            if (!(scale > 0f) || scale > 10_000f) {
                throw new IllegalArgumentException("The scale must be above 0 (was " + scale + ")");
            }
        }

        public static Settings standard(Path assets) {
            return new Settings(assets, "", 1f, false, false, false, false, null);
        }
    }

    /**
     * What became of one file.
     *
     * @param id its ID in the manifest, or null when it failed
     * @param path its new file, relative to the assets, or null when it failed
     * @param report for a model; else null
     * @param problem why it failed, or null
     */
    public record Item(Path source, String id, String path, ModelReport report, List<String> notes, String problem) {
        public boolean ok() {
            return problem == null;
        }
    }

    /** @param prefabs the IDs of the prefabs that were made */
    public record Result(List<Item> items, List<String> prefabs) {
        public long failed() {
            return items.stream().filter(i -> !i.ok()).count();
        }
    }

    private static final Set<String> GLTF = Set.of("gltf", "glb");
    private static final Set<String> BLENDER = Set.of("fbx", "obj");
    /** A sky with light brighter than white (F3-154). */
    private static final String HDR = "hdr";
    private static final Set<String> PICTURES = Set.of("png", "jpg", "jpeg", HDR);
    private static final Set<String> SOUNDS = Set.of("ogg", "wav");
    /** Pictures that a model may name; Blender turns those the engine cannot read into PNG. */
    private static final Set<String> TEXTURES = Set.of("png", "jpg", "jpeg", "tga", "tif", "tiff", "bmp", "psd");
    private static final Set<String> COLLISION_FOLDERS = Set.of("collision", "collisions", "colliders");
    private static final String SCRIPT = "import_models.py";
    private static final String COLLISION = "_collision";
    /** Without a word from Blender for so long, it hangs. */
    private static final long PATIENCE = 180_000_000_000L;

    private final Settings settings;
    private final Consumer<String> progress;
    private final BooleanSupplier stopped;
    private final Map<Path, Item> items = new LinkedHashMap<>();
    private final Set<String> written = new HashSet<>();

    /** One file and where it goes. */
    private record Plan(Path source, String path, boolean collision) {
    }

    /** What Blender said about one file. */
    private record Made(boolean ok, String problem, List<String> missing, int removedBones) {
    }

    /**
     * @param progress gets a line for the user at every step, on the calling thread
     * @param stopped asked now and then; true ends the import after the file at hand
     */
    public Importer(Settings settings, Consumer<String> progress, BooleanSupplier stopped) {
        this.settings = settings;
        this.progress = progress;
        this.stopped = stopped;
    }

    /** Whether files with this extension, without the dot, can be imported. */
    public static boolean accepts(String extension) {
        String e = extension.toLowerCase(Locale.ROOT);
        return GLTF.contains(e) || BLENDER.contains(e) || PICTURES.contains(e) || SOUNDS.contains(e);
    }

    /** Whether files with this extension need Blender. */
    public static boolean needsBlender(String extension) {
        return BLENDER.contains(extension.toLowerCase(Locale.ROOT));
    }

    /**
     * The files that an import of these files and folders takes, in order. In a folder with models, the pictures are
     * the models' textures and not taken for themselves.
     */
    public static List<Path> collect(List<Path> dropped) throws IOException {
        List<Path> out = new ArrayList<>();
        for (Path each : dropped) {
            if (!Files.isDirectory(each)) {
                out.add(each);
                continue;
            }
            List<Path> inside = walk(each).stream().filter(f -> accepts(extension(f))).toList();
            boolean models = inside.stream().anyMatch(f -> isModel(extension(f)));
            inside.stream().filter(f -> !models || !PICTURES.contains(extension(f))).forEach(out::add);
        }
        return out.stream().distinct().toList();
    }

    /**
     * Imports these files and folders.
     *
     * @throws IOException when the assets cannot be read or the manifest cannot be written; what fails for one file is
     *     in the result
     */
    public Result run(List<Path> dropped) throws IOException {
        if (!Files.isDirectory(settings.assets())) {
            throw new IOException("There is no folder " + settings.assets());
        }
        List<Path> files = collect(dropped);
        Map<String, Path> targets = new HashMap<>();
        List<Plan> forBlender = new ArrayList<>();
        for (Path source : files) {
            items.put(source, null);   // keeps the order
        }
        Set<Path> inSets = new HashSet<>();
        for (TextureSet set : TextureSet.find(files.stream().filter(f -> PICTURES.contains(extension(f))
                && !extension(f).equals(HDR)).toList())) {   // each becomes a material (F3-160)
            Path first = set.files.values().iterator().next();
            set.files.values().stream().filter(f -> f != first).forEach(items::remove);
            inSets.addAll(set.files.values());
            if (stopped.getAsBoolean()) {
                failed(first, "stopped");
            } else {
                progress.accept(set.name);
                surface(set, first);
            }
        }
        for (Path source : files) {
            if (inSets.contains(source)) {
                continue;
            }
            if (stopped.getAsBoolean()) {
                failed(source, "stopped");
                continue;
            }
            String ext = extension(source);
            if (!accepts(ext)) {
                failed(source, "files of the type ." + ext + " cannot be imported"
                        + (ext.equals("blend") ? "; export glTF from Blender" : ""));
                continue;
            }
            Plan plan = plan(source, ext);
            Path twin = targets.putIfAbsent(plan.path().toLowerCase(Locale.ROOT), source);
            if (twin != null) {
                failed(source, twin.getFileName() + " of this import gets the same name");
            } else if (Files.exists(settings.assets().resolve(plan.path())) && !settings.replace()) {
                failed(source, plan.path() + " is there already; allow replacing to import it again");
            } else if (BLENDER.contains(ext)) {
                forBlender.add(plan);
            } else {
                progress.accept(source.getFileName().toString());
                copy(plan, ext);
            }
        }
        if (!forBlender.isEmpty()) {
            throughBlender(forBlender, dropped);
        }
        List<String> prefabs = settings.colliderPrefabs() ? prefabs() : List.of();
        enterIntoManifest();
        return new Result(List.copyOf(items.values()), prefabIds(prefabs));
    }

    private Plan plan(Path source, String ext) {
        String name = source.getFileName().toString();
        String stem = name.substring(0, name.length() - ext.length() - 1).replaceAll("[^A-Za-z0-9_.-]+", "_");
        boolean collision = isModel(ext) && isCollision(source, stem);
        if (collision && !stem.toLowerCase(Locale.ROOT).endsWith(COLLISION)) {
            stem = stem.replaceFirst("^UCX_", "") + COLLISION;
        }
        String folder = isModel(ext) ? "models/" : PICTURES.contains(ext) ? "textures/"
                : settings.music() ? "music/" : "sfx/";
        String end = BLENDER.contains(ext) ? "gltf" : ext;
        return new Plan(source, (settings.into().isEmpty() ? "" : settings.into() + "/") + folder + stem + "." + end,
                collision);
    }

    private static boolean isCollision(Path source, String stem) {
        Path folder = source.toAbsolutePath().getParent();
        return folder != null && folder.getFileName() != null
                && COLLISION_FOLDERS.contains(folder.getFileName().toString().toLowerCase(Locale.ROOT))
                || stem.toLowerCase(Locale.ROOT).endsWith(COLLISION) || stem.startsWith("UCX_");
    }

    // ---- Pictures of a surface ----

    /** Writes the pictures of a set under the names the engine knows, packed for the graphics card, and a material. */
    private void surface(TextureSet set, Path first) {
        String into = settings.into().isEmpty() ? "" : settings.into() + "/";
        String material = into + "materials/" + set.name.toLowerCase(Locale.ROOT) + ".material.json";
        try {
            if (Files.exists(settings.assets().resolve(material)) && !settings.replace()) {
                throw new IOException(material + " is there already; allow replacing to import it again");
            }
            TextureSet.Pictures pictures = set.read();
            List<String> params = new ArrayList<>();
            picture(set, into, TextureSet.Part.COLOR, TextureSets.Use.COLOR, pictures.color(), "color", params);
            picture(set, into, TextureSet.Part.NORMAL, TextureSets.Use.NORMAL, pictures.normal(), "normal", params);
            picture(set, into, TextureSet.Part.ORM, TextureSets.Use.ORM, pictures.orm(), "orm", params);
            picture(set, into, TextureSet.Part.MASK, TextureSets.Use.MASK, pictures.mask(), null, params);
            Path file = settings.assets().resolve(material);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{ \"version\": 1, \"shader\": \"ember.surface\",\n  \"params\": { "
                    + String.join(",\n    ", params) + " } }\n");
            written.add(material);
            items.put(first, new Item(first, null, material, null, List.copyOf(set.notes), null));
        } catch (IOException | RuntimeException e) {
            failed(first, message(e));
        }
    }

    private void picture(TextureSet set, String into, TextureSet.Part part, TextureSets.Use use,
            java.awt.image.BufferedImage image, String param, List<String> params) throws IOException {
        if (image == null) {
            return;
        }
        Path source = set.files.get(part);   // null when it was turned or packed
        String path = into + "textures/" + set.name + use.end + (source == null ? ".png" : "." + extension(source));
        Path target = settings.assets().resolve(path);
        Files.createDirectories(target.getParent());
        if (source == null) {
            javax.imageio.ImageIO.write(image, "png", target.toFile());
        } else if (!source.toAbsolutePath().normalize().equals(target.toAbsolutePath().normalize())) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
        TexturePacker.pack(target);
        written.add(path);
        if (param != null) {
            params.add("\"" + param + "\": \"" + ManifestTool.idFor(settings.assets(), path) + "\"");
        }
    }

    // ---- Files that are only copied ----

    private void copy(Plan plan, String ext) {
        Path source = plan.source();
        Path target = settings.assets().resolve(plan.path());
        try {
            if (source.toAbsolutePath().normalize().startsWith(settings.assets().toAbsolutePath().normalize())) {
                throw new IOException("it is in the game's assets already");
            }
            if (Files.size(source) == 0) {
                throw new IOException("the file is empty");
            }
            ModelReport report = null;
            if (GLTF.contains(ext)) {
                report = ModelReport.of(source, List.of());   // before anything is written
                for (String uri : GltfFile.uris(source)) {
                    Path from = source.resolveSibling(uri).normalize();
                    Path to = target.resolveSibling(uri).normalize();
                    if (!to.startsWith(settings.assets().normalize())) {
                        throw new IOException("it names " + uri + ", which would lie outside of the game's assets");
                    }
                    if (Files.isRegularFile(from)) {
                        copy(from, to);
                    }
                }
            } else if (PICTURES.contains(ext)) {
                if (ext.equals(HDR) ? !isRadiance(source) : javax.imageio.ImageIO.read(source.toFile()) == null) {
                    throw new IOException("it is no picture that can be read");
                }
            } else {
                checkSound(source, ext);
            }
            copy(source, target);
            done(plan, report, List.of());
        } catch (IOException | RuntimeException e) {
            failed(source, message(e));
        }
    }

    private static boolean isRadiance(Path file) throws IOException {
        try (java.io.InputStream in = Files.newInputStream(file)) {
            return new String(in.readNBytes(2), java.nio.charset.StandardCharsets.US_ASCII).equals("#?");
        }
    }

    private void copy(Path from, Path to) throws IOException {
        if (Files.exists(to) && !settings.replace() && Files.mismatch(from, to) >= 0) {
            throw new IOException(settings.assets().relativize(to).toString().replace('\\', '/')
                    + " is there already, and is another file");
        }
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void checkSound(Path file, String ext) throws IOException {
        byte[] start = new byte[12];
        try (InputStream in = Files.newInputStream(file)) {
            in.readNBytes(start, 0, start.length);
        }
        String text = new String(start, StandardCharsets.ISO_8859_1);
        if (ext.equals("ogg") ? !text.startsWith("OggS") : !text.startsWith("RIFF") || !text.endsWith("WAVE")) {
            throw new IOException("it is no ." + ext + " file inside");
        }
    }

    // ---- Through Blender ----

    private void throughBlender(List<Plan> plans, List<Path> dropped) throws IOException {
        Path blender = BlenderFinder.find(settings.blender());
        if (blender == null) {
            plans.forEach(p -> failed(p.source(), "FBX and OBJ need Blender, which was not found; set where it is"));
            return;
        }
        List<Path> around = around(plans, dropped);
        Map<String, Object> images = new TreeMap<>();
        for (Path file : around) {
            if (TEXTURES.contains(extension(file))) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                String stem = name.substring(0, name.lastIndexOf('.'));
                if (!images.containsKey(stem) || PICTURES.contains(extension(file))) {
                    images.put(stem, file.toAbsolutePath().toString());
                }
            }
        }
        Map<String, Map<String, String>> materials =
                MaterialLists.read(around.stream().filter(MaterialLists::isList).toList());
        Path work = Files.createTempDirectory("ember-import");
        try {
            Path script = work.resolve(SCRIPT);
            try (InputStream in = Importer.class.getResourceAsStream(SCRIPT)) {
                Files.copy(in, script);
            }
            Map<Path, Made> made = new HashMap<>();
            List<Plan> left = new ArrayList<>(plans);
            while (!left.isEmpty() && !stopped.getAsBoolean()) {
                runBlender(blender, script, work, left, images, materials, made);
                int before = left.size();
                left.removeIf(p -> made.containsKey(p.source()));
                if (left.size() == before) {
                    break;   // it did not even begin
                }
            }
            for (Plan plan : plans) {
                Made result = made.get(plan.source());
                if (result == null) {
                    failed(plan.source(), stopped.getAsBoolean() ? "stopped" : "Blender did not start: "
                            + lastLines(work.resolve("blender.log")));
                } else if (!result.ok()) {
                    failed(plan.source(), result.problem());
                } else {
                    try {
                        List<String> notes = result.removedBones() == 0 ? List.of() : List.of(result.removedBones()
                                + " bones that move nothing were left out");
                        done(plan, ModelReport.of(settings.assets().resolve(plan.path()), result.missing()), notes);
                    } catch (IOException e) {
                        failed(plan.source(), message(e));
                    }
                }
            }
        } finally {
            deleteAll(work);
        }
    }

    /** One run over the files that are left. When Blender ends in the middle, the file at hand has failed. */
    private void runBlender(Path blender, Path script, Path work, List<Plan> plans, Map<String, Object> images,
            Map<String, Map<String, String>> materials, Map<Path, Made> made) throws IOException {
        Path report = work.resolve("report.jsonl");
        Files.writeString(report, "");
        List<Object> entries = new ArrayList<>();
        Map<String, Path> sources = new HashMap<>();
        for (Plan plan : plans) {
            Path target = settings.assets().resolve(plan.path()).toAbsolutePath();
            Files.createDirectories(target.getParent());
            String source = plan.source().toAbsolutePath().toString();
            sources.put(source, plan.source());
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("source", source);
            entry.put("target", target.toString());
            entry.put("scale", settings.scale());
            entry.put("pivot", settings.toBase() ? "base" : "file");
            entries.add(entry);
        }
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("files", entries);
        job.put("images", images);
        job.put("materials", materials);
        job.put("bones", ModelReport.MOST_BONES);
        job.put("report", report.toString());
        Path jobFile = work.resolve("job.json");
        Files.writeString(jobFile, Json.write(job));

        Process process = new ProcessBuilder(blender.toString(), "--background", "--factory-startup",
                "--python-exit-code", "1", "--python", script.toString(), "--", jobFile.toString())
                .redirectErrorStream(true).redirectOutput(work.resolve("blender.log").toFile()).start();
        String started = null;
        long lastWord = System.nanoTime();
        int read = 0;
        boolean ended = false;
        try {
            while (true) {
                ended = !process.isAlive();   // before reading, so that the last lines are read too
                List<String> lines = wholeLines(report);
                for (; read < lines.size(); read++) {
                    lastWord = System.nanoTime();
                    JsonValue line = new JsonReader().parse(lines.get(read));
                    if (line.has("started")) {
                        started = line.getString("started");
                        progress.accept(sources.get(started).getFileName() + " (" + (made.size() + 1) + " in Blender)");
                    } else {
                        made.put(sources.get(line.getString("source")), new Made(line.getBoolean("ok"),
                                line.getString("problem", null), names(line.get("missingTextures")),
                                line.getInt("removedBones", 0)));
                        started = null;
                    }
                }
                boolean hangs = System.nanoTime() - lastWord > PATIENCE;
                if (ended || hangs || stopped.getAsBoolean()) {
                    if (started != null && !stopped.getAsBoolean()) {
                        made.put(sources.get(started), new Made(false, hangs ? "Blender did not finish it"
                                : "Blender ended while reading it", List.of(), 0));
                    }
                    return;
                }
                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (!ended) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        }
    }

    private static List<String> wholeLines(Path file) throws IOException {
        String text = Files.readString(file);
        int end = text.lastIndexOf('\n');
        return end <= 0 ? List.of() : List.of(text.substring(0, end).split("\\R"));
    }

    private static List<String> names(JsonValue list) {
        List<String> out = new ArrayList<>();
        for (JsonValue v = list == null ? null : list.child; v != null; v = v.next) {
            out.add(v.asString());
        }
        return out;
    }

    private static String lastLines(Path log) {
        try {
            List<String> lines = List.of(Files.readString(log, StandardCharsets.ISO_8859_1).strip().split("\\R"));
            return String.join(" / ", lines.subList(Math.max(0, lines.size() - 3), lines.size()));
        } catch (IOException e) {
            return "no word from it";
        }
    }

    /** Where the textures of the models may be: in what was dropped, and beside each model as packs have them. */
    private static List<Path> around(List<Plan> plans, List<Path> dropped) throws IOException {
        Set<Path> folders = new HashSet<>();
        for (Path each : dropped) {
            if (Files.isDirectory(each)) {
                folders.add(each.toAbsolutePath().normalize());
            }
        }
        Set<Path> out = new HashSet<>();
        for (Plan plan : plans) {
            Path folder = plan.source().toAbsolutePath().normalize().getParent();
            for (int up = 0; up < 3 && folder != null; up++, folder = folder.getParent()) {
                try (Stream<Path> beside = Files.list(folder)) {
                    for (Path file : beside.toList()) {
                        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (Files.isDirectory(file) && (name.startsWith("texture") || name.equals("maps"))) {
                            folders.add(file);
                        } else if (MaterialLists.isList(file) || up == 0 && TEXTURES.contains(extension(file))) {
                            out.add(file);
                        }
                    }
                } catch (IOException e) {
                    break;   // a folder above that may not be read
                }
            }
        }
        for (Path folder : folders) {
            out.addAll(walk(folder));
        }
        return out.stream().sorted().toList();
    }

    // ---- The manifest and prefabs ----

    private void done(Plan plan, ModelReport report, List<String> notes) {
        if (settings.corners() && report != null && !plan.collision()) {
            notes = new ArrayList<>(notes);
            try {
                int count = CornerBaker.bake(settings.assets().resolve(plan.path()));
                notes.add(count > 0 ? "dark corners baked into " + count + " vertices"
                        : "no dark corners: it bends, can be seen through or has a picture of them");
            } catch (IOException | RuntimeException e) {
                notes.add("no dark corners: " + message(e));
            }
        }
        written.add(plan.path());
        items.put(plan.source(), new Item(plan.source(), null, plan.path(), report, notes, null));
    }

    private void failed(Path source, String problem) {
        items.put(source, new Item(source, null, null, null, List.of(), problem));
    }

    /** A prefab file for each model of this import with a collision mesh; their paths. */
    private List<String> prefabs() throws IOException {
        List<String> out = new ArrayList<>();
        for (String path : List.copyOf(written).stream().sorted().toList()) {
            int dot = path.lastIndexOf('.');
            String shape = path.substring(0, dot) + COLLISION + ".gltf";
            if (!path.contains("models/") || !Files.exists(settings.assets().resolve(shape))) {
                continue;
            }
            String stem = path.substring(path.lastIndexOf('/') + 1, dot).toLowerCase(Locale.ROOT)
                    .replaceFirst("^sm_", "");
            String prefab = "prefabs/" + (settings.into().isEmpty() ? "" : settings.into().replace('/', '_') + "_")
                    + stem + ".json";
            Path file = settings.assets().resolve(prefab);
            if (Files.exists(file) && !settings.replace()) {
                continue;
            }
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{\n \"version\": 1,\n \"components\": {\n  \"Transform\": {},\n  \"Model\": "
                    + "{ \"asset\": \"" + ManifestTool.idFor(settings.assets(), path) + "\" },\n  \"RigidBody\": "
                    + "{ \"type\": \"STATIC\", \"shape\": \"MESH\", \"model\": \""
                    + ManifestTool.idFor(settings.assets(), shape) + "\" }\n }\n}\n");
            out.add(prefab);
        }
        return out;
    }

    private void enterIntoManifest() throws IOException {
        List<String> files = ManifestTool.files(settings.assets());
        ManifestTool.update(settings.assets(), false, PrivateFiles.of(settings.assets(), files));
        Map<String, String> ids = ids();
        items.replaceAll((source, item) -> !item.ok() ? item : new Item(source, ids.get(item.path()), item.path(),
                item.report(), item.notes(), null));
    }

    private List<String> prefabIds(List<String> paths) throws IOException {
        Map<String, String> ids = ids();
        return paths.stream().map(ids::get).toList();
    }

    /** The manifest's IDs by path. */
    private Map<String, String> ids() throws IOException {
        Map<String, String> out = new HashMap<>();
        JsonValue assets = new JsonReader().parse(Files.readString(settings.assets().resolve(ManifestTool.MANIFEST)))
                .get("assets");
        for (JsonValue e = assets == null ? null : assets.child; e != null; e = e.next) {
            out.put(e.getString("path", ""), e.getString("id", ""));
        }
        return out;
    }

    // ---- Files ----

    private static boolean isModel(String ext) {
        return GLTF.contains(ext) || BLENDER.contains(ext);
    }

    private static List<Path> walk(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).sorted().toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    static String extension(Path file) {
        return ManifestTool.extension(file.getFileName().toString().toLowerCase(Locale.ROOT));
    }

    private static String message(Exception e) {
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    private static void deleteAll(Path folder) {
        File[] files = folder.toFile().listFiles();
        for (File file : files == null ? new File[0] : files) {
            file.delete();
        }
        folder.toFile().delete();
    }

    /** The names of the surfaces among these files, each of which becomes a material (F3-160). */
    public static List<String> surfaces(List<Path> files) {
        return TextureSet.find(files.stream().filter(f -> PICTURES.contains(extension(f))
                && !extension(f).equals(HDR)).toList()).stream().map(s -> s.name).toList();
    }

    /** Whether any of these can only be read with Blender. */
    public static boolean needBlender(Collection<Path> files) {
        return files.stream().anyMatch(f -> needsBlender(extension(f)));
    }
}
