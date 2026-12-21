package dev.ember3d.nav.internal;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.debug.DebugOverlay;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.Poly;
import org.recast4j.detour.Result;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.Tupple2;
import org.recast4j.detour.crowd.Crowd;
import org.recast4j.detour.crowd.CrowdAgent;
import org.recast4j.detour.crowd.CrowdAgent.CrowdAgentState;
import org.recast4j.detour.crowd.CrowdAgent.MoveRequestState;
import org.recast4j.detour.crowd.CrowdAgentParams;
import org.recast4j.detour.crowd.CrowdConfig;
import org.recast4j.detour.crowd.ObstacleAvoidanceQuery.ObstacleAvoidanceParams;

/**
 * Detour's crowd with some things done our own way: points are found by {@link MeshSearch}; a goal that cannot be
 * reached is answered by a search of our own, as Detour's ends in poor places and starts again each second; a walker
 * that comes to a link is stopped there for the caller to move; one that stands steps aside for one walking into it;
 * and the agents are stepped in the order they came.
 */
public final class MeshCrowd {

    /** Neighbours within so many radii are looked at, and corners within so many are cut by sight. */
    private static final float NEIGHBOUR_RADII = 12f;
    private static final float SIGHT_RADII = 30f;
    private static final int SEARCH_NODES = 2048;
    /** Searches of our own in one step, and seconds between two of one walker. */
    private static final int SEARCHES_A_STEP = 2;
    private static final float SEARCH_WAIT = 0.5f;
    /** A goal that moved less than this is followed along the way there is, for so many metres in all. */
    private static final float SHIFT = 2f;
    private static final float SHIFT_ALL = 6f;
    private static final float NEAR_Y = 4f;
    /** Looks for the mesh on the straight way back from a goal where there is none yet. */
    private static final int LOOKS_BACK = 64;
    /** One that stands steps aside, so fast, for one that comes nearer than so many times their radii. */
    private static final float ASIDE = 1.5f;
    private static final float ASIDE_SPEED = 1f;

    private static final int END_OF_WAY = NavMeshQuery.DT_STRAIGHTPATH_END;

    private static final Color CORRIDOR = new Color(0.35f, 0.5f, 0.2f, 1f);
    private static final Color WAY = new Color(0.6f, 1f, 0.3f, 1f);
    private static final Color VELOCITY = new Color(1f, 0.9f, 0.3f, 1f);
    private static final Color NEIGHBOUR = new Color(0.5f, 0.3f, 0.5f, 1f);

    private final DetourMesh detour;
    private final NavMesh mesh;
    private final OrderedCrowd crowd;
    private final MeshSearch search;
    private final NavMeshQuery query;
    private final PolyFilter[] filters;
    private final List<Walker> walkers = new ArrayList<>();
    private final float[] p = new float[3];
    /** The mesh's {@link DetourMesh#changes} when all ways were last looked over. */
    private int seen;

    /** @param filters all 16 of them; what they allow may change at any time */
    public MeshCrowd(DetourMesh mesh, float maxRadius, PolyFilter[] filters) {
        detour = mesh;
        seen = mesh.changes();
        this.mesh = mesh.mesh();
        this.filters = filters;
        search = new MeshSearch(mesh, SEARCH_NODES);
        query = new NavMeshQuery(this.mesh);
        CrowdConfig config = new CrowdConfig(maxRadius);
        config.collisionResolveFactor = 1f;
        crowd = new OrderedCrowd(config, this.mesh, filters);
        avoidance(0, 5, 2, 1);
        avoidance(1, 5, 2, 2);
        avoidance(2, 7, 3, 3);
    }

    /**
     * Detour's own weights (2.5 s ahead, 0.75, 2.5) make agents stand rather than squeeze past: two groups of 25
     * through a doorway of 4 m took twice as long and jammed (F3-097).
     */
    private void avoidance(int quality, int divisions, int rings, int depth) {
        ObstacleAvoidanceParams params = new ObstacleAvoidanceParams();
        params.adaptiveDivs = divisions;
        params.adaptiveRings = rings;
        params.adaptiveDepth = depth;
        params.horizTime = 1.2f;
        params.weightCurVel = 0.25f;
        params.weightToi = 0.3f;
        crowd.setObstacleAvoidanceParams(quality, params);
    }

    // ---- Walkers -------------------------------------------------------------------------------------------

    /** One more, not on the mesh yet. */
    public Walker add() {
        Walker w = new Walker(this);
        walkers.add(w);
        return w;
    }

    public void remove(Walker w) {
        walkers.remove(w);
        takeOff(w);
    }

    private void takeOff(Walker w) {
        if (w.agent != null) {
            crowd.removeAgent(w.agent);
            w.agent = null;
        }
        w.onLink = false;
        w.velocityX = 0f;
        w.velocityZ = 0f;
    }

    public void set(Walker w, float radius, float height, float speed, float acceleration, float separation,
            int avoidance, int filter, boolean anticipate, boolean bySight, boolean overTime, boolean separate) {
        CrowdAgentParams params = w.params;
        params.radius = radius;
        params.height = height;
        params.maxSpeed = speed;
        params.maxAcceleration = acceleration;
        params.collisionQueryRange = radius * NEIGHBOUR_RADII;
        params.pathOptimizationRange = radius * SIGHT_RADII;
        params.separationWeight = separation;
        params.obstacleAvoidanceType = avoidance;
        params.queryFilterType = filter;
        params.updateFlags = CrowdAgentParams.DT_CROWD_OBSTACLE_AVOIDANCE
                | (anticipate ? CrowdAgentParams.DT_CROWD_ANTICIPATE_TURNS : 0)
                | (bySight ? CrowdAgentParams.DT_CROWD_OPTIMIZE_VIS : 0)
                | (overTime ? CrowdAgentParams.DT_CROWD_OPTIMIZE_TOPO : 0)
                | (separate ? CrowdAgentParams.DT_CROWD_SEPARATION : 0);
    }

    /** Puts a walker on the nearest point of the mesh, at most {@code side} metres off; it keeps its orders. */
    public boolean place(Walker w, float x, float y, float z, float side) {
        if (!search.nearest(x, y, z, side, NEAR_Y, side, filter(w))) {
            return false;
        }
        settle(w);
        return true;
    }

    /** Where the last search found a point. */
    private void settle(Walker w) {
        float vx = w.velocityX;
        float vz = w.velocityZ;
        takeOff(w);
        set(p, search.x, search.y, search.z);
        CrowdAgent agent = crowd.addAgent(p, w.params);
        // Detour looks for the point once more, by bounding boxes, and may find another floor.
        agent.corridor.reset(search.polygon, p);
        System.arraycopy(p, 0, agent.npos, 0, 3);
        agent.state = CrowdAgentState.DT_CROWDAGENT_STATE_WALKING;
        agent.vel[0] = vx;
        agent.vel[2] = vz;
        w.agent = agent;
        w.asked = false;
        w.lost = false;
        report(w);
    }

    /**
     * Tells where something else moved the walker. One that was put far off, through a wall or onto another floor
     * finds its way anew from there; where there is no mesh it stays at the edge.
     */
    public void follow(Walker w, float x, float y, float z) {
        CrowdAgent agent = w.agent;
        set(p, x, y, z);
        agent.corridor.movePosition(p, query, filter(w));
        System.arraycopy(agent.corridor.getPos(), 0, agent.npos, 0, 3);
        float off = distance(agent.npos[0] - x, agent.npos[2] - z);
        if ((off > w.params.radius || Math.abs(agent.npos[1] - y) > w.params.height)
                && search.nearest(x, y, z, SHIFT, NEAR_Y, SHIFT, filter(w))
                && (distance(search.x - x, search.z - z) < off - 0.05f
                        || Math.abs(search.y - y) < Math.abs(agent.npos[1] - y) - 0.05f)) {
            settle(w);
            return;
        }
        w.x = agent.npos[0];
        w.y = agent.npos[1];
        w.z = agent.npos[2];
    }

    private PolyFilter filter(Walker w) {
        return filters[w.params.queryFilterType];
    }

    // ---- Orders --------------------------------------------------------------------------------------------

    /**
     * False if there is no mesh near the point. Where the walker may not go it is sent as near as it may.
     *
     * @param mayCome there is no mesh there now, but may be one day: it is sent as near as there is some
     */
    public boolean send(Walker w, float x, float y, float z, float closeEnough, boolean mayCome) {
        long polygon = 0L;
        if (search.nearest(x, y, z, SHIFT, NEAR_Y, SHIFT, PolyFilter.ANY)) {
            polygon = search.polygon;
            set(p, search.x, search.y, search.z);
        } else if (mayCome) {
            set(p, x, y, z);
        } else {
            return false;
        }
        boolean same = w.sent() && w.goalPolygon == polygon && MeshSearch.distanceSquared(p, w.goal) < 1e-4f;
        boolean stays = w.order == Walker.THERE && !w.noWay ? close(w, p, closeEnough) : same;
        w.shifted += w.order == Walker.GO ? distance(p[0] - w.goal[0], p[2] - w.goal[2]) : SHIFT_ALL;
        w.goalPolygon = polygon;
        System.arraycopy(p, 0, w.goal, 0, 3);
        if (!stays) {   // noWay stays as it was until the new way is known, so that it is not told again and again
            w.order = Walker.GO;
            w.asked = false;
        }
        return true;
    }

    /** By hand, until told otherwise. */
    public void steer(Walker w, float x, float z) {
        w.noWay = false;
        w.order = x == 0f && z == 0f ? Walker.NOTHING : Walker.STEER;
        set(w.goal, x, 0f, z);
        w.asked = false;
    }

    public void stop(Walker w) {
        w.noWay = false;
        halt(w, Walker.NOTHING);
    }

    private void halt(Walker w, int order) {
        w.order = order;
        w.asked = false;
        w.lost = false;
        if (w.agent != null) {
            crowd.resetMoveTarget(w.agent);
        }
    }

    /** Whether it has come within a distance of where it goes; it then stands. */
    public boolean arrive(Walker w, float distance) {
        if (w.order != Walker.GO || !w.asked || w.agent == null || w.onLink || !settled(w.agent)) {
            return false;
        }
        List<StraightPathItem> corners = w.agent.corners;
        // One corner left, its end: nothing stands between.
        if (corners.size() > 1 || corners.size() == 1 && (corners.get(0).getFlags() & END_OF_WAY) == 0
                || !close(w, w.agent.targetPos, distance)) {
            return false;
        }
        halt(w, Walker.THERE);
        return true;
    }

    private static boolean close(Walker w, float[] to, float distance) {
        return distance(to[0] - w.x, to[2] - w.z) <= distance && Math.abs(to[1] - w.y) <= w.params.height;
    }

    /** It has a way that ends where it was asked to go. */
    private static boolean settled(CrowdAgent agent) {
        return agent.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_VALID
                && agent.corridor.getLastPoly() == agent.targetRef;
    }

    private static boolean searching(CrowdAgent agent) {
        return agent.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_REQUESTING
                || agent.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_WAITING_FOR_QUEUE
                || agent.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_WAITING_FOR_PATH;
    }

    // ---- Step ----------------------------------------------------------------------------------------------

    /**
     * After tiles came or went, or something was switched: goals are found again in their new tiles, and those whose
     * way is broken anywhere get a new one. Detour sees only the next few polygons of a way.
     */
    private void lookOver() {
        for (int i = 0; i < walkers.size(); i++) {
            Walker w = walkers.get(i);
            if (!w.sent() || w.there() && !w.noWay) {
                continue;
            }
            boolean moved = w.goalPolygon != 0L && !search.allowed(w.goalPolygon, PolyFilter.ANY);
            if (moved) {
                w.goalPolygon = search.nearest(w.goal[0], w.goal[1], w.goal[2], SHIFT, NEAR_Y, SHIFT, PolyFilter.ANY)
                        ? search.polygon : 0L;
            }
            if (w.order == Walker.GO && w.asked && !w.noWay && w.agent != null && !w.onLink
                    && (moved || !whole(w))) {
                w.asked = false;
                w.shifted = SHIFT_ALL;
            }
            w.again = w.noWay;
        }
    }

    private boolean whole(Walker w) {
        List<Long> path = w.agent.corridor.getPath();
        for (int i = 0; i < path.size(); i++) {
            if (!search.allowed(path.get(i), filter(w))) {
                return false;
            }
        }
        return true;
    }

    /** Moves every walker that is on the mesh and not on a link. */
    public void step(float delta) {
        if (seen != detour.changes()) {
            seen = detour.changes();
            lookOver();
        }
        for (int i = 0; i < walkers.size(); i++) {
            Walker w = walkers.get(i);
            if (w.agent == null || w.onLink) {
                continue;
            }
            w.agent.animation.polyRef = 0L;
            if (w.order == Walker.STEER) {
                crowd.requestMoveVelocity(w.agent, w.goal);
            } else if (w.order == Walker.NOTHING || w.order == Walker.THERE) {
                standAside(w);
            } else if (w.order == Walker.GO && !w.asked && !searching(w.agent)) {
                ask(w);   // while a way is being looked for the next goal waits, or a moving one never gets any
            }
        }
        crowd.update(delta, null);
        int searches = SEARCHES_A_STEP;
        for (int i = 0; i < walkers.size(); i++) {
            Walker w = walkers.get(i);
            if (w.agent == null || w.onLink) {
                continue;
            }
            if (w.agent.state == CrowdAgentState.DT_CROWDAGENT_STATE_INVALID) {
                takeOff(w);   // its tile was taken away
                continue;
            }
            if (w.agent.animation.polyRef != 0L) {
                reachLink(w);
            }
            report(w);
            w.searchWait -= delta;
            if (w.again && w.searchWait <= 0f && w.sent()) {   // there may be a way now
                w.again = false;
                w.order = Walker.GO;
                w.asked = true;
                w.lost = true;
            }
            if (w.order == Walker.GO && w.asked && !w.onLink) {
                look(w);
                if (w.lost && searches > 0 && w.searchWait <= 0f) {
                    searches--;
                    w.searchWait = SEARCH_WAIT;
                    w.lost = false;
                    nearestReachable(w);
                }
            }
        }
    }

    /** One that stands makes room for one that walks into it: aside, out of the other's way. */
    private void standAside(Walker w) {
        float[] at = w.agent.npos;
        float x = 0f;
        float z = 0f;
        for (int i = 0; i < w.agent.neis.size(); i++) {   // as they were in the last step, the nearest first
            CrowdAgent other = w.agent.neis.get(i).agent;
            float toX = at[0] - other.npos[0];
            float toZ = at[2] - other.npos[2];
            float away = distance(toX, toZ);
            if (away > (w.params.radius + other.params.radius) * ASIDE) {
                break;
            }
            float speed = distance(other.dvel[0], other.dvel[2]);
            if (speed < ASIDE_SPEED) {
                continue;
            }
            float goX = other.dvel[0] / speed;
            float goZ = other.dvel[2] / speed;
            if (toX * goX + toZ * goZ < 0.3f * away) {   // it goes past, or off
                continue;
            }
            float side = goZ * toX - goX * toZ >= 0f ? 1f : -1f;
            x += goZ * side;
            z -= goX * side;
        }
        float length = distance(x, z);
        if (length > 0.1f) {
            set(p, x / length * ASIDE_SPEED, 0f, z / length * ASIDE_SPEED);
            crowd.requestMoveVelocity(w.agent, p);
        } else {
            crowd.resetMoveTarget(w.agent);
        }
    }

    private void report(Walker w) {
        CrowdAgent agent = w.agent;
        w.x = agent.npos[0];
        w.y = agent.npos[1];
        w.z = agent.npos[2];
        w.velocityX = agent.vel[0];
        w.velocityZ = agent.vel[2];
    }

    private void ask(Walker w) {
        w.asked = true;
        w.askedNearest = false;
        w.lost = !search.allowed(w.goalPolygon, filter(w));
        if (w.lost) {
            return;
        }
        CrowdAgent agent = w.agent;
        if (w.shifted < SHIFT_ALL && settled(agent)
                && MeshSearch.distanceSquared(agent.targetPos, w.goal) < SHIFT * SHIFT) {
            agent.corridor.moveTargetPosition(w.goal, query, filter(w));
            if (agent.corridor.getLastPoly() == w.goalPolygon) {
                agent.targetRef = w.goalPolygon;
                System.arraycopy(w.goal, 0, agent.targetPos, 0, 3);
                return;
            }
        }
        w.shifted = 0f;
        crowd.requestMoveTarget(agent, w.goalPolygon, w.goal);
    }

    /** Sees what became of the way asked for. */
    private static void look(Walker w) {
        if (settled(w.agent)) {
            w.noWay = w.askedNearest;
        } else if (!searching(w.agent)) {   // it ends elsewhere, or the goal's tile was taken away
            w.lost = true;
        }
    }

    private void nearestReachable(Walker w) {
        PolyFilter filter = filter(w);
        float[] g = w.goal;
        float[] from = w.agent.npos;
        long to = w.goalPolygon;
        boolean tooFar = false;
        if (!search.allowed(to, PolyFilter.ANY)) {
            if (search.nearest(g[0], g[1], g[2], SHIFT, NEAR_Y, SHIFT, PolyFilter.ANY)) {
                w.goalPolygon = search.polygon;
            } else {
                w.goalPolygon = 0L;
                if (!nearestBuilt(g, from)) {
                    w.noWay = true;
                    return;
                }
                tooFar = true;   // the goal's own tile is not there
                g = new float[] {search.x, search.y, search.z};
            }
            to = search.polygon;
        }
        search.begin(from[0], from[1], from[2], w.agent.corridor.getFirstPoly(), g[0], g[1], g[2], to, filter);
        search.advance(SEARCH_NODES);
        if (!search.finishEnd()) {
            w.noWay = true;
            return;
        }
        w.askedNearest = search.wayPartial || tooFar;
        w.noWay = w.askedNearest;
        set(p, search.x, search.y, search.z);
        crowd.requestMoveTarget(w.agent, search.polygon, p);
    }

    /** The first mesh there is on the straight line from a goal back to a walker. */
    private boolean nearestBuilt(float[] goal, float[] from) {
        float length = distance(from[0] - goal[0], from[2] - goal[2]);
        int looks = Math.min(LOOKS_BACK, (int) Math.ceil(length / (2f * SHIFT)));
        float side = Math.max(SHIFT, length / (2 * LOOKS_BACK));
        for (int i = 1; i <= looks; i++) {
            float t = i / (float) looks;
            if (search.nearest(goal[0] + (from[0] - goal[0]) * t, goal[1] + (from[1] - goal[1]) * t,
                    goal[2] + (from[2] - goal[2]) * t, side, NEAR_Y, side, PolyFilter.ANY)) {
                return true;
            }
        }
        return false;
    }

    // ---- Links ---------------------------------------------------------------------------------------------

    /** Takes over from Detour, which would slide the walker to the other end in a time of its own. */
    private void reachLink(Walker w) {
        CrowdAgent agent = w.agent;
        Result<Tupple2<MeshTile, Poly>> at = mesh.getTileAndPolyByRef(agent.animation.polyRef);
        System.arraycopy(agent.animation.initPos, 0, agent.npos, 0, 3);
        System.arraycopy(agent.animation.startPos, 0, w.linkStart, 0, 3);
        System.arraycopy(agent.animation.endPos, 0, w.linkEnd, 0, 3);
        w.linkKind = MeshSearch.linkKind(at.result.second);
        w.linkUserId = MeshSearch.connection(at.result.first, at.result.second).userId;
        agent.animation.active = false;
        agent.state = CrowdAgentState.DT_CROWDAGENT_STATE_OFFMESH;
        Arrays.fill(agent.vel, 0f);
        w.onLink = true;
    }

    /** Tells the others where a walker on a link is. */
    public void carry(Walker w, float x, float y, float z) {
        set(w.agent.npos, x, y, z);
        w.x = x;
        w.y = y;
        w.z = z;
    }

    /** Puts a walker down at the other end of its link and lets it walk on. */
    public void leaveLink(Walker w) {
        carry(w, w.linkEnd[0], w.linkEnd[1], w.linkEnd[2]);
        w.agent.state = CrowdAgentState.DT_CROWDAGENT_STATE_WALKING;
        w.agent.animation.polyRef = 0L;
        w.onLink = false;
    }

    // ---- Looking -------------------------------------------------------------------------------------------

    /** Its next corner, or the link's other end; null if it goes nowhere. */
    public float[] nextCorner(Walker w) {
        if (w.onLink) {
            return w.linkEnd;
        }
        return w.agent == null || w.agent.corners.isEmpty() || w.order != Walker.GO ? null
                : w.agent.corners.get(0).getPos();
    }

    public void draw(DebugOverlay debug) {
        for (int i = 0; i < walkers.size(); i++) {
            Walker w = walkers.get(i);
            if (w.agent != null) {
                draw(w, debug);
            }
        }
    }

    private void draw(Walker w, DebugOverlay debug) {
        float lift = 0.1f;
        List<Long> path = w.agent.corridor.getPath();
        for (int i = 0; i < path.size() && w.order == Walker.GO; i++) {
            Result<Tupple2<MeshTile, Poly>> at = mesh.getTileAndPolyByRef(path.get(i));
            if (at.failed()) {
                continue;
            }
            float[] v = at.result.first.data.verts;
            Poly poly = at.result.second;
            for (int k = 0; k < poly.vertCount; k++) {
                int a = poly.verts[k] * 3;
                int b = poly.verts[(k + 1) % poly.vertCount] * 3;
                debug.line(v[a], v[a + 1] + lift, v[a + 2], v[b], v[b + 1] + lift, v[b + 2], CORRIDOR);
            }
        }
        float[] next = nextCorner(w);
        if (next != null) {
            debug.line(w.x, w.y + lift, w.z, next[0], next[1] + lift, next[2], WAY);
            debug.cross(next[0], next[1] + lift, next[2], 0.2f, WAY);
        }
        float middle = w.y + w.params.height * 0.5f;
        debug.line(w.x, middle, w.z, w.x + w.velocityX, middle, w.z + w.velocityZ, VELOCITY);
        for (int i = 0; i < w.agent.neis.size(); i++) {
            CrowdAgent other = w.agent.neis.get(i).agent;
            debug.line(w.x, w.y + lift, w.z, other.npos[0], other.npos[1] + lift, other.npos[2], NEIGHBOUR);
        }
    }

    private static float distance(float x, float z) {
        return (float) Math.sqrt(x * x + z * z);
    }

    private static void set(float[] out, float x, float y, float z) {
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    /** Detour keeps its agents in a hash set, so that each run would step them in another order. */
    private static final class OrderedCrowd extends Crowd {

        private final List<CrowdAgent> agents = new ArrayList<>();

        OrderedCrowd(CrowdConfig config, NavMesh mesh, PolyFilter[] filters) {
            super(config, mesh, i -> filters[i]);
        }

        @Override
        public CrowdAgent addAgent(float[] position, CrowdAgentParams params) {
            CrowdAgent agent = super.addAgent(position, params);
            agents.add(agent);
            return agent;
        }

        @Override
        public void removeAgent(CrowdAgent agent) {
            super.removeAgent(agent);
            agents.remove(agent);
        }

        @Override
        public List<CrowdAgent> getActiveAgents() {
            return agents;
        }
    }
}
