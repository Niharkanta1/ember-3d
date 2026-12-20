package dev.ember3d.spike.s304;

import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.recast4j.detour.DefaultQueryFilter;
import org.recast4j.detour.FindNearestPolyResult;
import org.recast4j.detour.FindRandomPointResult;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.MoveAlongSurfaceResult;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.RaycastHit;
import org.recast4j.detour.Result;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.tilecache.TileCache;
import org.recast4j.detour.tilecache.TileCacheBuilder;
import org.recast4j.detour.tilecache.TileCacheLayerHeader;
import org.recast4j.detour.tilecache.TileCacheParams;
import org.recast4j.detour.tilecache.TileCacheStorageParams;
import org.recast4j.detour.tilecache.io.compress.TileCacheCompressorFactory;
import org.recast4j.detour.NavMeshParams;
import org.recast4j.recast.HeightfieldLayerSet;
import org.recast4j.recast.HeightfieldLayerSet.HeightfieldLayer;
import org.recast4j.recast.RecastBuilder;
import org.recast4j.recast.RecastBuilderConfig;
import org.recast4j.recast.geom.SimpleInputGeomProvider;

/**
 * The spike's measurements, one step at a time so that the phone's frames go on between them (items 3 to 8 of
 * S3-04). Each step reports its lines; the crowd runs ({@link CrowdRun}) follow in the scene's frames.
 */
final class Bench {

    private final Consumer<String> report;
    private final List<Runnable> steps = new ArrayList<>();
    private int next;

    private final Geometry level = TestLevel.build();
    private final SimpleInputGeomProvider levelInput = NavBuild.input(level);
    private final float[] min = levelInput.getMeshBoundsMin().clone();
    private final float[] max = levelInput.getMeshBoundsMax().clone();
    private final NavBuild tiles = new NavBuild(0.3f, 32f);
    /** The tiled level at 0.3 m with the drop link, used by the queries and crowds. */
    NavMesh mesh;

    Bench(Consumer<String> report) {
        this.report = report;
        min[0] = 0f;
        min[2] = 0f;
        max[0] = TestLevel.SIZE;
        max[2] = TestLevel.SIZE;
        steps.add(this::info);
        steps.add(() -> solo(0.3f));
        steps.add(() -> solo(0.2f));
        steps.add(() -> solo(0.3f));
        steps.add(this::tiledMain);
        steps.add(this::tiledWorker);
        steps.add(() -> ground(0.3f));
        steps.add(() -> ground(0.5f));
        steps.add(this::behaviour);
        steps.add(this::paths);
        steps.add(this::paths);
        steps.add(this::otherQueries);
        steps.add(this::sliced);
        steps.add(this::crateRebuild);
        steps.add(this::tileCache);
        steps.add(this::saving);
    }

    boolean done() {
        return next >= steps.size();
    }

    void step() {
        steps.get(next++).run();
    }

    private void info() {
        report.accept("S3-04 on " + SpikeDemo.device + "; recast4j 1.5.12; level " + level.triangles.size / 3
                + " triangles");
    }

    private void solo(float cellSize) {
        NavBuild build = new NavBuild(cellSize, 0f);
        long t0 = System.nanoTime();
        NavMesh solo = build.solo(levelInput, true);
        double ms = (System.nanoTime() - t0) / 1e6;
        report.accept(String.format("Solo mesh 100 x 100 m at %.1f m: %.0f ms, %d polygons, hash %016x", cellSize, ms,
                NavBuild.polygons(solo), NavBuild.hash(solo)));
    }

    private void tiledMain() {
        int[] count = tiles.tileCount(min, max);
        mesh = tiles.tiled(min, max);
        double[] build = new double[count[0] * count[1]];
        double[] add = new double[build.length];
        int n = 0;
        for (int z = 0; z < count[1]; z++) {
            for (int x = 0; x < count[0]; x++) {
                long t0 = System.nanoTime();
                MeshData data = tiles.tile(levelInput, min, max, x, z, true);
                long t1 = System.nanoTime();
                if (data != null) {
                    mesh.addTile(data, 0, 0);
                }
                build[n] = (t1 - t0) / 1e6;
                add[n++] = (System.nanoTime() - t1) / 1e6;
            }
        }
        report.accept(String.format("Tiles of 32 m at 0.3 m, main thread: %d tiles, a tile %s ms, total %.0f ms;"
                + " addTile %s ms; %d polygons, hash %016x", n, stats(build), sum(build), stats(add),
                NavBuild.polygons(mesh), NavBuild.hash(mesh)));
    }

    private void tiledWorker() {
        int[] count = tiles.tileCount(min, max);
        double[] build = new double[count[0] * count[1]];
        MeshData[] made = new MeshData[build.length];
        Thread worker = new Thread(() -> {
            int n = 0;
            for (int z = 0; z < count[1]; z++) {
                for (int x = 0; x < count[0]; x++) {
                    long t0 = System.nanoTime();
                    made[n] = tiles.tile(levelInput, min, max, x, z, true);
                    build[n++] = (System.nanoTime() - t0) / 1e6;
                }
            }
        }, "nav-worker");
        worker.start();
        try {
            worker.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        NavMesh other = tiles.tiled(min, max);
        for (MeshData data : made) {
            if (data != null) {
                other.addTile(data, 0, 0);
            }
        }
        report.accept(String.format("Tiles on a worker thread: a tile %s ms, total %.0f ms; same mesh: %b", stats(build),
                sum(build), NavBuild.hash(other) == NavBuild.hash(mesh)));
    }

    private void ground(float cellSize) {
        NavBuild build = new NavBuild(cellSize, 32f);
        double[] main = new double[4];
        double[] worker = new double[4];
        long hash = 0;
        for (int i = 0; i < 4; i++) {
            Geometry g = GroundTile.build(i + 1, 0f, 0f);
            SimpleInputGeomProvider input = NavBuild.input(g);
            float[] lo = {0f, input.getMeshBoundsMin()[1], 0f};
            float[] hi = {32f, input.getMeshBoundsMax()[1], 32f};
            long t0 = System.nanoTime();
            MeshData data = build.tile(input, lo, hi, 0, 0, false);
            main[i] = (System.nanoTime() - t0) / 1e6;
            NavMesh m = build.tiled(lo, hi);
            if (data != null) {
                m.addTile(data, 0, 0);
            }
            hash = hash * 31 + NavBuild.hash(m);
            double[] timed = new double[1];
            Thread thread = new Thread(() -> {
                long w0 = System.nanoTime();
                build.tile(input, lo, hi, 0, 0, false);
                timed[0] = (System.nanoTime() - w0) / 1e6;
            }, "nav-worker");
            thread.start();
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            worker[i] = timed[0];
        }
        report.accept(String.format("Generated ground, one 32 m area (65 x 65 heights) at %.1f m: main %s ms, worker %s"
                + " ms; hash of 4 areas %016x", cellSize, stats(main), stats(worker), hash));
    }

    /** What the mesh allows: ramps, the 50 degree slope, the drop link, over and under the bridge. */
    private void behaviour() {
        NavMeshQuery query = new NavMeshQuery(mesh);
        DefaultQueryFilter filter = new DefaultQueryFilter();
        StringBuilder line = new StringBuilder("Behaviour:");
        line.append(" 20 deg platform ").append(reach(query, filter, 15f, 0f, 45f, 15f, 3f, 20f));
        line.append(", 35 deg ").append(reach(query, filter, 35f, 0f, 45f, 35f, 3f, 20f));
        line.append(", 50 deg ").append(reach(query, filter, 55f, 0f, 45f, 55f, 3f, 20f));
        line.append(", 0.3 m step ").append(reach(query, filter, 75f, 0f, 23f, 75f, 0.3f, 15f));
        line.append(", 0.6 m step ").append(reach(query, filter, 90f, 0f, 23f, 90f, 0.6f, 15f));
        line.append(", bridge deck ").append(reach(query, filter, 50f, 0f, 50f, 50f, 4f, 65f));
        line.append(", road under it ").append(reach(query, filter, 50f, 0f, 50f, 50f, 0f, 65f));
        line.append(", upper floor ").append(reach(query, filter, 15f, 0f, 60f, 25f, 4f, 85f));
        line.append(", under it ").append(reach(query, filter, 15f, 0f, 60f, 25f, 0f, 85f));
        line.append(", block top -> west ground ").append(reach(query, filter, 75f, 1f, 30f, 65f, 0f, 30f));
        report.accept(line.toString());
    }

    /** "yes (length, link)" when a full path is found, else why not. */
    private String reach(NavMeshQuery query, DefaultQueryFilter filter, float fx, float fy, float fz, float tx,
            float ty, float tz) {
        float[] ext = {1f, 0.6f, 1f};
        Result<FindNearestPolyResult> a = query.findNearestPoly(new float[] {fx, fy, fz}, ext, filter);
        Result<FindNearestPolyResult> b = query.findNearestPoly(new float[] {tx, ty, tz}, ext, filter);
        if (a.failed() || a.result.getNearestRef() == 0) {
            return "no start";
        }
        if (b.failed() || b.result.getNearestRef() == 0) {
            return "no mesh there";
        }
        float[] from = a.result.getNearestPos();
        float[] to = b.result.getNearestPos();
        Result<List<Long>> path = query.findPath(a.result.getNearestRef(), b.result.getNearestRef(), from, to, filter);
        if (path.failed() || path.result.isEmpty()) {
            return "no path";
        }
        boolean partial = path.result.get(path.result.size() - 1) != b.result.getNearestRef();
        Result<List<StraightPathItem>> corners = query.findStraightPath(from, to, path.result, 64, 0);
        float length = 0f;
        boolean link = false;
        float[] last = from;
        for (StraightPathItem item : corners.result) {
            float[] p = item.getPos();
            length += (float) Math.sqrt((p[0] - last[0]) * (p[0] - last[0]) + (p[2] - last[2]) * (p[2] - last[2]));
            last = p;
            link |= (item.getFlags() & NavMeshQuery.DT_STRAIGHTPATH_OFFMESH_CONNECTION) != 0;
        }
        return (partial ? "partial" : "yes") + String.format(" %.0f m", length) + (link ? " by the link" : "");
    }

    /** 500 paths between random points a step (two steps: the first warms up). */
    private void paths() {
        NavMeshQuery query = new NavMeshQuery(mesh);
        DefaultQueryFilter filter = new DefaultQueryFilter();
        NavMeshQuery.FRand random = new NavMeshQuery.FRand(42);
        int count = 500;
        double[] times = new double[count];
        long bytes0 = SpikeDemo.allocatedBytes.getAsLong();
        float total = 0f;
        int corners = 0;
        for (int i = 0; i < count; i++) {
            Result<FindRandomPointResult> a = query.findRandomPoint(filter, random);
            Result<FindRandomPointResult> b = query.findRandomPoint(filter, random);
            long t0 = System.nanoTime();
            Result<List<Long>> path = query.findPath(a.result.getRandomRef(), b.result.getRandomRef(),
                    a.result.getRandomPt(), b.result.getRandomPt(), filter);
            if (path.succeeded() && !path.result.isEmpty()) {
                Result<List<StraightPathItem>> straight = query.findStraightPath(a.result.getRandomPt(),
                        b.result.getRandomPt(), path.result, 64, 0);
                corners += straight.result.size();
            }
            times[i] = (System.nanoTime() - t0) / 1e6;
            total += dist(a.result.getRandomPt(), b.result.getRandomPt());
        }
        long bytes = SpikeDemo.allocatedBytes.getAsLong() - bytes0;
        report.accept(String.format("findPath + corners, %d random pairs (mean %.0f m apart, %.1f corners): %s ms;"
                + " about %d KB allocated a path (random points included)", count, total / count,
                corners / (float) count, stats(times), bytes / count / 1024));
    }

    private void otherQueries() {
        NavMeshQuery query = new NavMeshQuery(mesh);
        DefaultQueryFilter filter = new DefaultQueryFilter();
        NavMeshQuery.FRand random = new NavMeshQuery.FRand(7);
        int count = 1000;
        double[] nearest = new double[count];
        double[] ray = new double[count];
        double[] move = new double[count];
        float[] ext = {2f, 4f, 2f};
        for (int i = 0; i < count; i++) {
            Result<FindRandomPointResult> a = query.findRandomPoint(filter, random);
            float[] p = a.result.getRandomPt();
            float[] q = {p[0] + 6f, p[1], p[2] + 3f};
            long t0 = System.nanoTime();
            query.findNearestPoly(q, ext, filter);
            long t1 = System.nanoTime();
            Result<RaycastHit> hit = query.raycast(a.result.getRandomRef(), p, q, filter, 0, 0);
            long t2 = System.nanoTime();
            Result<MoveAlongSurfaceResult> moved = query.moveAlongSurface(a.result.getRandomRef(), p,
                    new float[] {p[0] + 0.1f, p[1], p[2] + 0.05f}, filter);
            long t3 = System.nanoTime();
            nearest[i] = (t1 - t0) / 1e6;
            ray[i] = (t2 - t1) / 1e6;
            move[i] = (t3 - t2) / 1e6;
            if (hit.failed() || moved.failed()) {
                throw new IllegalStateException("query failed");
            }
        }
        report.accept("Queries, 1000 each: nearest " + stats(nearest) + " ms, raycast 6.7 m " + stats(ray)
                + " ms, moveAlongSurface 0.1 m " + stats(move) + " ms");
    }

    /** Sliced searches: 100 paths advanced 64 nodes at a time; the longest slice. */
    private void sliced() {
        NavMeshQuery query = new NavMeshQuery(mesh);
        DefaultQueryFilter filter = new DefaultQueryFilter();
        NavMeshQuery.FRand random = new NavMeshQuery.FRand(9);
        double[] slices = new double[100];
        int same = 0;
        for (int i = 0; i < 100; i++) {
            Result<FindRandomPointResult> a = query.findRandomPoint(filter, random);
            Result<FindRandomPointResult> b = query.findRandomPoint(filter, random);
            double longest = 0;
            query.initSlicedFindPath(a.result.getRandomRef(), b.result.getRandomRef(), a.result.getRandomPt(),
                    b.result.getRandomPt(), filter, 0);
            while (true) {
                long t0 = System.nanoTime();
                Result<Integer> r = query.updateSlicedFindPath(64);
                longest = Math.max(longest, (System.nanoTime() - t0) / 1e6);
                if (!r.status.isInProgress()) {
                    break;
                }
            }
            Result<List<Long>> path = query.finalizeSlicedFindPath();
            Result<List<Long>> whole = query.findPath(a.result.getRandomRef(), b.result.getRandomRef(),
                    a.result.getRandomPt(), b.result.getRandomPt(), filter);
            if (path.result.equals(whole.result)) {
                same++;
            }
            slices[i] = longest;
        }
        report.accept("Sliced findPath, 64 nodes a slice: longest slice of each search " + stats(slices)
                + " ms; same as findPath in " + same + " of 100");
    }

    /** Item 6: a crate moved into the open strip; its tile rebuilt from scratch, on the main thread and a worker. */
    private void crateRebuild() {
        double[] main = new double[5];
        double[] worker = new double[5];
        for (int i = 0; i < 5; i++) {
            Geometry moved = TestLevel.build();
            moved.add(TestLevel.crate(TestLevel.CRATE_X + i * 2f, TestLevel.CRATE_Z));
            SimpleInputGeomProvider input = NavBuild.input(moved);
            int tx = (int) ((TestLevel.CRATE_X + i * 2f - min[0]) / 32f);
            int tz = (int) ((TestLevel.CRATE_Z - min[2]) / 32f);
            long t0 = System.nanoTime();
            MeshData data = tiles.tile(input, min, max, tx, tz, true);
            mesh.removeTile(mesh.getTileRefAt(tx, tz, 0));
            mesh.addTile(data, 0, 0);
            main[i] = (System.nanoTime() - t0) / 1e6;
            double[] timed = new double[1];
            Thread thread = new Thread(() -> {
                long w0 = System.nanoTime();
                tiles.tile(input, min, max, tx, tz, true);
                timed[0] = (System.nanoTime() - w0) / 1e6;
            }, "nav-worker");
            thread.start();
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            worker[i] = timed[0];
        }
        report.accept("Crate moved, its tile rebuilt and replaced: main thread " + stats(main) + " ms, worker "
                + stats(worker) + " ms");
    }

    /**
     * Item 6 with the tile cache (FastLZ, no LZ4): layers built once, then a box obstacle added and moved. Tiles of 48
     * cells (14.4 m) as recast4j's own tests: at 32 m (107 cells) building a cached tile fails inside the library.
     * For a fair comparison the same small tile is also rebuilt from scratch.
     */
    private void tileCache() {
        NavBuild tiles = new NavBuild(0.3f, 14.4f);
        int[] count = tiles.tileCount(min, max);
        double[] rebuild = new double[5];
        for (int i = 0; i < 5; i++) {
            Geometry moved = TestLevel.build();
            moved.add(TestLevel.crate(TestLevel.CRATE_X + i * 2f, TestLevel.CRATE_Z));
            SimpleInputGeomProvider input = NavBuild.input(moved);
            long t0 = System.nanoTime();
            tiles.tile(input, min, max, (int) ((TestLevel.CRATE_X + i * 2f) / 14.4f), (int) (TestLevel.CRATE_Z / 14.4f),
                    true);
            rebuild[i] = (System.nanoTime() - t0) / 1e6;
        }
        RecastBuilder builder = new RecastBuilder();
        TileCacheParams params = new TileCacheParams();
        System.arraycopy(min, 0, params.orig, 0, 3);
        params.cs = tiles.cellSize;
        params.ch = NavBuild.CELL_HEIGHT;
        params.width = tiles.config.tileSizeX;
        params.height = tiles.config.tileSizeZ;
        params.walkableHeight = NavBuild.AGENT_HEIGHT;
        params.walkableRadius = NavBuild.AGENT_RADIUS;
        params.walkableClimb = NavBuild.AGENT_CLIMB;
        params.maxSimplificationError = 1.3f;
        params.maxTiles = count[0] * count[1] * 4;
        params.maxObstacles = 128;
        NavMeshParams navParams = new NavMeshParams();
        System.arraycopy(min, 0, navParams.orig, 0, 3);
        navParams.tileWidth = params.width * params.cs;
        navParams.tileHeight = params.height * params.cs;
        navParams.maxTiles = 256;
        navParams.maxPolys = 1 << 14;
        NavMesh cached = new NavMesh(navParams, NavBuild.VERTS_PER_POLY);
        TileCache cache = new TileCache(params, new TileCacheStorageParams(ByteOrder.LITTLE_ENDIAN, true), cached,
                TileCacheCompressorFactory.get(true), p -> Arrays.fill(p.polyFlags, 0, p.polyCount, NavBuild.WALK));
        TileCacheBuilder compressor = new TileCacheBuilder();
        long t0 = System.nanoTime();
        int layers = 0;
        int bytes = 0;
        try {
            for (int z = 0; z < count[1]; z++) {
                for (int x = 0; x < count[0]; x++) {
                    HeightfieldLayerSet set = builder.buildLayers(levelInput,
                            new RecastBuilderConfig(tiles.config, min, max, x, z));
                    for (int i = 0; set != null && i < set.layers.length; i++) {
                        HeightfieldLayer layer = set.layers[i];
                        TileCacheLayerHeader header = new TileCacheLayerHeader();
                        header.magic = TileCacheLayerHeader.DT_TILECACHE_MAGIC;
                        header.version = TileCacheLayerHeader.DT_TILECACHE_VERSION;
                        header.tx = x;
                        header.ty = z;
                        header.tlayer = i;
                        System.arraycopy(layer.bmin, 0, header.bmin, 0, 3);
                        System.arraycopy(layer.bmax, 0, header.bmax, 0, 3);
                        header.width = layer.width;
                        header.height = layer.height;
                        header.minx = layer.minx;
                        header.maxx = layer.maxx;
                        header.miny = layer.miny;
                        header.maxy = layer.maxy;
                        header.hmin = layer.hmin;
                        header.hmax = layer.hmax;
                        byte[] data = compressor.compressTileCacheLayer(header, layer.heights, layer.areas,
                                layer.cons, ByteOrder.LITTLE_ENDIAN, true);
                        bytes += data.length;
                        long ref = cache.addTile(data, 0);
                        cache.buildNavMeshTile(ref);
                        layers++;
                    }
                }
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        double build = (System.nanoTime() - t0) / 1e6;
        double[] add = new double[5];
        long previous = 0;
        for (int i = 0; i < 5; i++) {
            float cx = TestLevel.CRATE_X + i * 2f;
            long a0 = System.nanoTime();
            if (previous != 0) {
                cache.removeObstacle(previous);
            }
            previous = cache.addBoxObstacle(new float[] {cx - 0.75f, 0f, TestLevel.CRATE_Z - 0.75f},
                    new float[] {cx + 0.75f, 1.2f, TestLevel.CRATE_Z + 0.75f});
            int updates = 0;
            while (!cache.update()) {
                updates++;
            }
            add[i] = (System.nanoTime() - a0) / 1e6;
        }
        report.accept(String.format("Tile cache, 14.4 m tiles: %d layers, %d KB compressed, built in %.0f ms; a crate"
                + " moved (obstacle removed and added, tiles rebuilt) %s ms; %d polygons; the same 14.4 m tile rebuilt"
                + " from scratch %s ms", layers, bytes / 1024, build, stats(add), NavBuild.polygons(cached),
                stats(rebuild)));
    }

    private void saving() {
        long t0 = System.nanoTime();
        byte[] bytes = NavBuild.write(mesh);
        long t1 = System.nanoTime();
        NavMesh read = NavBuild.read(bytes);
        long t2 = System.nanoTime();
        report.accept(String.format("Saved mesh: %d KB, written in %.0f ms, read in %.0f ms; same: %b",
                bytes.length / 1024, (t1 - t0) / 1e6, (t2 - t1) / 1e6, NavBuild.hash(read) == NavBuild.hash(mesh)));
    }

    static float dist(float[] a, float[] b) {
        float dx = a[0] - b[0], dz = a[2] - b[2];
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /** "median / 95% / worst". */
    static String stats(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return String.format("%.2f / %.2f / %.2f", sorted[sorted.length / 2],
                sorted[Math.min(sorted.length - 1, (int) (sorted.length * 0.95))], sorted[sorted.length - 1]);
    }

    static double sum(double[] values) {
        double s = 0;
        for (double v : values) {
            s += v;
        }
        return s;
    }
}
