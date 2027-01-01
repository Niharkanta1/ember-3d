package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.nav.GroundNavSource;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.CoverPlanner;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundNav;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.PrefabScatterSpawner;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.Scatterer;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.StreamSettings;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.kit.procgen.WorldStreamer;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavLinkRules;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavStreamer;
import dev.ember3d.navgrid.NavAgent;
import java.util.Set;

/**
 * Generated ground with both kinds of navigation over it (F3-101): demo-ground's areas, themes, props and cover, the
 * grid that moves along with the player, and a navmesh whose tiles are streamed around it. The scene disposes it.
 */
final class GroundWorld implements Disposable, FloorCharacters.Floors {

    /** The grid's side in areas of 32 m. */
    static final int GRID_AREAS = 3;
    /** How far the mesh reaches from the world's middle, metres: as many tiles as one can have. */
    static final float REACH = 1000f;
    /** Every tile this near to the player has to be there. */
    static final float NEAR = 32f;
    /** What the mesh's hunters jump with the 1.4 m and 4 m/s of their prefab, metres. */
    private static final float HUNTER_GAP = 1f;
    private static final float HUNTER_RISE = 1f;
    /** Ground slots made before the start, so that walking makes no GL meshes. */
    private static final int PREPARED = 16;

    /** How much of the ground is drawn: by the graphics level. */
    record Detail(int areas, float grassDensity, Set<String> grassKinds) {
    }

    final Ground ground = new Ground();
    final WorldStreamer streamer;
    final GroundBuilder builder;
    final GroundNav grid;
    /** What the grid's hunters can do. */
    final NavAgent hunter = new NavAgent();
    final NavMesh mesh;
    final NavBuilds builds;
    final NavStreamer navStreamer;
    private final GroundNavSource source;
    final Vector3 camp = new Vector3();
    private final WaterSheets water;
    private final NavBudgetMeter meter;

    /** @param meter null, or measures the tiles taken in */
    GroundWorld(World world, EventBus events, Assets assets, PrefabLibrary prefabs, long seed, Detail detail,
            NavBudgetMeter meter) {
        this.meter = meter;
        SectorGenerator generator = new SectorGenerator(
                ProcgenRules.parse(assets.get("world.rules", JsonValue.class), "world/rules.json"),
                AreaModules.parse(assets.get("world.areas", JsonValue.class), "world/areas.json"));
        GroundRule rule = new GroundRule(seed, Themes.load(assets, "theme."));
        water = new WaterSheets(assets);
        builder = new GroundBuilder(assets, rule, ground, water, "material.ground");
        builder.prepare(PREPARED);
        PlanarFootprints footprints = new PlanarFootprints(prefabs);
        PrefabScatterSpawner spawner = new PrefabScatterSpawner(prefabs, footprints, (table, s) -> null);
        builder.setScattering(new Scatterer(footprints), spawner);
        CoverPlanner cover = new CoverPlanner(footprints);
        cover.setGrassDensity(detail.grassDensity());
        cover.setGrassKinds(detail.grassKinds());
        builder.setCover(cover, spawner);
        float half = GroundRule.CELL_SIZE / 2f;
        float load = Math.max(64f, (64f + half) * (float) Math.sqrt(detail.areas() / 12f) - half);
        streamer = new WorldStreamer(world, events, generator, seed, builder,
                new StreamSettings(GroundRule.CELL_SIZE, load, load * 1.5f, 2, 1f));
        SectorLayout layout = generator.generate(seed, 0, 0);
        AreaPlan safe = rule.plan(layout, layout.safeRoom());
        camp.set(safe.hubXMm() / 1000f, 0f, safe.hubZMm() / 1000f);

        hunter.jumpHeight = 1.05f;
        grid = new GroundNav(ground, hunter, GRID_AREAS);
        NavMeshSettings settings = new NavMeshSettings();
        settings.links = new NavLinkRules();   // up and down the banks, as the grid's hunters do (F3-179)
        settings.links.maxJump = HUNTER_GAP;
        settings.links.maxRise = HUNTER_RISE;
        mesh = new NavMesh(settings, new BoundingBox(new Vector3(-REACH, -50f, -REACH),
                new Vector3(REACH, 100f, REACH)));
        builds = new NavBuilds(settings);
        source = new GroundNavSource(ground, settings).setProps(builder).watchProps(world);
        navStreamer = new NavStreamer(mesh, source, builds, events);
        navStreamer.keepRadius = 48f;
        navStreamer.dropRadius = 80f;
    }

    /** Makes the ground around a point at once; the mesh's tiles come over the next frames. */
    void prime(float x, float z) {
        streamer.prime(x, z);
        grid.updateAll(x, z);
        camp.y = ground.heightAt(camp.x, camp.z);
    }

    /** Each frame: ground, grid and mesh follow the player. */
    void update(float x, float z, float delta) {
        streamer.update(x, z);
        grid.update(x, z);
        source.update(delta);
        int before = mesh.version();
        long start = System.nanoTime();
        navStreamer.update(x, z);
        if (meter != null && mesh.version() != before) {
            meter.tile(start);
        }
    }

    /** Whether every tile within {@link #NEAR} is in the mesh where there is ground. */
    boolean complete(float x, float z) {
        for (int tz = mesh.tileZ(z - NEAR); tz <= mesh.tileZ(z + NEAR); tz++) {
            for (int tx = mesh.tileX(x - NEAR); tx <= mesh.tileX(x + NEAR); tx++) {
                float size = mesh.settings().tileSize;
                float dx = MathUtils.clamp(x, tx * size, (tx + 1) * size) - x;
                float dz = MathUtils.clamp(z, tz * size, (tz + 1) * size) - z;
                if (dx * dx + dz * dz <= NEAR * NEAR && !mesh.hasTile(tx, tz)
                        && ground.areaAt((tx + 0.5f) * size, (tz + 0.5f) * size) != null) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public void at(float x, float z, FloatArray out) {
        float h = ground.heightAt(x, z);
        if (!Float.isNaN(h)) {
            out.add(h);
        }
    }

    @Override
    public float waterLevel(float x, float z) {
        AreaGround area = ground.areaAt(x, z);
        return area == null || !ground.isUnderWater(x, z) ? Float.NaN : area.plan().theme().waterLevel();
    }

    @Override
    public void dispose() {
        streamer.unloadAll();
        builder.dispose();
        water.dispose();
        builds.dispose();
        mesh.dispose();
    }
}
