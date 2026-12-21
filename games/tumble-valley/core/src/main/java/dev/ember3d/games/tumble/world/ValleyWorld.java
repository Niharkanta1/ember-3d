package dev.ember3d.games.tumble.world;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectFloatMap;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.physics.PhysicsFootprints;
import dev.ember3d.kit.physics.PhysicsGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.CoverPlanner;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.kit.procgen.PlaceRules;
import dev.ember3d.kit.procgen.PlaceSpawner;
import dev.ember3d.kit.procgen.PrefabFootprints;
import dev.ember3d.kit.procgen.PrefabScatterSpawner;
import dev.ember3d.kit.procgen.Scatterer;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.StreamSettings;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.procgen.WorldStreamer;
import dev.ember3d.physics.Physics;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelLoader;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The valley for one playing scene (F3-091): sector (0, 0) of the world of a seed, its areas of generated ground in
 * three themes by depth with the hand-made places set in, built around the player a few steps a frame (F3-078 to
 * F3-090), with props, grass and trees as the graphics level allows (F3-083). Owns the rule, builder, streamer and
 * the record of visited areas, and releases them in {@link #dispose()}.
 *
 * <pre>{@code
 * ValleyWorld valley = new ValleyWorld(world, events, assets, prefabs, physics, data, flags, seed, detail);
 * valley.prime(valley.start(at));   // behind the loading screen
 * valley.update(player.x, player.z);  // every frame
 * }</pre>
 */
public final class ValleyWorld {

    /** The valley is this sector of the world. */
    public static final int SECTOR_X = 0;
    public static final int SECTOR_Z = 0;
    /** The role of the boss's arena (F3-092) in {@code world/rules.json}'s specials. */
    public static final String BOSS_ROLE = "boss";
    public static final String GROUND_MATERIAL = "material.ground";
    /** Ground slots made before the start, so that walking makes no GL meshes. */
    static final int PREPARED = 16;
    /** Until F3-093's items: every loot table gives a supply box. */
    /** The items of tests and tools that bring none: every loot table places a supply box. */
    private static final LootRoller LOOT = (table, seed) -> "prefab.supply";
    /** How high a loose item hovers, metres, as items dropped by enemies and props do. */
    private static final float PICKUP_LIFT = 0.5f;
    private static final PrefabFootprints.Footprint PICKUP = new PrefabFootprints.Footprint(0.35f, 0.4f, PICKUP_LIFT);
    /** The grass kinds of the themes, the shortest first: a graphics level plants the first few. */
    private static final List<String> GRASS_KINDS = List.of("short", "tall", "flowers");

    /** How much of the valley a device draws and plants (F3-083). */
    public record Detail(int areasDrawn, float grassDensity, int grassKinds) {

        public Detail {
            if (areasDrawn < 1) {
                throw new IllegalArgumentException("areasDrawn must be at least 1 (was " + areasDrawn + ")");
            }
        }

        /** The detail of a graphics level's settings. */
        public static Detail of(GraphicsSettings graphics) {
            return new Detail(graphics.areasDrawn, graphics.grassDensity, graphics.grassKinds);
        }
    }

    private final long seed;
    private final GroundRule rule;
    private final Ground ground = new Ground();
    private final GroundBuilder builder;
    private final WorldStreamer streamer;
    private final WorldState state;
    private final SectorLayout layout;
    private final ValleyEdges edges = new ValleyEdges();
    private final AreaVisits visits;
    private final World world;
    private float worstStepMillis;
    private String worstStepName = "";
    private final ObjectFloatMap<String> worstSteps = new ObjectFloatMap<>();
    private float updateStepMillis;
    private String updateStepName = "";
    private boolean disposed;

    public ValleyWorld(World world, EventBus events, Assets assets, PrefabLibrary prefabs, Physics physics,
            ValleyData data, WorldFlags flags, long seed, Detail detail) {
        this(world, events, assets, prefabs, physics, data, flags, seed, detail, LOOT);
    }

    /** As above, with the items the areas' detours hold: {@code loot} gives the prefab of a loot table's item. */
    public ValleyWorld(World world, EventBus events, Assets assets, PrefabLibrary prefabs, Physics physics,
            ValleyData data, WorldFlags flags, long seed, Detail detail, LootRoller loot) {
        Objects.requireNonNull(loot, "loot");
        this.world = Objects.requireNonNull(world, "world");
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(detail, "detail");
        this.seed = seed;
        rule = data.rule(seed);
        builder = new GroundBuilder(assets, rule, ground, new PhysicsGround(physics), GROUND_MATERIAL);
        builder.prepare(PREPARED);
        builder.setStepListener(this::stepped);
        // the places are checked by ValleyWorldTest over many seeds, not while playing (F3-090)
        LevelLoader places = new LevelLoader(assets, prefabs);
        for (PlaceRules place : rule.places().list()) {
            places.prepare(place.id);   // read now, not in a step while playing (F3-094)
        }
        builder.setPlaces(PlaceSpawner.of(places), null);
        PrefabFootprints footprints = pickupsHover(prefabs, new PhysicsFootprints(prefabs));
        PrefabScatterSpawner spawner = new PrefabScatterSpawner(prefabs, footprints, loot);
        builder.setScattering(new Scatterer(footprints), spawner);
        CoverPlanner cover = new CoverPlanner(footprints);
        cover.setGrassDensity(detail.grassDensity());
        cover.setGrassKinds(Set.copyOf(GRASS_KINDS.subList(0, Math.min(detail.grassKinds(), GRASS_KINDS.size()))));
        builder.setCover(cover, spawner);
        state = new WorldState(world, events, flags);   // before the streamer, which tells it of areas
        streamer = new WorldStreamer(world, events, data.generator(), seed, builder, streaming(detail.areasDrawn()));
        layout = data.generator().generate(seed, SECTOR_X, SECTOR_Z);
        prepareLargerAreas(data);
        edges.build(world, layout.grid());
        visits = new AreaVisits(events, streamer, state, ground);
    }

    /**
     * Streaming that keeps about {@code areas} areas around the player, at about a millisecond a frame. Within 64 m
     * there are 12; the number grows with the square of the distance, measured from the middle of the player's area.
     */
    static StreamSettings streaming(int areas) {
        float half = GroundRule.CELL_SIZE / 2f;
        float load = Math.max(half, (64f + half) * (float) Math.sqrt(areas / 12f) - half);
        return new StreamSettings(GroundRule.CELL_SIZE, load, load * 1.5f, 2, 1f);
    }

    /** Builds everything near (x, z) at once: behind the loading screen, before the player is placed. */
    public void prime(float x, float z) {
        streamer.prime(x, z);
        resetWorstStep();   // the prime's steps are all in one frame, behind the start
    }

    /** Streams for a frame around the player at (x, z), and marks the area the player is in as visited. */
    public void update(float x, float z) {
        updateStepMillis = 0f;
        updateStepName = "";
        streamer.update(x, z);
        visits.update(x, z);
    }

    /** The middle of the safe place, where a new game starts, on the ground once primed. */
    public Vector3 start(Vector3 out) {
        return hub(layout.safeRoom(), out);
    }

    /**
     * A 64-bit FNV-1a hash of the valley: its layout and every height sample of every area, in millimetres, for
     * comparing a seed on desktop and the phone (F3-091 criterion 2). It plans the areas again, so call it once.
     */
    public long hash() {
        return hash(rule, layout);
    }

    /** The {@link #hash()} of the valley of {@code seed}, without building it. */
    public static long hash(ValleyData data, long seed) {
        return hash(data.rule(seed), data.generator().generate(seed, SECTOR_X, SECTOR_Z));
    }

    private static long hash(GroundRule rule, SectorLayout layout) {
        long h = layout.hash();
        for (int r = 0; r < layout.roomCount(); r++) {
            AreaPlan plan = rule.plan(layout, r);
            for (int z = 0; z < plan.samplesZ(); z++) {
                for (int x = 0; x < plan.samplesX(); x++) {
                    int v = rule.heightMm(plan, plan.minSampleX() + x, plan.minSampleZ() + z);
                    for (int b = 0; b < 4; b++) {
                        h ^= (v >>> (b * 8)) & 0xff;
                        h *= 0x100000001b3L;
                    }
                }
            }
        }
        return h;
    }

    /**
     * Makes pool slots for the rooms of each size behind the loading screen, as many as the valley's sector and the
     * eight around it (which the streamer also loads at the edges) have of that size, at most {@link #PREPARED}; the
     * one-cell rooms already have {@link #PREPARED}. A slot made while playing creates its GL mesh in one area step,
     * 4 to 6 ms on desktop for the rooms of two cells against the 2 ms budget (F3-094).
     */
    private void prepareLargerAreas(ValleyData data) {
        ObjectIntMap<Long> rooms = new ObjectIntMap<>();
        for (int sx = SECTOR_X - 1; sx <= SECTOR_X + 1; sx++) {
            for (int sz = SECTOR_Z - 1; sz <= SECTOR_Z + 1; sz++) {
                SectorLayout sector = sx == SECTOR_X && sz == SECTOR_Z ? layout
                        : data.generator().generate(seed, sx, sz);
                for (int r = 0; r < sector.roomCount(); r++) {
                    AreaPlan plan = rule.plan(sector, r);
                    rooms.getAndIncrement(((long) plan.samplesX() << 32) | plan.samplesZ(), 0, 1);
                }
            }
        }
        for (ObjectIntMap.Entry<Long> size : rooms) {
            builder.prepare(Math.min(PREPARED, size.value), (int) (size.key >>> 32), (int) (long) size.key);
        }
    }

    /** The room of the boss's arena in the valley's layout, or -1 if the rules made none. */
    public int bossRoom() {
        for (int r = 0; r < layout.roomCount(); r++) {
            if (BOSS_ROLE.equals(layout.room(r).role())) {
                return r;
            }
        }
        return -1;
    }

    /** The middle of a room of the valley; its height is the ground's where built, else the planned hub's. */
    public Vector3 hub(int room, Vector3 out) {
        AreaPlan plan = rule.plan(layout, room);
        float x = plan.hubXMm() / 1000f;
        float z = plan.hubZMm() / 1000f;
        float h = ground.heightAt(x, z);
        return out.set(x, Float.isNaN(h) ? plan.hubHeightMm() / 1000f : h, z);
    }

    /**
     * Footprints read from the prefabs' bodies, and for a pickup with no body (an item of the detours' loot, F3-093) a
     * small one that hovers {@link #PICKUP_LIFT} above the ground, as dropped items do.
     */
    private static PrefabFootprints pickupsHover(PrefabLibrary prefabs, PrefabFootprints bodies) {
        return prefab -> {
            JsonValue c = prefabs.contains(prefab) ? prefabs.data(prefab).get("components") : null;
            if (c != null && c.has("Pickup") && !c.has("RigidBody")) {
                return PICKUP;
            }
            return bodies.footprint(prefab);
        };
    }

    private void stepped(String name, long nanos) {
        float ms = nanos / 1e6f;
        if (ms > updateStepMillis) {
            updateStepMillis = ms;
            updateStepName = name;
        }
        if (ms > worstStepMillis) {
            worstStepMillis = ms;
            worstStepName = name;
        }
        if (ms > worstSteps.get(name, 0f)) {
            worstSteps.put(name, ms);   // the builder's names are constants: no new key after the first of each
        }
    }

    /** The longest step of each kind since {@link #resetWorstStep()}, in milliseconds (F3-094); do not change it. */
    public ObjectFloatMap<String> worstSteps() {
        return worstSteps;
    }

    /** The longest streaming step of the last {@link #update}, in milliseconds; 0 when there was none (F3-094). */
    public float updateStepMillis() {
        return updateStepMillis;
    }

    /** What that step was, or an empty string. */
    public String updateStepName() {
        return updateStepName;
    }

    /** The longest streaming step since {@link #resetWorstStep()}, in milliseconds (F3-091 criterion 5: 2 ms). */
    public float worstStepMillis() {
        return worstStepMillis;
    }

    /** What that step was. */
    public String worstStepName() {
        return worstStepName;
    }

    public void resetWorstStep() {
        worstStepMillis = 0f;
        worstStepName = "";
        worstSteps.clear();
    }

    /** The plan of the area the player was last in, or null before the first {@link #update}. */
    public AreaPlan currentArea() {
        return visits.current();
    }

    public long seed() {
        return seed;
    }

    public Ground ground() {
        return ground;
    }

    public GroundRule rule() {
        return rule;
    }

    public SectorLayout layout() {
        return layout;
    }

    /**
     * Whether a layout (as a {@code RoomEntered} carries it) is of the valley's own sector; the streamer keeps its own
     * copy of it, so compare by this and not by identity.
     */
    public boolean isHome(SectorLayout other) {
        return other != null && other.sectorX() == SECTOR_X && other.sectorZ() == SECTOR_Z;
    }

    public WorldStreamer streamer() {
        return streamer;
    }

    public WorldState state() {
        return state;
    }

    /** What scattered the props, for tests. */
    GroundBuilder builder() {
        return builder;
    }

    /** The builder's ground models made so far, for the debug line. */
    public int groundModels() {
        return builder.slotCount();
    }

    /** Unloads every area and frees the ground meshes, the walls and the record of visits; once. */
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        streamer.unloadAll();
        builder.dispose();
        edges.clear(world);
        state.dispose();
    }
}
