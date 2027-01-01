package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.nav.CrowdDrawing;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavMeshDrawing;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavQuery;
import java.util.Locale;

/**
 * "Tower" (F3-101): a hand-made level with a baked navmesh. Tap the ground to send the workers, a worker to pick it
 * alone, drag to pick several; E at a door opens it; walk into crates to push them. See {@link TowerPlay}.
 */
final class TowerScene extends NavDemoScene {

    private static final String[] VIEWS = {"mesh and crowd", "mesh", "crowd", "none"};
    /** Where a run sends the player and the workers. */
    private static final Vector3[] ROUND = {new Vector3(-9f, 0f, -3f), TowerLevel.HALL, new Vector3(-14f, 0f, 20f),
        new Vector3(8f, 0f, 20.5f), TowerLevel.ON_BRIDGE, new Vector3(41f, 0f, 20.5f), TowerLevel.LOW_LEDGE,
        new Vector3(14f, 0f, -24f), new Vector3(0f, 0f, 0f)};
    private static final Vector3[] ERRANDS = {TowerLevel.TOWER_TOP, TowerLevel.UPPER_FLOOR, TowerLevel.ON_BRIDGE,
        TowerLevel.LOW_LEDGE, new Vector3(-44f, 0f, 45f)};
    private static final Vector3 CORNER_A = new Vector3(-46f, 0f, 46f);
    private static final Vector3 CORNER_B = new Vector3(46f, 0f, -46f);
    private static final float PLAYER_EVERY = 6f;
    private static final float ERRAND_EVERY = 5f;
    private static final float DOOR_EVERY = 7f;
    private static final float CRATE_EVERY = 3f;
    private static final float SEARCH_EVERY = 0.5f;

    private TowerLevel tower;
    private TowerPlay play;
    private AgentPicker picker;
    private NavQuery query;
    private final NavFilter filter = TowerLevel.prices(new NavFilter());
    private final NavMeshPath path = new NavMeshPath();
    /** When the crate was moved whose tile is waited for, or 0, and the mesh's version then. */
    private long crateMoved;
    private int before;
    private int moves;
    private int searches;

    TowerScene(NavMeshDemo.Options options) {
        super(options);
    }

    @Override
    int build(EngineContext context) {
        tower = new TowerLevel(world(), context.assets(), context.prefabs());
        meter.loaded(tower.meshMillis);
        play = new TowerPlay(world(), context.events(), context.prefabs(), tower, run == null ? context.input() : null,
                context.renderer().camera(), meter);
        play.backend.crowd().setPlanEvery(options.planEvery);
        picker = new AgentPicker(world(), tower, play.workers);
        query = new NavQuery(tower.mesh);
        return play.player;
    }

    @Override
    void addButtons() {
        addButton("Door", this::useDoor);
        addButton("All workers", picker::pickAll);
    }

    private void useDoor() {
        play.doors.use(world().get(play.player, Transform.class).position);
    }

    @Override
    void play(float delta) {
        if (context().input().justPressed("door")) {
            useDoor();
        }
        play.update(world(), delta);
        picker.update(context().input(), context().renderer().camera(), ui(), Gdx.graphics.getWidth(),
                Gdx.graphics.getHeight(), delta);
    }

    private static boolean due(float seconds, float delta, float every) {
        return (int) (seconds / every) != (int) ((seconds - delta) / every) || seconds == 0f;
    }

    @Override
    boolean pilot(float seconds, float delta) {
        if (due(seconds, delta, PLAYER_EVERY)) {
            play.steering.walkTo(ROUND[(int) (seconds / PLAYER_EVERY) % ROUND.length]);
        }
        if (due(seconds, delta, ERRAND_EVERY)) {
            picker.send(ERRANDS[(int) (seconds / ERRAND_EVERY) % ERRANDS.length]);
        }
        if (due(seconds, delta, DOOR_EVERY)) {
            int door = (int) (seconds / DOOR_EVERY) % play.doors.count();
            play.doors.set(door, !play.doors.isOpen(door));
        }
        if (crateMoved != 0L && tower.mesh.version() != before && play.obstacles.dirtyTiles() == 0) {
            meter.rebuilt((System.nanoTime() - crateMoved) / 1e6f);
            crateMoved = 0L;
        }
        if (due(seconds, delta, CRATE_EVERY) && crateMoved == 0L) {
            Vector3 crate = world().get(play.crates.get(0), Transform.class).position;
            crate.x += moves++ % 2 == 0 ? 1f : -1f;
            before = tower.mesh.version();
            crateMoved = System.nanoTime();
        }
        if (due(seconds, delta, SEARCH_EVERY)) {   // from corner to corner, there and back
            long start = System.nanoTime();
            query.findPath(searches % 2 == 0 ? CORNER_A : CORNER_B, searches % 2 == 0 ? CORNER_B : CORNER_A, filter,
                    path);
            meter.query(start);
            searches++;
        }
        play.update(world(), delta);
        picker.update(null, null, null, 0f, 0f, delta);
        return true;
    }

    @Override
    String[] views() {
        return VIEWS;
    }

    @Override
    void drawView(int view) {
        if (view <= 1) {
            NavMeshDrawing.draw(tower.mesh, context().debug(), true, true);
        }
        if (view == 0 || view == 2) {
            CrowdDrawing.draw(play.backend.crowd(), context().debug());
        }
    }

    @Override
    String status() {
        return String.format(Locale.ROOT, "%s%d of %d workers picked: tap to send them   |   guards after you: %d of %d"
                        + "   |   doors: yard %s, house %s (E)",
                tower.baked ? "" : "NAVMESH OLD OR MISSING: built at loading, run bakeNavMeshes\n", picker.count(),
                play.workers.size, play.hunting(world()), play.guards.size, state(DoorSwitch.YARD),
                state(DoorSwitch.HOUSE));
    }

    private String state(int door) {
        return play.doors.isOpen(door) ? "open" : "shut";
    }

    @Override
    String outcome() {
        return play.guards.size + " guards, " + play.workers.size + " workers, " + moves + " crate moves";
    }

    @Override
    int agents() {
        return play.guards.size + play.workers.size;
    }

    @Override
    boolean walkers() {
        return true;
    }

    @Override
    protected void exit() {
        if (tower != null) {
            tower.dispose();
        }
    }
}
