package dev.ember3d.spike.s315;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.World;
import dev.ember3d.ecs.Transform;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelLoading;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlantData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Loads the pieces near a point and drops far ones, in steps. */
final class Pieces {

    private record Files2(TerrainData data, TerrainPlantData plants, float readMillis, float parseMillis) {
    }

    final class Piece {
        final int x;
        final int z;
        Future<Files2> files;
        Terrain terrain;
        LevelLoading props;
        final IntArray made = new IntArray();
        boolean ready;

        Piece(int x, int z) {
            this.x = x;
            this.z = z;
        }

        float far(float px, float pz) {
            float x0 = land.corner + x * land.piece;
            float z0 = land.corner + z * land.piece;
            float dx = Math.max(0f, Math.max(x0 - px, px - x0 - land.piece));
            float dz = Math.max(0f, Math.max(z0 - pz, pz - z0 - land.piece));
            return (float) Math.sqrt(dx * dx + dz * dz);
        }
    }

    final List<Piece> loaded = new ArrayList<>();
    final Map<String, float[]> costs = new LinkedHashMap<>();   // count, sum, longest
    int made;
    int dropped;
    private final EngineContext context;
    private final World world;
    private final Land land;
    private final FarView far;
    private final boolean things;
    private final LevelLoader loader;
    private final JsonValue style;
    private final ExecutorService reader = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pieces");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    Pieces(EngineContext context, World world, Land land, FarView far, boolean things) {
        this.context = context;
        this.world = world;
        this.land = land;
        this.far = far;
        this.things = things;
        loader = new LevelLoader(context.assets(), context.prefabs());
        style = context.assets().get("terrain.land", JsonValue.class);
    }

    private void cost(String what, long since) {
        cost(what, (System.nanoTime() - since) / 1e6f);
    }

    void cost(String what, float millis) {
        float[] c = costs.computeIfAbsent(what, k -> new float[3]);
        c[0]++;
        c[1] += millis;
        c[2] = Math.max(c[2], millis);
    }

    Piece at(int x, int z) {
        for (Piece p : loaded) {
            if (p.x == x && p.z == z) {
                return p;
            }
        }
        return null;
    }

    boolean isReady(float x, float z) {
        Piece p = at((int) ((x - land.corner) / land.piece), (int) ((z - land.corner) / land.piece));
        return p != null && p.terrain != null && p.terrain.waiting() == 0;
    }

    int waiting() {
        int n = 0;
        for (Piece p : loaded) {
            n += p.ready ? 0 : 1;
        }
        return n;
    }

    /** One frame's share. */
    void update(float px, float pz, float dirX, float dirZ, float reach, long deadline) {
        for (int z = 0; z < land.across; z++) {
            for (int x = 0; x < land.across; x++) {
                if (at(x, z) == null) {
                    Piece p = new Piece(x, z);
                    if (p.far(px, pz) < reach) {
                        p.files = reader.submit(() -> read(p));
                        loaded.add(p);
                    }
                }
            }
        }
        for (int i = loaded.size() - 1; i >= 0; i--) {
            Piece p = loaded.get(i);
            if (p.far(px, pz) > reach + 40f && p.files.isDone()) {
                long t = System.nanoTime();
                if (drop(p)) {
                    loaded.remove(i);
                }
                cost("drop", t);
                break;   // one step a frame
            }
        }
        while (System.nanoTime() < deadline) {
            Piece best = null;
            float least = Float.MAX_VALUE;
            for (Piece p : loaded) {
                if (!p.ready && (p.files.isDone())) {
                    float mx = land.corner + (p.x + 0.5f) * land.piece - px;
                    float mz = land.corner + (p.z + 0.5f) * land.piece - pz;
                    float d = p.far(px, pz) - (mx * dirX + mz * dirZ) * 0.3f;
                    if (d < least) {
                        least = d;
                        best = p;
                    }
                }
            }
            if (best == null) {
                break;
            }
            step(best, deadline);
        }
        if (far != null) {
            long t = System.nanoTime();
            far.update();
            cost("far", t);
        }
    }

    private Files2 read(Piece p) throws Exception {
        long t = System.nanoTime();
        byte[] a = new FileHandle(land.file(p.x, p.z, "terrain")).readBytes();
        byte[] b = new FileHandle(land.file(p.x, p.z, "plants")).readBytes();
        long u = System.nanoTime();
        TerrainData data = TerrainData.read(a);
        TerrainPlantData plants = things ? TerrainPlantData.read(b) : null;
        return new Files2(data, plants, (u - t) / 1e6f, (System.nanoTime() - u) / 1e6f);
    }

    private void step(Piece p, long deadline) {
        long t = System.nanoTime();
        float mx = land.corner + (p.x + 0.5f) * land.piece;
        float mz = land.corner + (p.z + 0.5f) * land.piece;
        if (p.terrain == null) {
            Files2 f;
            try {
                f = p.files.get();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            cost("(thread) read", f.readMillis);
            cost("(thread) unpack", f.parseMillis);
            List<String> problems = new ArrayList<>();
            p.terrain = Terrain.read(context.assets(), "terrain.land", style, f.data, f.plants, new Vector3(mx, 0f,
                    mz), problems);
            if (p.terrain == null) {
                throw new IllegalStateException(problems.toString());
            }
            p.terrain.place(world, context.prefabs().registry(), null);
            cost("open", t);
            return;
        }
        if (p.terrain.waiting() > 0) {
            int before = p.terrain.waiting();
            p.terrain.update(0L);
            int chunks = (land.piece / 64) * (land.piece / 64);
            int squares = (land.piece / 32) * (land.piece / 32);
            cost(before > (things ? squares : 0) && chunks > 0 ? "chunk" : "trees of 32 m", t);
            if (p.terrain.waiting() == 0 && far != null) {
                far.show(p.x, p.z, false);
            }
            if (p.terrain.waiting() == 0 && !things) {
                p.ready = true;
                made++;
            }
            return;
        }
        if (p.props == null) {
            p.props = loader.begin(world, "map.props", new Matrix4().setToTranslation(mx, 0f, mz));
        }
        int from = p.made.size;
        boolean done = p.props.step(Math.min(deadline, t + 1_000_000L), p.made);
        for (int i = from; i < p.made.size; i++) {
            Vector3 at = world.get(p.made.get(i), Transform.class).position;
            at.y = p.terrain.heightAt(at.x, at.z);
            world.get(p.made.get(i), Transform.class).teleport(at.x, at.y, at.z);
        }
        cost("props", t);
        if (done) {
            p.ready = true;
            made++;
        }
    }

    /** First the things, then the ground; whether it is gone. */
    private boolean drop(Piece p) {
        if (p.made.size > 0) {
            for (int i = 0; i < p.made.size; i++) {
                if (world.isAlive(p.made.get(i))) {
                    world.destroy(p.made.get(i));
                }
            }
            p.made.clear();
            return false;
        }
        dropped++;
        if (far != null) {
            far.show(p.x, p.z, true);
        }
        if (p.terrain != null) {
            p.terrain.release();
        }
        return true;
    }

    void dispose() {
        reader.shutdownNow();
    }
}
