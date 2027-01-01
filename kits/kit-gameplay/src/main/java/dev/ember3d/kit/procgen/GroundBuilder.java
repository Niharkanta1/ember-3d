package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.navgrid.NavObstacle;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Builds the areas of a generated world as uneven ground (F3-078), over several frames each: the heights in strips of
 * up to 17 rows, the mesh in strips of up to 33 rows, the upload, the collision in its {@linkplain
 * GroundCollision#pieces pieces}, the entity. A strip ends early once its step has used the {@linkplain #setStepBudget
 * budget} (1 ms), so one area of 1 x 1 cells takes at least nine steps, more on a slow device or with collision in
 * pieces. Models and arrays come from a pool and are reused for areas of the same size, so no GL mesh is made while
 * playing once the pool is warm ({@link #prepare}).
 *
 * <pre>{@code
 * GroundBuilder builder = new GroundBuilder(assets, rule, ground, new PhysicsGround(physics), "material.ground");
 * builder.prepare(5);
 * WorldStreamer streamer = new WorldStreamer(world, events, generator, seed, builder, StreamSettings.defaults(32f));
 * }</pre>
 *
 * Every socket piece is open ground or rim, so {@link #buildPiece} makes none. Single-threaded.
 */
@PublicApi
public final class GroundBuilder implements StagedRoomBuilder {

    /** Told the name and time of every step, for measurements. */
    @FunctionalInterface
    public interface StepListener {
        void stepped(String name, long nanos);
    }

    /** The most rows of heights a step makes; fewer once the step has used its {@link #setStepBudget budget}. */
    public static final int HEIGHT_ROWS = 17;
    /** The most rows of mesh a step makes; fewer once the step has used its budget. */
    public static final int MESH_ROWS = 33;
    /** The time a heights or mesh step may use before it stops at the end of a row, in milliseconds (default). */
    public static final float STEP_BUDGET_MILLIS = 1f;
    /** How far the skirt hangs below the edges, in metres. */
    public static final float SKIRT = 1f;
    /** Planned objects spawned a step at most; fewer when the step budget runs out first. */
    public static final int SPAWN_PER_STEP = 10;
    /** The last attempt of an area's scattering; one more failed check is an error. */
    public static final int MAX_ATTEMPT = 8;
    /** Trees spawned a step at most (F3-080); fewer when the step budget runs out first. */
    public static final int TREES_PER_STEP = 24;
    /** A step longer than this is logged, in milliseconds. */
    public static final float SLOW_STEP_MILLIS = 2f;

    private static final Log LOG = Log.get("procgen");

    private final Assets assets;
    private final GroundRule rule;
    private final Ground ground;
    private final GroundCollision collision;
    private final String material;
    private final List<Slot> slots = new ArrayList<>();
    private StepListener listener = (name, nanos) -> { };
    private long budgetNanos = (long) (STEP_BUDGET_MILLIS * 1_000_000f);
    private int slotsMade;
    private Scatterer scatterer;
    private ScatterSpawner spawner;
    private final AreaChecks checks = new AreaChecks();
    private final CheckReport report = new CheckReport();
    private final Map<String, ScatterRules> scatterRules = new HashMap<>();
    private CoverPlanner coverPlanner;
    private ScatterSpawner trunkSpawner;
    /** Each theme's cover, by theme id (F3-080). */
    private final Map<String, CoverRules> coverRules = new HashMap<>();
    private PlaceSpawner placeSpawner;
    private PlaceChecks placeChecks;
    private final Matrix4 placement = new Matrix4();

    /**
     * An object as it was made (F3-179): a scattered prop, or an object of a hand-made place that hangs on no other.
     *
     * @param object what was planned, or null for one of a place
     * @param x where its entity was put, world metres
     */
    public record Made(int entity, Scattered object, float x, float y, float z) {
    }

    /** One reusable area: its model, its mesh arrays and its heights. */
    private final class Slot {
        final String modelId;
        final MeshData mesh;
        final AreaGround area;
        final Array<Scattered> planned = new Array<>();
        final List<Made> made = new ArrayList<>();
        /** The area's grass and trees (F3-080), and how many of {@link #planned} are its trunks. */
        final CoverArea cover = new CoverArea();
        CoverRules coverRules;
        int fixed;
        boolean uploaded;
        boolean busy;
        SectorLayout layout;
        int room = -1;

        Slot(int samplesX, int samplesZ) {
            modelId = "ground.area-" + slotsMade++;
            int vertices = samplesX * samplesZ + 2 * (samplesX + samplesZ);
            int edges = 2 * (samplesX - 1) + 2 * (samplesZ - 1);
            int indices = (samplesX - 1) * (samplesZ - 1) * 6 + edges * 12;
            mesh = new MeshData(vertices, indices, false);
            area = new AreaGround(samplesX, samplesZ);
            indices(samplesX, samplesZ);
        }

        boolean fits(int samplesX, int samplesZ) {
            return area.samplesX() == samplesX && area.samplesZ() == samplesZ;
        }

        /** The triangles never change: the grid split from -X,-Z to +X,+Z, then the skirt from both sides. */
        private void indices(int w, int d) {
            short[] out = mesh.indices;
            int n = 0;
            for (int z = 0; z + 1 < d; z++) {
                for (int x = 0; x + 1 < w; x++) {
                    int a = z * w + x;
                    int b = a + 1;
                    int c = a + w;
                    int e = c + 1;
                    n = put(out, n, a, c, e);
                    n = put(out, n, a, e, b);
                }
            }
            int skirt = w * d;
            for (int side = 0; side < 4; side++) {
                int count = (side & 1) == 0 ? w : d;
                for (int k = 0; k + 1 < count; k++) {
                    int top0 = edgeVertex(w, d, side, k);
                    int top1 = edgeVertex(w, d, side, k + 1);
                    int low0 = skirt + k;
                    int low1 = skirt + k + 1;
                    n = put(out, n, top0, low0, low1);
                    n = put(out, n, top0, low1, top1);
                    n = put(out, n, top0, low1, low0);
                    n = put(out, n, top0, top1, low1);
                }
                skirt += count;
            }
        }
    }

    public GroundBuilder(Assets assets, GroundRule rule, Ground ground, GroundCollision collision, String material) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.rule = Objects.requireNonNull(rule, "rule");
        this.ground = Objects.requireNonNull(ground, "ground");
        this.collision = Objects.requireNonNull(collision, "collision");
        this.material = material;
    }

    /** Makes {@code areas} slots of 1 x 1 cells with their models now, behind the loading screen. */
    public void prepare(int areas) {
        int n = GroundRule.SAMPLES_PER_CELL + 1;
        prepare(areas, n, n);
    }

    /**
     * Makes free slots for areas of {@code samplesX} x {@code samplesZ} height samples (an {@link AreaPlan}'s) with
     * their models now, behind the loading screen, until {@code areas} are free. A slot made while playing creates a
     * GL mesh, which took 4 to 6 ms in one step on desktop (F3-094).
     */
    public void prepare(int areas, int samplesX, int samplesZ) {
        if (samplesX < 2 || samplesZ < 2) {
            throw new IllegalArgumentException("An area needs at least 2 x 2 samples, given " + samplesX + " x "
                    + samplesZ);
        }
        int free = 0;
        for (Slot s : slots) {
            free += !s.busy && s.fits(samplesX, samplesZ) ? 1 : 0;
        }
        for (int i = free; i < areas; i++) {
            Slot s = new Slot(samplesX, samplesZ);
            assets.createModel(s.modelId, s.mesh);
            s.uploaded = true;
            slots.add(s);
        }
    }

    /**
     * The time a heights or mesh step may use before it stops at the end of a row (default
     * {@value #STEP_BUDGET_MILLIS} ms). Each such step makes at least one row and at most {@link #HEIGHT_ROWS} or
     * {@link #MESH_ROWS}, so a slow device takes more, shorter steps for the same ground.
     */
    public void setStepBudget(float millis) {
        if (!(millis > 0f)) {
            throw new IllegalArgumentException("The step budget must be above 0 ms (was " + millis + ")");
        }
        budgetNanos = (long) Math.min(Long.MAX_VALUE, millis * 1_000_000.0);
    }

    /**
     * Strews props and items over every area after its ground (F3-079): each theme's {@code "props"} names the JSON
     * asset of its {@link ScatterRules}, read and checked now. Each area's distance fields, ground check, plan and
     * checks run in steps within the step budget, and the area is scattered again with the next attempt when a check
     * fails; then {@code spawner} makes up to {@value #SPAWN_PER_STEP} objects a step, fewer when the budget runs out.
     *
     * @throws ProcgenException if a theme's rules are missing or invalid, or name a prefab without a footprint
     */
    public GroundBuilder setScattering(Scatterer scatterer, ScatterSpawner spawner) {
        Objects.requireNonNull(scatterer, "scatterer");
        Objects.requireNonNull(spawner, "spawner");
        Map<String, ScatterRules> loaded = new HashMap<>();
        for (Theme theme : rule.themes().list()) {
            String id = theme.props();
            if (id == null || loaded.containsKey(id)) {
                continue;
            }
            if (!assets.contains(id)) {
                throw new ProcgenException("Cannot scatter", List.of("theme '" + theme.id() + "' names the scatter"
                        + " rules \"" + id + "\", which the manifest does not list"));
            }
            ScatterRules rules = ScatterRules.parse(assets.get(id, JsonValue.class), assets.path(id));
            scatterer.check(rules);
            loaded.put(id, rules);
        }
        scatterRules.clear();
        scatterRules.putAll(loaded);
        this.scatterer = scatterer;
        this.spawner = spawner;
        return this;
    }

    /**
     * Covers every area with grass and trees (F3-080): each theme's {@code "grass"} and {@code "trees"} name the JSON
     * assets of its {@link CoverRules} (the grass of the one, the trees of the other; both may be one file), read and
     * checked now. The cover is planned after the heights, in steps within the step budget, so the canopies' shade
     * reaches the ground's colours; trunks join the scattered props in the checks (F3-079), and after the props one
     * step makes each grass kind's entity and {@code trunks} makes up to {@value #TREES_PER_STEP} trees a step, each a
     * model entity with an instanced {@link Model} and a trunk from its prefab.
     *
     * @throws ProcgenException if a theme's rules are missing or invalid, or name a trunk without a footprint
     */
    public GroundBuilder setCover(CoverPlanner planner, ScatterSpawner trunks) {
        Objects.requireNonNull(planner, "planner");
        Objects.requireNonNull(trunks, "trunks");
        Map<String, CoverRules> files = new HashMap<>();
        Map<String, CoverRules> byTheme = new HashMap<>();
        for (Theme theme : rule.themes().list()) {
            CoverRules grass = coverFile(theme, theme.grass(), files);
            CoverRules trees = coverFile(theme, theme.trees(), files);
            if (grass == null && trees == null) {
                continue;
            }
            CoverRules rules = CoverRules.combine(grass, trees);
            planner.check(rules);
            byTheme.put(theme.id(), rules);
        }
        coverRules.clear();
        coverRules.putAll(byTheme);
        this.coverPlanner = planner;
        this.trunkSpawner = trunks;
        return this;
    }

    private CoverRules coverFile(Theme theme, String id, Map<String, CoverRules> files) {
        if (id == null) {
            return null;
        }
        CoverRules rules = files.get(id);
        if (rules == null) {
            if (!assets.contains(id)) {
                throw new ProcgenException("Cannot cover the ground", List.of("theme '" + theme.id() + "' names the"
                        + " cover rules \"" + id + "\", which the manifest does not list"));
            }
            rules = CoverRules.parse(assets.get(id, JsonValue.class), assets.path(id));
            files.put(id, rules);
        }
        return rules;
    }

    /**
     * Makes the objects of areas built from hand-made places (F3-090) with {@code spawner}, after the area's scattered
     * props and cover in steps within the step budget, moved and turned onto the place's floor (for keep places, each set
     * on the ground);
     * {@code checks}, when not null, checks each place over its area's ground first and refuses it with a
     * {@link ProcgenException}. Without this, places shape the ground but have no objects. Returns this.
     */
    public GroundBuilder setPlaces(PlaceSpawner spawner, PlaceChecks checks) {
        this.placeSpawner = Objects.requireNonNull(spawner, "spawner");
        this.placeChecks = checks;
        return this;
    }

    /** The objects planned for a loaded area (debug views, saving); empty when it has none. Trunks are not listed. */
    public List<Scattered> scatteredOf(AreaGround area) {
        for (Slot s : slots) {
            if (s.busy && s.area == area) {
                List<Scattered> list = new ArrayList<>(s.planned.size);
                for (int i = s.fixed; i < s.planned.size; i++) {
                    list.add(s.planned.get(i));
                }
                return list;
            }
        }
        return List.of();
    }

    /**
     * The props of a loaded area and the objects of its place with their entities, which may have moved or be gone by
     * now; empty when it has none. Items and trunks are not listed. A view, good until the area is unloaded.
     */
    public List<Made> madeOf(AreaGround area) {
        for (Slot s : slots) {
            if (s.busy && s.area == area) {
                return Collections.unmodifiableList(s.made);
            }
        }
        return List.of();
    }

    /** The grass and trees of a loaded area (debug views, tests); null when it has none. */
    public CoverArea coverOf(AreaGround area) {
        for (Slot s : slots) {
            if (s.busy && s.area == area) {
                return s.coverRules == null ? null : s.cover;
            }
        }
        return null;
    }

    /** Called with every step's name and time. */
    public void setStepListener(StepListener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    /** Pool slots made so far (tests, the debug overlay). */
    public int slotCount() {
        return slots.size();
    }

    /** Releases every pooled model; the builder must not be used afterwards. */
    public void dispose() {
        for (Slot s : slots) {
            if (s.busy && s.area.plan() != null && ground.areaAt(s.area.minX() + 1f, s.area.minZ() + 1f) == s.area) {
                ground.remove(s.area);
            }
            if (s.uploaded) {
                assets.unload(s.modelId);
            }
        }
        slots.clear();
    }

    /**
     * @throws IllegalArgumentException if the streamer's cell size is not {@link GroundRule#CELL_SIZE}
     */
    @Override
    public RoomJob start(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement) {
        checkCell(layout, room, placement);
        AreaPlan plan = rule.plan(layout, room.index());
        Slot slot = take(plan.samplesX(), plan.samplesZ());
        slot.area.reset(plan);
        slot.planned.clear();
        slot.made.clear();
        slot.fixed = 0;
        slot.coverRules = coverPlanner == null ? null : coverRules.get(plan.theme().id());
        slot.layout = layout;
        slot.room = room.index();
        return new Job(world, slot);
    }

    /**
     * Builds the ground of {@code plan} at once, without the streamer: heights, mesh and entity, with collision when the
     * builder has it, but no scattering, cover or place objects; its entities go to {@code out}. For tools: the map
     * editor shows a hand-made place on such sample ground (F3-090). The area stays until {@link #dispose}.
     */
    public AreaGround buildSample(World world, AreaPlan plan, IntArray out) {
        Slot slot = take(plan.samplesX(), plan.samplesZ());
        slot.area.reset(plan);
        slot.planned.clear();
        slot.made.clear();
        slot.fixed = 0;
        slot.coverRules = null;
        slot.layout = null;
        slot.room = -1;
        Job job = new Job(world, slot);
        job.sample = true;
        while (!job.step(out)) {
            // one step after another
        }
        return slot.area;
    }

    @Override
    public void roomUnloaded(SectorLayout layout, int room) {
        for (Slot s : slots) {
            if (s.busy && s.layout == layout && s.room == room) {
                ground.remove(s.area);
                release(s);
                return;
            }
        }
    }

    @Override
    public int buildPiece(World world, Piece kind, float x, float z, float yawDegrees) {
        return World.NONE;
    }

    private Slot take(int samplesX, int samplesZ) {
        for (Slot s : slots) {
            if (!s.busy && s.fits(samplesX, samplesZ)) {
                s.busy = true;
                return s;
            }
        }
        Slot s = new Slot(samplesX, samplesZ);
        s.busy = true;
        slots.add(s);
        return s;
    }

    private static void release(Slot s) {
        s.busy = false;
        s.layout = null;
        s.room = -1;
    }

    private static void checkCell(SectorLayout layout, SectorLayout.Room room, Matrix4 placement) {
        float x = placement.val[Matrix4.M03];
        float z = placement.val[Matrix4.M23];
        int cx = layout.worldCellX(room);
        int cz = layout.worldCellZ(room);
        if (Math.abs(x - cx * GroundRule.CELL_SIZE) > 0.01f || Math.abs(z - cz * GroundRule.CELL_SIZE) > 0.01f) {
            float size = cx != 0 ? x / cx : z / cz;
            throw new IllegalArgumentException("GroundBuilder needs the streamer's cell size to be "
                    + GroundRule.CELL_SIZE + " m (StreamSettings.cellSize is " + size + " m)");
        }
    }

    /** The steps of one area. */
    private final class Job implements RoomJob {

        private static final int HEIGHTS = 0;
        private static final int COVER = 1;
        private static final int MESH = 2;
        private static final int UPLOAD = 3;
        private static final int COLLISION = 4;
        private static final int FIELDS = 5;
        private static final int GROUND_CHECK = 6;
        private static final int PLAN = 7;
        private static final int CHECK = 8;
        private static final int SPAWN = 9;
        private static final int GRASS = 10;
        private static final int TREES = 11;
        private static final int PLACE = 12;
        private static final int ENTITY = 13;
        private static final int DONE = 14;

        private final World world;
        private final Slot slot;
        private int phase = HEIGHTS;
        private int row;
        private ScatterRules rules;
        private int attempt;
        /** The place's objects under way, or null before its first step. */
        private PlaceSpawner.Making making;
        /** A sample for tools: no scattering and no place objects. */
        private boolean sample;

        Job(World world, Slot slot) {
            this.world = world;
            this.slot = slot;
        }

        @Override
        public boolean step(IntArray out) {
            long start = System.nanoTime();
            String name;
            AreaGround area = slot.area;
            int d = area.samplesZ();
            switch (phase) {
                case HEIGHTS -> {
                    int last = Math.min(d, row + HEIGHT_ROWS);
                    do {
                        area.fill(rule, row, row + 1);
                        row++;
                    } while (row < last && System.nanoTime() - start < budgetNanos);
                    if (row == d) {
                        phase = slot.coverRules == null ? MESH : COVER;
                        row = 0;
                    }
                    name = "heights";
                }
                case COVER -> {
                    if (row == 0) {
                        coverPlanner.start(area, slot.coverRules, rule.worldSeed(), slot.cover);
                        row = 1;
                    }
                    if (coverPlanner.step(start + budgetNanos)) {
                        phase = MESH;
                        row = 0;
                    }
                    name = "cover";
                }
                case MESH -> {
                    int last = Math.min(d, row + MESH_ROWS);
                    do {
                        vertices(area, slot.coverRules == null ? null : slot.cover, slot.mesh, row, row + 1);
                        row++;
                    } while (row < last && System.nanoTime() - start < budgetNanos);
                    if (row == d) {
                        skirt(area, slot.mesh);
                        phase = UPLOAD;
                        row = 0;
                    }
                    name = "mesh";
                }
                case UPLOAD -> {
                    if (slot.uploaded) {
                        assets.updateModel(slot.modelId, slot.mesh);
                    } else {
                        assets.createModel(slot.modelId, slot.mesh);
                        slot.uploaded = true;
                    }
                    phase = COLLISION;
                    name = "upload";
                }
                case COLLISION -> {
                    int pieces = collision.pieces(area);
                    do {   // within half the budget, as a piece cannot be left half made
                        collision.create(world, area, row, out);
                        row++;
                    } while (row < pieces - 1 && System.nanoTime() - start < budgetNanos / 2);
                    if (row >= pieces) {
                        rules = scatterer == null || sample ? null : scatterRules.get(area.plan().theme().props());
                        phase = rules != null ? FIELDS : slot.coverRules != null ? GRASS : last();
                        if (rules != null) {
                            scatterer.prepare(area);
                        }
                    }
                    name = "collision";
                }
                case FIELDS -> {
                    if (scatterer.prepareNext(start + budgetNanos)) {
                        phase = GROUND_CHECK;
                        row = 0;
                    }
                    name = "fields";
                }
                case GROUND_CHECK -> {
                    if (row == 0) {
                        scatterer.startGroundCheck(report);
                        row = 1;
                    }
                    if (scatterer.groundCheckNext(start + budgetNanos)) {
                        if (scatterer.groundResult() != AreaChecks.Failure.NONE) {
                            throw new ProcgenException("The ground cannot be walked", List.of(report.detail()
                                    + " over the bare ground: a fault of its paths (F3-078)"));
                        }
                        scatter(0);
                    }
                    name = "ground check";
                }
                case PLAN -> {
                    if (scatterer.planNext(start + budgetNanos)) {
                        phase = CHECK;
                        row = 0;
                    }
                    name = "plan";
                }
                case CHECK -> {
                    if (row == 0) {
                        checks.start(area, slot.planned, report);
                        row = 1;
                    }
                    if (checks.run(start + budgetNanos)) {
                        if (checks.result() == AreaChecks.Failure.NONE) {
                            area.setAttempt(attempt);
                            phase = SPAWN;
                            row = slot.fixed;   // trunks are made with their trees
                        } else if (attempt < MAX_ATTEMPT) {
                            LOG.debug(area.plan().name() + ", attempt " + attempt + ": " + report);
                            scatter(attempt + 1);
                        } else {
                            throw new ProcgenException("Cannot scatter " + area.plan().name(), List.of((MAX_ATTEMPT
                                    + 1) + " attempts failed; the last: " + report));
                        }
                    }
                    name = "check";
                }
                case SPAWN -> {
                    int last = Math.min(slot.planned.size, row + SPAWN_PER_STEP);
                    while (row < last) {
                        spawn(slot.planned.get(row++), out);
                        if (System.nanoTime() - start >= budgetNanos) {
                            break;
                        }
                    }
                    if (row >= slot.planned.size) {
                        phase = slot.coverRules != null ? GRASS : last();
                        row = 0;
                    }
                    name = "spawn";
                }
                case GRASS -> {
                    CoverArea cover = slot.cover;
                    for (int k = 0; k < cover.grassKinds(); k++) {
                        ModelInstances grass = cover.grass(k);
                        if (grass.count() == 0) {
                            continue;
                        }
                        int e = world.create();
                        world.add(e, new Transform()).teleport(area.minX(), cover.originY(), area.minZ());
                        world.add(e, grass);
                        world.setName(e, "grass " + slot.coverRules.grass().get(k).kind() + " "
                                + area.plan().name());
                        out.add(e);
                    }
                    phase = cover.treeCount() > 0 ? TREES : last();
                    row = 0;
                    name = "grass";
                }
                case TREES -> {
                    CoverArea cover = slot.cover;
                    int last = Math.min(cover.treeCount(), row + TREES_PER_STEP);
                    while (row < last) {
                        tree(cover.tree(row++), out);
                        if (System.nanoTime() - start >= budgetNanos) {
                            break;
                        }
                    }
                    if (row >= cover.treeCount()) {
                        phase = last();
                    }
                    name = "trees";
                }
                case PLACE -> {
                    if (place(area, start + budgetNanos, out)) {
                        phase = ENTITY;
                    }
                    name = "place";
                }
                case ENTITY -> {
                    int e = world.create();
                    world.add(e, new Transform()).teleport(area.minX(), 0f, area.minZ());
                    Model model = new Model(slot.modelId);
                    model.material = material;
                    world.add(e, model);
                    world.setName(e, "ground " + area.plan().name());
                    out.add(e);
                    ground.add(area);
                    phase = DONE;
                    name = "entity";
                }
                default -> throw new IllegalStateException("The ground of " + area.plan().name() + " is made");
            }
            long nanos = System.nanoTime() - start;
            listener.stepped(name, nanos);
            if (nanos > SLOW_STEP_MILLIS * 1_000_000f) {
                LOG.debug(String.format(java.util.Locale.ROOT, "%s of %s took %.2f ms", name, area.plan().name(),
                        nanos / 1e6f));
            }
            return phase == DONE;
        }

        /** The place's objects when the area has a place and places are made, else the ground's entity. */
        private int last() {
            return slot.area.plan().place() != null && placeSpawner != null && !sample ? PLACE : ENTITY;
        }

        /**
         * Checks the area's place, then makes its next objects into {@code out} until {@code deadline}; keep places'
         * objects are set down. Returns whether all are made.
         */
        private boolean place(AreaGround area, long deadline, IntArray out) {
            AreaPlan.Place place = area.plan().place();
            if (making == null) {
                String id = place.rules().id;
                if (placeChecks != null) {
                    placeChecks.require(MapFile.read(id, assets.get(id, JsonValue.class), new ArrayList<>()), area);
                }
                making = placeSpawner.begin(world, id, place.placement(placement));
            }
            int from = out.size;
            boolean made = making.step(deadline, out);
            if (place.rules().ground == PlaceRules.Ground.KEEP) {
                for (int i = from; i < out.size; i++) {
                    Transform t = world.get(out.get(i), Transform.class);
                    if (t != null && t.getParent() == World.NONE) {   // what is attached goes with its parent
                        float ground = area.heightAtLocal(t.position.x - area.minX(), t.position.z - area.minZ());
                        t.teleport(t.position.x, ground + t.position.y - place.floorY(), t.position.z);
                    }
                }
            }
            for (int i = from; i < out.size; i++) {
                Transform t = world.get(out.get(i), Transform.class);
                if (t != null && t.getParent() == World.NONE) {
                    slot.made.add(new Made(out.get(i), null, t.position.x, t.position.y, t.position.z));
                }
            }
            return made;
        }

        /** Spawns one planned object into {@code out}; a spawn that fails is logged and skipped. */
        private void spawn(Scattered o, IntArray out) {
            try {
                int e = spawner.spawn(world, o);
                if (e != World.NONE) {
                    out.add(e);
                    if (o.layer() == ScatterEntry.Layer.PROP) {
                        obstacle(e, o.radius());
                        slot.made.add(new Made(e, o, o.x(), o.y(), o.z()));
                    }
                }
            } catch (RuntimeException ex) {
                LOG.warn("Skipped object " + o.index() + " of " + slot.area.plan().name() + " ("
                        + (o.prefab() != null ? o.prefab() : o.loot()) + "): " + ex.getMessage());
            }
        }

        /** Makes one tree: its model entity, and its trunk from the prefab; a failure is logged and skipped. */
        private void tree(CoverTree t, IntArray out) {
            try {
                int e = world.create();
                Transform transform = world.add(e, new Transform());
                transform.teleport(t.x(), t.y(), t.z());
                transform.setRotation(t.yawDegrees(), 0f, 0f);
                transform.scale.set(t.scale(), t.scale(), t.scale());
                Model model = new Model(t.model());
                model.material = t.material();
                model.instanced = true;
                world.add(e, model);
                out.add(e);
                if (t.trunk() != null) {
                    int trunk = trunkSpawner.spawn(world, t.asObstacle());
                    if (trunk != World.NONE) {
                        out.add(trunk);
                        obstacle(trunk, t.radius());
                    }
                }
            } catch (RuntimeException ex) {
                LOG.warn("Skipped tree " + t.index() + " of " + slot.area.plan().name() + " (" + t.model() + "): "
                        + ex.getMessage());
            }
        }

        /** Keeps a prop out of the ways of enemies (F3-086), unless its prefab says how itself. */
        private void obstacle(int entity, float radius) {
            if (radius > 0f && !world.has(entity, NavObstacle.class)) {
                world.add(entity, new NavObstacle(radius));
            }
        }

        /** Plans the area again with attempt {@code a}; the trunks of its trees come first, the same each time. */
        private void scatter(int a) {
            attempt = a;
            scatterer.begin(slot.area, rules, Scatterer.seed(rule.worldSeed(), slot.area.plan(), a), slot.planned);
            slot.fixed = 0;
            if (slot.coverRules != null) {
                CoverArea cover = slot.cover;
                for (int i = 0; i < cover.treeCount(); i++) {
                    CoverTree t = cover.tree(i);
                    if (t.trunk() != null && t.radius() > 0f) {
                        scatterer.addFixed(t.asObstacle());
                        slot.fixed++;
                    }
                }
            }
            phase = PLAN;
        }

        @Override
        public void cancel() {
            if (phase == DONE) {
                ground.remove(slot.area);
            }
            release(slot);
        }
    }

    // ---- the mesh ----

    private final Color colour = new Color();
    private final Color other = new Color();

    /**
     * Positions, normals and colours of rows {@code from} to {@code to} (exclusive); the colours darkened by the
     * canopies' shade of {@code cover}, if any (F3-080).
     */
    private void vertices(AreaGround area, CoverArea cover, MeshData mesh, int from, int to) {
        int w = area.samplesX();
        Theme theme = area.plan().theme();
        float water = theme.waterLevel();
        for (int z = from; z < to; z++) {
            for (int x = 0; x < w; x++) {
                int v = z * w + x;
                float h = area.heightAt(v);
                mesh.positions[v * 3] = x * GroundRule.SAMPLE_SPACING;
                mesh.positions[v * 3 + 1] = h;
                mesh.positions[v * 3 + 2] = z * GroundRule.SAMPLE_SPACING;
                float gx = area.gradient(x, z, 1, 0);
                float gz = area.gradient(x, z, 0, 1);
                float length = (float) Math.sqrt(gx * gx + 1f + gz * gz);
                float ny = 1f / length;
                mesh.normals[v * 3] = -gx / length;
                mesh.normals[v * 3 + 1] = ny;
                mesh.normals[v * 3 + 2] = -gz / length;
                colourOf(theme, h, ny, area.onPath(x, z), water, colour, other);
                float dark = cover == null ? 1f : 1f - CoverPlanner.SHADE * cover.shade(x, z);
                mesh.colours[v * 4] = colour.r * dark;
                mesh.colours[v * 4 + 1] = colour.g * dark;
                mesh.colours[v * 4 + 2] = colour.b * dark;
                mesh.colours[v * 4 + 3] = 1f;
            }
        }
    }

    /** cos 50 and cos 30 degrees: steeper is cliff, then slope. */
    private static final float CLIFF_NY = 0.643f;
    private static final float SLOPE_NY = 0.866f;
    /** How far above the water the shore colour reaches, and where the high colour is full. */
    private static final float SHORE = 0.4f;
    private static final float HIGH = 8f;

    /** The ground's linear colour at sample (x, z) without shade, as the mesh has it: for grass roots (F3-080). */
    static void groundColour(AreaGround area, int x, int z, Color out, Color scratch) {
        float gx = area.gradient(x, z, 1, 0);
        float gz = area.gradient(x, z, 0, 1);
        float ny = 1f / (float) Math.sqrt(gx * gx + 1f + gz * gz);
        Theme theme = area.plan().theme();
        colourOf(theme, area.height(x, z), ny, area.onPath(x, z), theme.waterLevel(), out, scratch);
    }

    private static void colourOf(Theme theme, float h, float ny, boolean path, float water, Color colour,
            Color other) {
        if (ny < CLIFF_NY) {
            theme.linearColour(Theme.Part.CLIFF, colour);
        } else if (ny < SLOPE_NY) {
            theme.linearColour(Theme.Part.SLOPE, colour);
        } else if (path) {
            theme.linearColour(Theme.Part.PATH, colour);
        } else if (h < water + SHORE) {
            theme.linearColour(Theme.Part.SHORE, colour);
        } else {
            float t = Math.max(0f, Math.min(1f, (h - water) / HIGH));
            theme.linearColour(Theme.Part.LOW, colour).lerp(theme.linearColour(Theme.Part.HIGH, other), t);
        }
    }

    /** The skirt's vertices: each edge vertex again, {@link #SKIRT} lower. */
    private static void skirt(AreaGround area, MeshData mesh) {
        int w = area.samplesX();
        int d = area.samplesZ();
        int low = w * d;
        for (int side = 0; side < 4; side++) {
            int count = (side & 1) == 0 ? w : d;
            for (int k = 0; k < count; k++, low++) {
                int top = edgeVertex(w, d, side, k);
                System.arraycopy(mesh.positions, top * 3, mesh.positions, low * 3, 3);
                mesh.positions[low * 3 + 1] -= SKIRT;
                System.arraycopy(mesh.normals, top * 3, mesh.normals, low * 3, 3);
                System.arraycopy(mesh.colours, top * 4, mesh.colours, low * 4, 4);
            }
        }
    }

    /** The k-th vertex along an edge: 0 the -Z row, 1 the +X column, 2 the +Z row, 3 the -X column. */
    private static int edgeVertex(int w, int d, int side, int k) {
        return switch (side) {
            case 0 -> k;
            case 1 -> k * w + (w - 1);
            case 2 -> (d - 1) * w + k;
            default -> k * w;
        };
    }

    private static int put(short[] out, int n, int a, int b, int c) {
        out[n] = (short) a;
        out[n + 1] = (short) b;
        out[n + 2] = (short) c;
        return n + 3;
    }
}
