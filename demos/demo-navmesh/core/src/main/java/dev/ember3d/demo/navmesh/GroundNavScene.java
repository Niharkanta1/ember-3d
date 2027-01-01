package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.nav.CrowdDrawing;
import dev.ember3d.nav.NavMeshDrawing;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.render.GraphicsSettings;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * "Ground" (F3-101): generated ground streamed as the player runs, with two teams after it: red on the grid's flow
 * fields, blue in a crowd on a streamed navmesh. "View" draws the grid, the mesh or both.
 */
final class GroundNavScene extends NavDemoScene {

    private static final String[] VIEWS = {"mesh and grid", "mesh", "grid", "none"};
    private static final List<String> GRASS_KINDS = List.of("short", "tall", "flowers");
    private static final float GRASS_FADE_START = 0.7f;
    private static final long FIRST_SEED = 7L;
    private static final float RUN_SPEED = 8f;
    /** Where a run turns round, metres from the world's middle; the mesh ends at {@link GroundWorld#REACH}. */
    private static final float TURN_AT = 850f;
    private static final float GRID_DRAWN = 18f;
    private static final Color BLOCKED = new Color(1f, 0.3f, 0.3f, 0.6f);

    private GroundWorld land;
    private GroundTeams teams;
    private int player;
    private float runX;
    private float runZ;
    private float direction = 1f;
    private long seed = FIRST_SEED;
    private float distance;
    private boolean started;

    GroundNavScene(NavMeshDemo.Options options) {
        super(options);
    }

    @Override
    int build(EngineContext context) {
        GraphicsSettings g = context.renderer().graphics();
        context.renderer().materials().get("material.grass").set("fadeStart", g.grassFadeEnd * GRASS_FADE_START)
                .set("fadeEnd", g.grassFadeEnd);
        land = new GroundWorld(world(), context.events(), context.assets(), context.prefabs(), seed,
                new GroundWorld.Detail(g.areasDrawn, g.grassDensity,
                        Set.copyOf(GRASS_KINDS.subList(0, Math.min(g.grassKinds, GRASS_KINDS.size())))), meter);
        land.prime(land.camp.x, land.camp.z);
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        teams = new GroundTeams(world(), context.events(), context.prefabs(), land, meter);
        teams.backend.crowd().setPlanEvery(options.planEvery);
        player = context.prefabs().spawn(world(), run == null ? "prefab.walker" : "prefab.player", land.camp.x,
                land.camp.y + 0.05f, land.camp.z);
        world().setName(player, "player");
        runX = land.camp.x;
        runZ = land.camp.z;
        context.renderer().seeThrough().setEnabled(true);
        return player;
    }

    @Override
    void addButtons() {
        addButton("Teams", () -> teams.setUp(player));
    }

    @Override
    void play(float delta) {
        if (context().input().justPressed("next")) {
            teams.setUp(player);
        }
        follow(delta);
    }

    private void follow(float delta) {
        Vector3 p = world().get(player, Transform.class).position;
        context().renderer().seeThrough().setFocus(p.x, p.y + 1f, p.z);
        land.update(p.x, p.z, delta);
        if (!started && land.complete(p.x, p.z)) {   // the mesh's first tiles are there
            started = true;
            teams.setUp(player);
        }
        teams.update(player, delta);
    }

    @Override
    boolean pilot(float seconds, float delta) {
        runX += direction * RUN_SPEED * delta;
        distance += RUN_SPEED * delta;
        if (Math.abs(runX) > TURN_AT) {
            direction = -Math.signum(runX);
        }
        Transform t = world().get(player, Transform.class);
        float h = land.ground.heightAt(runX, runZ);
        t.position.set(runX, Float.isNaN(h) ? t.position.y : h, runZ);
        t.setRotation(direction * 90f, 0f, 0f);
        follow(delta);
        return land.complete(runX, runZ);
    }

    @Override
    String[] views() {
        return VIEWS;
    }

    @Override
    void drawView(int view) {
        DebugOverlay debug = context().debug();
        if (view <= 1) {
            NavMeshDrawing.draw(land.mesh, debug, true, true);
            CrowdDrawing.draw(teams.backend.crowd(), debug);
        }
        if (view == 0 || view == 2) {
            drawGrid(debug);
        }
    }

    /** The grid's blocked cells near the player. */
    private void drawGrid(DebugOverlay debug) {
        NavGrid grid = land.grid.grid();
        Vector3 p = world().get(player, Transform.class).position;
        float half = grid.cellSize() * 0.4f;
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                float cx = grid.centerX(x);
                float cz = grid.centerZ(z);
                if (Math.abs(cx - p.x) > GRID_DRAWN || Math.abs(cz - p.z) > GRID_DRAWN || grid.isWalkable(x, z)) {
                    continue;
                }
                float h = land.ground.heightAt(cx, cz) + 0.1f;
                debug.line(cx - half, h, cz - half, cx + half, h, cz + half, BLOCKED);
                debug.line(cx - half, h, cz + half, cx + half, h, cz - half, BLOCKED);
            }
        }
    }

    @Override
    String status() {
        return String.format(Locale.ROOT, "seed %d, %d areas, %d mesh tiles   |   at you: red (grid) %d of %d, "
                        + "blue (navmesh) %d of %d", seed, land.ground.areaCount(), land.mesh.tileCount(),
                teams.reached(teams.red, player), teams.red.size, teams.reached(teams.blue, player),
                teams.blue.size);
    }

    @Override
    String outcome() {
        return String.format(Locale.ROOT, "%.0f m, seed %d, red %d, blue %d", distance, seed, teams.red.size,
                teams.blue.size);
    }

    @Override
    int agents() {
        return GroundTeams.EACH;
    }

    @Override
    boolean walkers() {
        return true;
    }

    @Override
    protected void exit() {
        context().renderer().seeThrough().setEnabled(false);
        if (land != null) {
            land.dispose();
        }
    }
}
