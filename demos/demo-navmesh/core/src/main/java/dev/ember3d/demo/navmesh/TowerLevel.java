package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavBuilds;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;

/**
 * The hand-made level with its baked navmesh (F3-101), for the scenes "Tower" and "Crowd" and the tests: courtyard,
 * building, bridge, ledges, tower and pools of {@code make_level.py}. When the mesh in the assets is not of this level
 * it builds one, which takes a moment. The scene disposes it.
 */
final class TowerLevel implements Disposable {

    static final String LEVEL = "level.tower";
    static final String BAKED = "nav.tower";
    static final String SETTINGS = "nav.bake";
    /** What wading costs beside dry ground. */
    static final float WATER_COST = 3f;

    static final Vector3 START = new Vector3(0f, 0f, 2f);
    /** The crowd's two gates, west and east of the courtyard with its doorway of 4 m. */
    static final Vector3 GATE_WEST = new Vector3(-27f, 0f, -3f);
    static final Vector3 GATE_EAST = new Vector3(17f, 0f, -3f);
    static final Vector3 TOWER_TOP = new Vector3(6f, 5.2f, -34f);
    static final Vector3 UPPER_FLOOR = new Vector3(-20f, 3.4f, -30f);
    static final Vector3 HALL = new Vector3(-22f, 0f, -21f);
    static final Vector3 ON_BRIDGE = new Vector3(24f, 4f, 20.5f);
    static final Vector3 UNDER_BRIDGE = new Vector3(24f, 0f, 20.5f);
    static final Vector3 LOW_LEDGE = new Vector3(37f, 1f, -4f);
    static final Vector3 HIGH_LEDGE = new Vector3(39f, 3f, -31f);

    private static final Log LOG = Log.get("demo");

    final Level level;
    final LevelFloors floors;
    /** The settings the mesh was baked with; the game uses the same file. */
    final NavMeshSettings settings;
    final NavLevelInput source;
    final NavMesh mesh;
    final NavBuilds builds;
    /** The mesh came out of the assets; else it was built here. */
    final boolean baked;
    /** What making the mesh from its bytes took, or building it. */
    final float meshMillis;

    TowerLevel(World world, Assets assets, PrefabLibrary prefabs) {
        level = new LevelLoader(assets, prefabs).load(world, LEVEL);
        floors = new LevelFloors(world, level, assets);
        settings = NavMeshSettings.read(assets.get(SETTINGS, JsonValue.class).get("meshes").child.get("settings"));
        source = new NavLevelInput(assets);
        NavInput input = new NavInput();
        source.add(level, input);
        source.setTiling(settings, null);
        long start = System.nanoTime();
        NavMesh read = assets.contains(BAKED)
                ? NavMeshBytes.readBaked(assets.get(BAKED, byte[].class), settings, input) : null;
        baked = read != null;
        mesh = baked ? read : new NavMeshBuilder(settings).build(input);
        meshMillis = (System.nanoTime() - start) / 1e6f;
        if (!baked) {
            LOG.warn("The level's navmesh is missing or old and was built now; run bakeNavMeshes -Pgame=demo-navmesh");
        }
        builds = new NavBuilds(settings);
    }

    /** The filter of all who walk here. */
    static NavFilter prices(NavFilter filter) {
        filter.setCost(NavAreas.WATER, WATER_COST);
        return filter;
    }

    /** Where a node of the level is. */
    Vector3 position(World world, String node, Vector3 out) {
        return out.set(world.get(level.find(node), Transform.class).position);
    }

    @Override
    public void dispose() {
        builds.dispose();
        mesh.dispose();
    }
}
