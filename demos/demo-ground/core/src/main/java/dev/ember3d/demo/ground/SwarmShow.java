package dev.ember3d.demo.ground;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.SenseQueries;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundNav;
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavObstacles;
import dev.ember3d.physics.Physics;

/**
 * Enemies that see, hear and follow the player over uneven ground (F3-085), on a grid of 96 x 96 m that moves along
 * with the player (F3-086): they take ramps, drop down low edges, jump onto low ones and go round what stands there.
 */
final class SwarmShow {

    /** The hunters' layer in their prefab; the camera looks through it when they crowd round the player. */
    static final int LAYER = 1;
    private static final int COUNT = 24;
    /** World cells of 32 m along a side of the grid. */
    private static final int SIZE = 3;
    /** Below all ground: one left behind where the ground is gone. */
    private static final float LOWEST = -40f;

    private final World world;
    private final EngineContext context;
    private final Ground ground;
    private final GroundNav nav;
    private final NavObstacles obstacles;
    /** What the hunters' prefab can do, for where to put them. */
    private final NavAgent hunter = new NavAgent();
    private final IntArray made = new IntArray();

    SwarmShow(World world, EngineContext context, Physics physics, Ground ground) {
        this.world = world;
        this.context = context;
        this.ground = ground;
        hunter.jumpHeight = 1.05f;
        nav = new GroundNav(ground, hunter, SIZE);
        obstacles = new NavObstacles(world, nav.grid(), hunter.radius);
        SenseQueries senses = new PhysicsSenses(physics);
        world.addSystem(new PerceptionSystem(world, senses, context.events()));
        world.addSystem(obstacles);
        world.addSystem(new SwarmSystem(world, senses, nav.grid(), ground::heightAt));
    }

    /** Each frame, after the streamer: the grid follows the player. */
    void update(int player) {
        Vector3 p = world.get(player, Transform.class).position;
        nav.update(p.x, p.z);
        for (int i = made.size - 1; i >= 0; i--) {
            int e = made.get(i);
            if (world.isAlive(e) && world.get(e, Transform.class).position.y < LOWEST) {
                world.destroy(e);
            }
        }
    }

    /** Sets hunters up around the player, where there is a way to them; the ones of the last time go. */
    void setUp(int player) {
        clear();
        Vector3 p = world.get(player, Transform.class).position;
        nav.updateAll(p.x, p.z);
        obstacles.updateAll();
        FlowField ways = new FlowField(nav.grid(), hunter);
        ways.setGoal(p.x, p.z);
        ways.update();
        for (int i = 0; i < COUNT * 4 && made.size < COUNT; i++) {
            float angle = i * 137.5f;
            float away = 8f + i * 5f % 12f;
            float x = p.x + away * MathUtils.sinDeg(angle);
            float z = p.z + away * MathUtils.cosDeg(angle);
            if (ways.reachable(x, z)) {
                made.add(context.prefabs().spawn(world, "prefab.hunter", x, ground.heightAt(x, z) + 0.05f, z));
            }
        }
    }

    void clear() {
        for (int i = 0; i < made.size; i++) {
            if (world.isAlive(made.get(i))) {
                world.destroy(made.get(i));
            }
        }
        made.clear();
    }

    int count() {
        return made.size;
    }

    /** What they are up to, for the caption. */
    String status() {
        int alive = 0;
        int see = 0;
        int hear = 0;
        for (int i = 0; i < made.size; i++) {
            Senses s = world.isAlive(made.get(i)) ? world.get(made.get(i), Senses.class) : null;
            if (s != null) {
                alive++;
                see += s.seeing ? 1 : 0;
                hear += s.hears ? 1 : 0;
            }
        }
        return "hunters " + alive + ", " + see + " see you, " + hear + " heard a shot";
    }
}
