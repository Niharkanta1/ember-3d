package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.core.Log;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Copies of unsaved documents, for after a crash (F3-103): one file each in a folder of the project's build. They are
 * made and written on a thread of their own. A normal end removes them, so any that are found were left by a crash.
 */
public final class Recovery implements AutoCloseable {

    /** How old a copy can become. */
    static final long NANOS = 60_000_000_000L;
    private static final String ENDING = ".recovery.json";
    private static final Log LOG = Log.get("editor");

    /** What a crash left of a document. */
    public record Found(Path file, String id, Instant time) {
    }

    private final Path dir;
    private final LongSupplier clock;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(run -> {
        Thread t = new Thread(run, "ember-editor-recovery");
        t.setDaemon(true);
        return t;
    });
    /** The revision of each document's copy, by ID; -1 for one that a crash left. */
    private final Map<String, Integer> written = new HashMap<>();
    private FileChannel lock;   // null: another editor has the project open, and the copies are its own
    private long last;

    /** @param dir the folder of the copies, for one project */
    public Recovery(Path dir) {
        this(dir, System::nanoTime);
    }

    Recovery(Path dir, LongSupplier clock) {
        this.dir = dir;
        this.clock = clock;
        last = clock.getAsLong();
        FileChannel channel = null;
        try {
            Files.createDirectories(dir);
            channel = FileChannel.open(dir.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            if (channel.tryLock() != null) {
                lock = channel;
                return;
            }
            LOG.warn("Another editor has this project open: this one keeps no copies of unsaved files");
        } catch (IOException | OverlappingFileLockException e) {
            LOG.warn("No copies of unsaved files are kept in " + dir + ": " + e);
        }
        close(channel);
    }

    private static void close(FileChannel channel) {
        try {
            if (channel != null) {
                channel.close();
            }
        } catch (IOException e) {
            LOG.warn("Cannot close the recovery folder's lock: " + e.getMessage());
        }
    }

    // ---- After a crash ----

    /** What the last run left, the newest first. */
    public List<Found> found() {
        List<Found> out = new ArrayList<>();
        for (Path file : files()) {
            try {
                String id = new JsonReader().parse(Files.readString(file)).getString("id");
                out.add(new Found(file, id, Files.getLastModifiedTime(file).toInstant()));
            } catch (IOException | RuntimeException e) {
                LOG.warn(file + " cannot be read: " + e.getMessage());
            }
        }
        out.sort(Comparator.comparing(Found::time).reversed());
        return out;
    }

    private List<Path> files() {
        if (lock == null) {
            return List.of();
        }
        try (Stream<Path> all = Files.list(dir)) {
            return all.filter(f -> f.getFileName().toString().endsWith(ENDING)).toList();
        } catch (IOException e) {
            LOG.warn("Cannot look into " + dir + ": " + e.getMessage());
            return List.of();
        }
    }

    /**
     * The document as it was, unsaved, with one step from what the file held when it was opened. Its copy stays until
     * it is saved.
     *
     * @throws IOException when the copy cannot be used
     */
    public KeptFile restore(Found found) throws IOException {
        try {
            JsonValue json = new JsonReader().parse(Files.readString(found.file()));
            String text = json.getString("text");
            boolean isNew = json.getBoolean("new");
            String onDisk = json.getString("onDisk", null);
            JsonValue start = new JsonReader().parse(isNew || onDisk == null ? text : onDisk);
            Document<?> document = switch (json.getString("kind")) {
                case "map" -> new MapDocument(found.id(), start);
                case "environment" -> new EnvironmentDocument(found.id(), start);
                case "tilemap" -> new TileMapDocument(found.id(), start);
                case "tileset" -> new TileSetDocument(found.id(), start);
                case "land" -> LandDocument.restored(found.id(), new JsonReader().parse(text));
                case "terrain" -> new TerrainDocument(found.id(), new JsonReader().parse(text), null,
                        json.getString("path").replaceAll("\\.terrain\\.json$", TerrainDocument.NUMBERS));
                case "dungeon" -> new DungeonDocument(found.id(), start);
                case "effect" -> new EffectDocument(found.id(), false, start);
                case "trail" -> new EffectDocument(found.id(), true, start);
                case "shader" -> new ShaderGraphDocument(found.id(), GraphTypes.read(), ShaderGraph.of(start));
                case "material" -> new MaterialDocument(found.id(), start);
                default -> new PrefabDocument(found.id(), start, null);
            };
            document.path = json.getString("path");
            document.manifest = json.getString("manifest");
            document.isNew = isNew;
            document.onDisk = onDisk;
            bringBack(document, text);
            if (document instanceof TerrainDocument) {   // it began with the copy, whose heights are not the file's
                document.history.forgetSaved();
            }
            KeptFile kept = new KeptFile();
            kept.document = document;
            kept.editing = true;
            kept.frame = true;
            written.put(found.id(), -1);
            return kept;
        } catch (RuntimeException e) {
            throw new IOException(found.file() + " cannot be used: " + e.getMessage(), e);
        }
    }

    private static <S> void bringBack(Document<S> document, String text) {
        Edit edit = document.edit(document.content(), document.read(new JsonReader().parse(text)),
                "Changes from before the crash");
        if (!edit.changesNothing()) {
            document.perform(edit);
        }
    }

    // ---- While editing ----

    /** Once per frame, with every unsaved document: removes the copies of the others, and writes when it is time. */
    public void follow(Collection<? extends Document<?>> unsaved) {
        if (!written.isEmpty()) {
            Set<String> gone = new HashSet<>(written.keySet());
            unsaved.forEach(d -> gone.remove(d.id()));
            for (String id : gone) {
                written.remove(id);
                thread.execute(() -> delete(file(id)));
            }
        }
        if (clock.getAsLong() - last >= NANOS) {
            write(unsaved);
        }
    }

    /** Writes the documents that have changed since their last copy. */
    public void write(Collection<? extends Document<?>> unsaved) {
        last = clock.getAsLong();
        if (lock == null) {
            return;
        }
        for (Document<?> d : unsaved) {
            Integer revision = written.put(d.id(), d.revision());
            if (revision != null && revision == d.revision()) {
                continue;
            }
            Supplier<String> text = d.whole();
            JsonValue json = new JsonValue(JsonValue.ValueType.object);
            json.addChild("version", new JsonValue(1));
            json.addChild("id", new JsonValue(d.id()));
            json.addChild("kind", new JsonValue(d instanceof MapDocument ? "map"
                    : d instanceof TileMapDocument ? "tilemap" : d instanceof TileSetDocument ? "tileset"
                    : d instanceof DungeonDocument ? "dungeon" : d instanceof LandDocument ? "land"
                    : d instanceof TerrainDocument ? "terrain"
                    : d.type()));
            json.addChild("path", new JsonValue(d.path));
            json.addChild("manifest", new JsonValue(d.manifest));
            json.addChild("new", new JsonValue(d.isNew));
            if (d.onDisk != null) {
                json.addChild("onDisk", new JsonValue(d.onDisk));
            }
            Path file = file(d.id());
            thread.execute(() -> {
                try {
                    json.addChild("text", new JsonValue(text.get()));
                    SafeWrite.write(file, json.toJson(JsonWriter.OutputType.json));
                } catch (IOException | RuntimeException e) {
                    LOG.error("No copy of the unsaved " + json.getString("id") + " could be written", e);
                }
            });
        }
    }

    /** Waits until everything asked for so far is on disk, a second at most. */
    public void await() {
        Future<?> end = thread.submit(() -> { });
        try {
            end.get(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            LOG.warn("Copies of unsaved files are still being written");
        }
    }

    private Path file(String id) {
        return dir.resolve(id.replaceAll("[^A-Za-z0-9._-]", "_") + "-" + Integer.toHexString(id.hashCode()) + ENDING);
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.warn("Cannot remove " + file + ": " + e.getMessage());
        }
    }

    /** Removes every copy: nothing is unsaved, or the user gave it up. */
    public void clear() {
        written.clear();
        await();
        files().forEach(Recovery::delete);
    }

    /** Lets go of the folder; what is in it stays. */
    @Override
    public void close() {
        await();
        thread.shutdown();
        close(lock);
        lock = null;
    }
}
