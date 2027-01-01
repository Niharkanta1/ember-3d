package dev.ember3d.land;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelLoading;
import dev.ember3d.terrain.Terrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Keeps the pieces of a {@link Land} loaded near a point, the player (F3-183): the nearest first and those ahead before
 * those behind, a few milliseconds a frame. Pieces far behind go. {@link PieceLoaded} and {@link PieceUnloading} tell
 * the game, which keeps what was changed:
 *
 * <pre>{@code
 * events.on(PieceUnloading.class, e -> flags.set(e.name() + ".chest", isOpen(e.level())));
 * events.on(PieceLoaded.class, e -> open(e.level(), flags.get(e.name() + ".chest")));
 * }</pre>
 *
 * <p>Ground that is not loaded is not solid. Hold whoever is about to go there while {@link #isReady} is false; it does
 * not happen to somebody slower than about 50 m/s. After a jump to another place call {@link #prime}.
 *
 * <p>Values of their own ({@code Component.field}) of a map's objects are all set in one step, whatever the budget:
 * give pieces few of them, and put them into prefabs. A piece whose files are broken stays a far view and is named in
 * the log once.
 *
 * <p>Dispose it before the world.
 */
@PublicApi
public final class LandStreamer implements Disposable {

    private static final Log LOG = Log.get("land");
    /** Pieces whose files are read at a time. */
    private static final int READING = 3;
    /** How much sooner a piece straight ahead is loaded, as a part of its distance. */
    private static final float AHEAD = 0.3f;

    private enum State { WANTED, READING, READ, MAKING, READY, GOING, BROKEN }

    private final class Piece {
        final int x;
        final int z;
        final int index;
        final String map;
        final Matrix4 placement;
        State state = State.WANTED;
        String group;          // null if the game has loaded it itself
        AsyncLoad files;
        LevelLoading loading;
        Level level;
        Terrain terrain;

        Piece(int x, int z) {
            this.x = x;
            this.z = z;
            index = land.index(x, z);
            map = land.map(x, z);
            placement = new Matrix4().setToTranslation(land.middleX(x), 0f, land.middleZ(z));
        }
    }

    private final World world;
    private final EventBus events;
    private final Land land;
    private final LevelLoader loader;
    private final LandSettings settings;
    private final LandView view;
    private final Piece[] pieces;
    private final List<Piece> held = new ArrayList<>();
    private final IntArray made = new IntArray();
    private float lastX = Float.NaN;
    private float lastZ;
    private float aheadX;
    private float aheadZ;
    private boolean disposed;

    /** @param settings read each frame, so they may change; see {@link LandSettings#defaults} */
    public LandStreamer(World world, EventBus events, Land land, LevelLoader loader, LandSettings settings) {
        this.world = Objects.requireNonNull(world, "world");
        this.events = Objects.requireNonNull(events, "events");
        this.land = Objects.requireNonNull(land, "land");
        this.loader = Objects.requireNonNull(loader, "loader");
        this.settings = Objects.requireNonNull(settings, "settings");
        settings.check();
        pieces = new Piece[land.across() * land.down()];
        for (int i = 0; i < pieces.length; i++) {
            int x = i % land.across();
            int z = i / land.across();
            pieces[i] = land.map(x, z) == null ? null : new Piece(x, z);
        }
        view = land.far() != null && settings.farView ? new LandView(world, land) : null;
    }

    /** Loads everything near a point at once, and drops the rest: for a loading picture, as it takes a second or so. */
    public void prime(float x, float z) {
        check(x, z);
        lastX = Float.NaN;
        aheadX = 0f;
        aheadZ = 0f;
        for (int i = held.size() - 1; i >= 0; i--) {
            Piece piece = held.get(i);
            if (distance(piece, x, z) > settings.keep || piece.state == State.GOING) {
                dropAll(piece);
                held.remove(i);
            }
        }
        want(x, z);
        for (int i = 0; i < held.size(); i++) {
            Piece piece = held.get(i);
            while (piece.state != State.READY && piece.state != State.BROKEN) {
                finishFiles(piece);
                step(piece, Long.MAX_VALUE);
            }
        }
        if (view != null) {
            view.update();
        }
    }

    /** Goes on loading round a point; once a frame. */
    public void update(float x, float z) {
        check(x, z);
        long deadline = System.nanoTime() + (long) (settings.millis * 1_000_000f);
        if (!Float.isNaN(lastX)) {
            float dx = x - lastX;
            float dz = z - lastZ;
            float length = (float) Math.sqrt(dx * dx + dz * dz);
            if (length > 0.001f) {
                aheadX += (dx / length - aheadX) * 0.1f;
                aheadZ += (dz / length - aheadZ) * 0.1f;
            }
        }
        lastX = x;
        lastZ = z;
        want(x, z);
        for (int i = held.size() - 1; i >= 0 && System.nanoTime() - deadline < 0L; i--) {
            Piece piece = held.get(i);
            if (piece.state == State.GOING || distance(piece, x, z) > settings.keep) {
                drop(piece, deadline);
                if (isGone(piece)) {
                    held.remove(i);
                }
            }
        }
        while (System.nanoTime() - deadline < 0L) {
            Piece next = next(x, z);
            if (next == null) {
                break;
            }
            step(next, deadline);
        }
        if (view != null) {
            view.update();
        }
    }

    private void check(float x, float z) {
        if (disposed) {
            throw new IllegalStateException("This LandStreamer is disposed");
        }
        if (!(Math.abs(x) < 1e7f) || !(Math.abs(z) < 1e7f)) {
            throw new IllegalArgumentException("Not a place: " + x + ", " + z);
        }
        settings.check();
    }

    /** Adds the pieces that came near. */
    private void want(float x, float z) {
        int x0 = Math.max(0, land.pieceX(x - settings.reach));
        int z0 = Math.max(0, land.pieceZ(z - settings.reach));
        int x1 = Math.min(land.across() - 1, land.pieceX(x + settings.reach));
        int z1 = Math.min(land.down() - 1, land.pieceZ(z + settings.reach));
        for (int pz = z0; pz <= z1; pz++) {
            for (int px = x0; px <= x1; px++) {
                Piece piece = pieces[land.index(px, pz)];
                if (piece != null && piece.state == State.WANTED && !held.contains(piece)
                        && distance(piece, x, z) <= settings.reach) {
                    held.add(piece);
                }
            }
        }
    }

    /** The piece to go on with: the nearest whose files are there, or one to read if few are being read. */
    private Piece next(float x, float z) {
        int reading = 0;
        for (int i = 0; i < held.size(); i++) {
            reading += held.get(i).state == State.READING && !held.get(i).files.isDone() ? 1 : 0;
        }
        Piece best = null;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < held.size(); i++) {
            Piece piece = held.get(i);
            boolean can = switch (piece.state) {
                case WANTED -> reading < READING;
                case READING -> piece.files.isDone();
                case READ, MAKING -> true;
                default -> false;
            };
            if (!can) {
                continue;
            }
            float d = distance(piece, x, z) - AHEAD * ((land.middleX(piece.x) - x) * aheadX
                    + (land.middleZ(piece.z) - z) * aheadZ);
            if (piece.state == State.WANTED) {
                d -= 1_000f;   // begin to read first: it costs nothing here
            }
            if (d < least) {
                least = d;
                best = piece;
            }
        }
        return best;
    }

    /** From a point to a piece's nearest place. */
    private float distance(Piece piece, float x, float z) {
        float half = land.pieceSize() / 2f;
        float dx = Math.max(0f, Math.abs(x - land.middleX(piece.x)) - half);
        float dz = Math.max(0f, Math.abs(z - land.middleZ(piece.z)) - half);
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    private static void finishFiles(Piece piece) {
        if (piece.state == State.READING) {
            piece.files.finish();
        }
    }

    // ---- Coming ----

    private void step(Piece piece, long deadline) {
        try {
            switch (piece.state) {
                case WANTED -> readFiles(piece);
                case READING -> {
                    if (piece.files.isDone()) {
                        loader.prepare(piece.map);
                        piece.state = State.READ;
                    }
                }
                case READ -> {
                    piece.loading = loader.begin(world, piece.map, piece.placement, terrain -> take(piece, terrain));
                    piece.state = State.MAKING;
                    goOn(piece, deadline == Long.MAX_VALUE ? deadline : System.nanoTime());
                }
                case MAKING -> goOn(piece, deadline);
                default -> { }
            }
        } catch (RuntimeException e) {
            LOG.error("The piece '" + piece.map + "' of the land '" + land.asset() + "' cannot be loaded and stays a "
                    + "far view", e);
            giveUp(piece);
            piece.state = State.BROKEN;
        }
    }

    private void readFiles(Piece piece) {
        if (land.assets.isLoaded(piece.map)) {
            loader.prepare(piece.map);
            piece.state = State.READ;
            return;
        }
        List<String> groups = land.assets.groups(piece.map);
        if (groups.isEmpty()) {
            throw new IllegalArgumentException("the manifest puts the map in no group");
        }
        piece.group = groups.get(0);
        piece.files = land.assets.loadGroup(piece.group);
        piece.state = State.READING;
    }

    /** Its terrain has been read, and nothing is made of it yet. */
    private void take(Piece piece, Terrain terrain) {
        float size = land.pieceSize();
        Vector3 at = terrain.origin(new Vector3());
        if (terrain.sizeX() != size || terrain.sizeZ() != size || Math.abs(at.x - land.middleX(piece.x) + size / 2f)
                > 0.001f || Math.abs(at.z - land.middleZ(piece.z) + size / 2f) > 0.001f || Math.abs(at.y) > 0.001f) {
            throw new IllegalArgumentException("its terrain must be " + size + " x " + size + " m and lie at the map's "
                    + "origin (is " + terrain.sizeX() + " x " + terrain.sizeZ() + " m)");
        }
        piece.terrain = terrain;
        LandFar far = land.far();
        if (far != null && far.fits(terrain.data())) {
            terrain.setBeyond((x, z) -> far.beyond(piece.x, piece.z, x, z));
        }
    }

    private void goOn(Piece piece, long deadline) {
        made.clear();
        if (!piece.loading.step(deadline, made)) {
            return;
        }
        piece.level = piece.loading.level();
        piece.loading = null;
        piece.state = State.READY;
        land.levels[piece.index] = piece.level;
        land.terrains[piece.index] = piece.terrain;
        land.versions[piece.index]++;
        if (view != null) {
            view.show(piece.x, piece.z, false);
        }
        events.publish(new PieceLoaded(piece.level, piece.map));
    }

    // ---- Going ----

    /** A broken one stays broken, so that nobody tries again and again. */
    private static boolean isGone(Piece piece) {
        return piece.state == State.WANTED || piece.state == State.BROKEN;
    }

    private void dropAll(Piece piece) {
        while (!isGone(piece)) {
            finishFiles(piece);
            drop(piece, Long.MAX_VALUE);
        }
    }

    /** Takes a piece away, a bit at a time, until it {@link #isGone}. */
    private void drop(Piece piece, long deadline) {
        switch (piece.state) {
            case READING -> {
                if (piece.files.isDone()) {
                    giveUp(piece);
                }
            }
            case READY -> {
                events.publish(new PieceUnloading(piece.level, piece.map));
                land.levels[piece.index] = null;
                land.terrains[piece.index] = null;
                land.versions[piece.index]++;
                if (view != null) {
                    view.show(piece.x, piece.z, true);
                }
                piece.state = State.GOING;
                drop(piece, deadline);
            }
            case GOING -> {
                if (piece.level.unload(deadline)) {
                    giveUp(piece);
                }
            }
            case BROKEN -> { }
            default -> giveUp(piece);
        }
    }

    /** Releases everything of a piece, whatever has been made of it. */
    private void giveUp(Piece piece) {
        if (piece.loading != null) {
            piece.loading.cancel();
        }
        piece.loading = null;
        piece.level = null;
        piece.terrain = null;
        loader.forget(piece.map);
        if (piece.group != null) {
            land.assets.unloadGroup(piece.group);
        }
        piece.group = null;
        piece.files = null;
        piece.state = State.WANTED;
    }

    // ---- Asking ----

    /** Whether the piece at a place is loaded, ground and things; true where the land has none. */
    public boolean isReady(float x, float z) {
        int i = land.index(land.pieceX(x), land.pieceZ(z));
        return i < 0 || pieces[i] == null || pieces[i].state == State.READY;
    }

    /** How many pieces near the point of the last {@link #update} are not loaded yet. */
    public int waiting() {
        int count = 0;
        for (int i = 0; i < held.size(); i++) {
            State state = held.get(i).state;
            count += state == State.READY || state == State.BROKEN || state == State.GOING ? 0 : 1;
        }
        return count;
    }

    /** How many pieces are loaded. */
    public int loaded() {
        int count = 0;
        for (int i = 0; i < held.size(); i++) {
            count += held.get(i).state == State.READY ? 1 : 0;
        }
        return count;
    }

    /**
     * Takes all pieces, with {@link PieceUnloading} for each, and the far view out of the world. Call it before the
     * world and the assets go.
     */
    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        for (int i = held.size() - 1; i >= 0; i--) {
            Piece piece = held.get(i);
            dropAll(piece);
        }
        held.clear();
        if (view != null) {
            view.dispose();
        }
    }
}
