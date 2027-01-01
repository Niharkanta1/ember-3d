package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.CrowdArrived;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavPoint;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.render.Model;

/**
 * Agents in a crowd (F3-101) that cross for ever between two gates, half of them each way, through the courtyard's
 * doorway of 4 m; or all chase the player. Add it before the {@code CrowdSystem}, as it sets their targets.
 */
final class CrowdShow extends EntitySystem {

    static final int MOST = 64;
    /** The numbers the button goes through. */
    static final int[] COUNTS = {24, 50, 64};
    private static final float APART = 1.5f;
    private static final int ROW = 6;
    private static final float ARRIVE = 1f;
    /** While chasing, an agent stands this near to the player. */
    private static final float ARRIVE_CHASING = 1.6f;
    /** Steps between two looks where the player is, for each agent. */
    private static final int LOOK_EVERY = 20;

    private final PrefabLibrary prefabs;
    private final TowerLevel tower;
    final NavCrowd crowd;
    private final NavQuery query;
    private final NavFilter filter;
    private final NavPoint point = new NavPoint();
    private final IntArray agents = new IntArray();
    /** Which gate each agent walks to: true for the east. */
    private final boolean[] east = new boolean[MOST];
    private final boolean[] sent = new boolean[MOST];
    private final Vector3 to = new Vector3();
    private int player = World.NONE;
    private int step;
    /** Whether agents made from now on look for shorter ways. */
    boolean shortcuts = true;
    /** How often an agent came to its gate. */
    int crossings;

    CrowdShow(World world, EventBus events, PrefabLibrary prefabs, TowerLevel tower) {
        super(Phase.FIXED, world.family(CrowdAgent.class, Transform.class));
        this.prefabs = prefabs;
        this.tower = tower;
        crowd = new NavCrowd(tower.mesh, MOST, 0.6f);
        filter = TowerLevel.prices(crowd.filter(0));
        query = new NavQuery(tower.mesh);
        events.on(CrowdArrived.class, e -> arrived(agents.indexOf(e.entity())));
    }

    private void arrived(int index) {
        if (index >= 0 && player == World.NONE) {
            crossings++;
            east[index] = !east[index];
            sent[index] = false;
        }
    }

    int size() {
        return agents.size;
    }

    boolean chasing() {
        return player != World.NONE;
    }

    /** Has them all chase an entity, or cross again with {@link World#NONE}. */
    void chase(int player) {
        this.player = player;
        for (int i = 0; i < agents.size; i++) {
            sent[i] = false;
            world().get(agents.get(i), CrowdAgent.class).arrivalDistance = chasing() ? ARRIVE_CHASING : ARRIVE;
        }
    }

    /** Sets so many agents up at their gates. */
    void setCount(int count) {
        while (agents.size > 0) {
            world().destroy(agents.pop());
        }
        crossings = 0;
        RandomXS128 random = new RandomXS128(11L);
        for (int i = 0; i < Math.min(count, MOST); i++) {
            east[i] = i % 2 == 0;
            sent[i] = false;
            place(i, !east[i]);
            // Two neighbours exactly equally far off have no fixed order in the crowd.
            to.add(random.nextFloat() * 0.2f - 0.1f, 0f, random.nextFloat() * 0.2f - 0.1f);
            query.nearest(to, filter, point);
            int e = prefabs.spawn(world(), "prefab.crowd-agent", point.position.x, point.position.y,
                    point.position.z);
            CrowdAgent agent = world().get(e, CrowdAgent.class);
            agent.optimiseBySight &= shortcuts;
            agent.optimiseOverTime &= shortcuts;
            if (east[i]) {
                world().get(e, Model.class).asset = "model.pawn-blue";
            }
            agents.add(e);
        }
        chase(player);
    }

    /** An agent's own place at a gate. */
    private void place(int index, boolean atEast) {
        int own = index / 2;
        to.set(atEast ? TowerLevel.GATE_EAST : TowerLevel.GATE_WEST);
        float along = (own / ROW) * APART;
        to.add(atEast ? along : -along, 0f, (own % ROW - (ROW - 1) / 2f) * APART);
    }

    @Override
    protected void begin() {
        step++;
        for (int i = 0; i < agents.size; i++) {
            if (chasing()) {
                if (!sent[i] || (step + i) % LOOK_EVERY == 0) {
                    sent[i] = crowd.setTarget(agents.get(i), world().get(player, Transform.class).position);
                }
            } else if (!sent[i]) {
                place(i, east[i]);
                sent[i] = crowd.setTarget(agents.get(i), to);
            }
        }
    }

    @Override
    protected void process(int entity, float delta) {
    }
}
