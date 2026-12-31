package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.SenseQueries;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavObstacles;

/**
 * Two teams of {@value #EACH} hunters after the player on the same generated ground (F3-101): the red ones by kit.ai's
 * {@code SwarmSystem} on the grid's flow fields, as in demo-ground; the blue ones as walkers in a crowd on the navmesh.
 * Both see the player wherever it is, and one left far behind starts again near it.
 */
final class GroundTeams {

    static final int EACH = 12;
    private static final int NEAREST = 16;
    /** Farther than this from the player it starts again, metres; the grid reaches 48 m. */
    private static final float LEFT_BEHIND = 40f;
    private static final float LOOK_EVERY = 0.5f;
    /** This near to the player a hunter has reached it, metres. */
    static final float REACHED = 3f;

    private final World world;
    private final PrefabLibrary prefabs;
    private final GroundWorld land;
    final Collision collision;
    final NavMeshBackend backend;
    private final NavObstacles obstacles;
    final IntArray red = new IntArray();
    final IntArray blue = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector3 found = new Vector3();
    private float lookIn = LOOK_EVERY;
    private int tries;

    /** Adds the systems of both teams and of all characters. {@code meter} may be null. */
    GroundTeams(World world, EventBus events, PrefabLibrary prefabs, GroundWorld land, NavBudgetMeter meter) {
        this.world = world;
        this.prefabs = prefabs;
        this.land = land;
        collision = new Collision(world, events);
        backend = new NavMeshBackend(land.mesh, NavQuery.DEFAULT_NODES, new NavCrowd(land.mesh));
        TowerLevel.prices(backend.filter(0));
        obstacles = new NavObstacles(world, land.grid.grid(), land.hunter.radius);
        SenseQueries all = (looker, eye, target, mask) -> true;
        world.addSystem(new PerceptionSystem(world, all, events));
        world.addSystem(obstacles);
        if (meter != null) {
            world.addSystem(meter.beforeGrid(world));
        }
        world.addSystem(new SwarmSystem(world, all, land.grid.grid(), land.ground::heightAt));
        if (meter != null) {
            world.addSystem(meter.afterGrid(world));
            world.addSystem(meter.beforeCrowd(world));
        }
        NavKitBridge.addSystems(world, events, backend);
        if (meter != null) {
            world.addSystem(meter.afterCrowd(world));
        }
        world.addSystem(new CharacterControllerSystem(world, events, new FloorCharacters(world, collision, land)));
        world.addSystem(new CollisionSystem(world, collision));
    }

    /**
     * Sets both teams up around the player, turn by turn, where one can walk to it without jumping; the old ones go.
     * Both also jump up banks of a metre: the mesh's over the links its builder finds (F3-179).
     */
    void setUp(int player) {
        clear(red);
        clear(blue);
        Vector3 p = world.get(player, Transform.class).position;
        obstacles.updateAll();
        NavAgent onFoot = new NavAgent();
        onFoot.jumpHeight = 0f;
        onFoot.maxDrop = 0f;
        FlowField ways = new FlowField(land.grid.grid(), onFoot);
        ways.setGoal(p.x, p.z);
        ways.update();
        for (int i = 0; i < EACH * 20 && red.size + blue.size < 2 * EACH; i++) {
            float angle = i * 137.5f;
            float away = NEAREST + i * 5f % 12f;
            float x = p.x + away * MathUtils.sinDeg(angle);
            float z = p.z + away * MathUtils.cosDeg(angle);
            if (ways.reachable(x, z) && !land.ground.isUnderWater(x, z)) {
                spawn(blue.size < red.size, x, land.ground.heightAt(x, z), z, player);
            }
        }
    }

    private void spawn(boolean onMesh, float x, float y, float z, int player) {
        int e = prefabs.spawn(world, onMesh ? "prefab.hunter-mesh" : "prefab.hunter-grid", x, y + 0.05f, z);
        if (onMesh) {
            world.get(e, Walker.class).follow(player);
        }
        (onMesh ? blue : red).add(e);
    }

    private void clear(IntArray team) {
        for (int i = 0; i < team.size; i++) {
            world.destroy(team.get(i));
        }
        team.clear();
    }

    /** Each frame: now and then one that was left behind, or has no way, starts again near the player. */
    void update(int player, float delta) {
        lookIn -= delta;
        if (lookIn > 0f || red.size + blue.size == 0) {
            return;
        }
        lookIn = LOOK_EVERY;
        Vector3 p = world.get(player, Transform.class).position;
        if (!again(red, false, p, player)) {
            again(blue, true, p, player);
        }
    }

    private boolean again(IntArray team, boolean onMesh, Vector3 p, int player) {
        for (int i = 0; i < team.size; i++) {
            boolean lost = onMesh && world.get(team.get(i), Walker.class).state == Walker.State.NO_WAY;
            if (!lost && flat(world.get(team.get(i), Transform.class).position, p) < LEFT_BEHIND) {
                continue;
            }
            float angle = ++tries * 137.5f;
            at.set(p.x + NEAREST * MathUtils.sinDeg(angle), 0f, p.z + NEAREST * MathUtils.cosDeg(angle));
            at.y = land.ground.heightAt(at.x, at.z);
            if (!Float.isNaN(at.y) && !land.ground.isUnderWater(at.x, at.z) && backend.nearestWalkable(at, 0, found)
                    && flat(at, found) < 0.5f && Math.abs(at.y - found.y) < 1f) {
                world.destroy(team.removeIndex(i));
                spawn(onMesh, at.x, at.y, at.z, player);
                return true;
            }
        }
        return false;
    }

    private static float flat(Vector3 a, Vector3 b) {
        return (float) Math.hypot(a.x - b.x, a.z - b.z);
    }

    /** How many of a team stand by the player. */
    int reached(IntArray team, int player) {
        int n = 0;
        for (int i = 0; i < team.size; i++) {
            n += world.get(team.get(i), Transform.class).position
                    .dst(world.get(player, Transform.class).position) < REACHED ? 1 : 0;
        }
        return n;
    }
}
