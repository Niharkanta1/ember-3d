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
import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.physics.Physics;

/**
 * Enemies that see, hear and follow the player over uneven ground (F3-085). They stay within a square of
 * {@link #SIZE} metres, whose grid is marked here in a simple way until grids are built from ground (F3-086): a cell is
 * blocked where an edge is higher than a hunter jumps, under water, and where something stands.
 */
final class SwarmShow {

    /** The square's side in metres. */
    static final float SIZE = 48f;
    /** The hunters' layer in their prefab; the camera looks through it when they crowd round the player. */
    static final int LAYER = 1;
    private static final float CELL = 0.5f;
    private static final int CELLS = Math.round(SIZE / CELL);
    private static final int COUNT = 24;
    /** The highest edge the grid leaves open: what a hunter jumps onto, metres. */
    private static final float JUMP = 1.05f;
    /** The rise from one cell to the next from which it is an edge. */
    private static final float STEEP = CELL * 1.25f;
    /** A ball this big, so high above the ground, meets what stands there but no slope that can be walked. */
    private static final float ROOM = 0.4f;
    private static final float ROOM_HEIGHT = 0.9f;

    private final World world;
    private final EngineContext context;
    private final Physics physics;
    private final Ground ground;
    private final SenseQueries senses;
    private final IntArray made = new IntArray();
    private final IntArray found = new IntArray();
    private final float[] heights = new float[CELLS * CELLS];
    private final Vector3 at = new Vector3();
    /** Around the first place asked for; null before. */
    private NavGrid grid;

    SwarmShow(World world, EngineContext context, Physics physics, Ground ground) {
        this.world = world;
        this.context = context;
        this.physics = physics;
        this.ground = ground;
        senses = new PhysicsSenses(physics);
        world.addSystem(new PerceptionSystem(world, senses, context.events()));
    }

    /** Whether hunters can be set up around here: anywhere the first time, then near the middle of the square. */
    boolean covers(float x, float z) {
        return grid == null || Math.abs(x - middleX()) < SIZE / 4f && Math.abs(z - middleZ()) < SIZE / 4f;
    }

    float middleX() {
        return grid.originX() + SIZE / 2f;
    }

    float middleZ() {
        return grid.originZ() + SIZE / 2f;
    }

    /** Sets hunters up around the player, where there is a way to them; the ones of the last time go. */
    void setUp(int player) {
        clear();
        Vector3 p = world.get(player, Transform.class).position;
        if (grid == null) {
            grid = new NavGrid(CELLS, CELLS, CELL, p.x - SIZE / 2f, p.z - SIZE / 2f);
            world.addSystem(new SwarmSystem(world, senses, grid, ground::heightAt));
        }
        mark(player);
        FlowField ways = new FlowField(grid);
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

    private void mark(int player) {
        for (int c = 0; c < heights.length; c++) {
            float x = grid.centerX(c % CELLS);
            float z = grid.centerZ(c / CELLS);
            heights[c] = ground.heightAt(x, z);
            boolean open = !Float.isNaN(heights[c]) && !ground.isUnderWater(x, z);
            if (open) {
                physics.overlapSphere(at.set(x, heights[c] + ROOM_HEIGHT, z), ROOM, ~0, found);
                open = found.size == 0 || found.size == 1 && found.first() == player;
            }
            grid.setWalkable(c % CELLS, c / CELLS, open);
        }
        for (int i = 0; i < CELLS; i++) {
            markLine(i * CELLS, 1);
            markLine(i, CELLS);
        }
    }

    /** Blocks the edges along a row or a column. */
    private void markLine(int first, int stride) {
        int start = 0;
        for (int i = 1; i <= CELLS; i++) {
            float change = i == CELLS ? 0f : heights[first + i * stride] - heights[first + (i - 1) * stride];
            float edge = heights[first + (i - 1) * stride] - heights[first + start * stride];
            if (Math.abs(change) >= STEEP && (edge == 0f || change > 0f == edge > 0f)) {
                continue;   // the edge goes on
            }
            if (Math.abs(edge) > JUMP) {
                for (int k = start; k < i; k++) {
                    int c = first + k * stride;
                    grid.setWalkable(c % CELLS, c / CELLS, false);
                }
            }
            start = Math.abs(change) >= STEEP ? i - 1 : i;
        }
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
