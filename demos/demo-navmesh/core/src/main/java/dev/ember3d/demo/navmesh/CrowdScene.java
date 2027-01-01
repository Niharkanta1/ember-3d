package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.nav.CrowdDrawing;
import dev.ember3d.nav.CrowdSystem;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavMeshDrawing;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavQuery;
import java.util.Locale;

/**
 * "Crowd" (F3-101): the same level with 24, 50 or 64 agents that the crowd itself moves, crossing between two gates
 * through the courtyard's doorway or chasing the player. See {@link CrowdShow}.
 */
final class CrowdScene extends NavDemoScene {

    private static final String[] VIEWS = {"crowd", "mesh and crowd", "mesh", "none"};
    private static final Vector3 LOOK_AT = new Vector3(-8f, 0f, -3f);
    private static final float SEARCH_EVERY = 0.5f;

    private TowerLevel tower;
    private DoorSwitch doors;
    private CrowdShow show;
    private NavQuery query;
    private final NavFilter filter = TowerLevel.prices(new NavFilter());
    private final NavMeshPath path = new NavMeshPath();
    private int player;
    private int chosen = 1;
    private float searchIn;

    CrowdScene(NavMeshDemo.Options options) {
        super(options);
    }

    @Override
    int build(EngineContext context) {
        tower = new TowerLevel(world(), context.assets(), context.prefabs());
        meter.loaded(tower.meshMillis);
        doors = new DoorSwitch(world(), tower);
        show = new CrowdShow(world(), context.events(), context.prefabs(), tower);
        show.crowd.setPlanEvery(options.planEvery);
        show.shortcuts = options.shortcuts;
        query = new NavQuery(tower.mesh);
        world().addSystem(new SurfacePlayer(world(), run == null ? context.input() : null,
                context.renderer().camera(), tower));
        world().addSystem(show);
        world().addSystem(meter.beforeCrowd(world()));
        world().addSystem(new CrowdSystem(world(), show.crowd, context.events()));
        world().addSystem(meter.afterCrowd(world()));
        player = TowerPlay.player(world(), context.prefabs());
        show.setCount(run == null ? CrowdShow.COUNTS[chosen] : run.agents());
        if (run == null) {
            return player;
        }
        int eye = world().create();   // a run looks at the doorway
        world().add(eye, new Transform()).teleport(LOOK_AT);
        return eye;
    }

    @Override
    void addButtons() {
        addButton("Agents", this::nextCount);
        addButton("Chase / cross", this::nextGoal);
        addButton("Door", this::useDoor);
    }

    private void nextCount() {
        chosen = (chosen + 1) % CrowdShow.COUNTS.length;
        show.setCount(CrowdShow.COUNTS[chosen]);
    }

    private void nextGoal() {
        show.chase(show.chasing() ? World.NONE : player);
    }

    private void useDoor() {
        doors.use(world().get(player, Transform.class).position);
    }

    @Override
    void play(float delta) {
        if (context().input().justPressed("door")) {
            useDoor();
        }
        if (context().input().justPressed("next")) {
            nextCount();
        }
        doors.update(delta);
    }

    @Override
    boolean pilot(float seconds, float delta) {
        searchIn -= delta;
        if (searchIn <= 0f) {
            searchIn = SEARCH_EVERY;
            long start = System.nanoTime();
            query.findPath(TowerLevel.GATE_WEST, TowerLevel.TOWER_TOP, filter, path);
            meter.query(start);
        }
        return true;
    }

    @Override
    String[] views() {
        return VIEWS;
    }

    @Override
    void drawView(int view) {
        if (view == 1 || view == 2) {
            NavMeshDrawing.draw(tower.mesh, context().debug(), true, true);
        }
        if (view <= 1) {
            CrowdDrawing.draw(show.crowd, context().debug());
        }
    }

    @Override
    String status() {
        return String.format(Locale.ROOT, "%s%d agents %s   |   crossed %d times",
                tower.baked ? "" : "NAVMESH OLD OR MISSING: built at loading, run bakeNavMeshes\n", show.size(),
                show.chasing() ? "chase you" : "cross between two gates", show.crossings);
    }

    @Override
    String outcome() {
        return show.crossings + " crossings";
    }

    @Override
    int agents() {
        return show.size();
    }

    @Override
    boolean walkers() {
        return false;
    }

    @Override
    protected void exit() {
        if (tower != null) {
            tower.dispose();
        }
    }
}
