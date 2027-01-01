/*
 * This file is a changed version of parts of recast4j 1.5.12 (org.recast4j.detour.crowd), which is itself a Java
 * version of Recast and Detour. Their notice:
 *
 * Copyright (c) 2009-2010 Mikko Mononen
 * recast4j Copyright (c) 2015-2021 Piotr Piastucki
 *
 * This software is provided 'as-is', without any express or implied warranty. In no event will the authors be held
 * liable for any damages arising from the use of this software.
 * Permission is granted to anyone to use this software for any purpose, including commercial applications, and to
 * alter it and redistribute it freely, subject to the following restrictions:
 * 1. The origin of this software must not be misrepresented; you must not claim that you wrote the original software.
 *    If you use this software in a product, an acknowledgment in the product documentation would be appreciated but
 *    is not required.
 * 2. Altered source versions must be plainly marked as such, and must not be misrepresented as being the original
 *    software.
 * 3. This notice may not be removed or altered from any source distribution.
 */
package dev.ember3d.nav.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;
import org.recast4j.detour.ClosestPointOnPolyResult;
import org.recast4j.detour.FindNearestPolyResult;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.RaycastHit;
import org.recast4j.detour.Result;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.crowd.CrowdAgent.CrowdAgentState;
import org.recast4j.detour.crowd.CrowdAgent.MoveRequestState;
import org.recast4j.detour.crowd.CrowdAgentAnimation;
import org.recast4j.detour.crowd.CrowdAgentParams;

/**
 * The step of a crowd (F3-174): Detour's, with the same formulas in the same order, in which each agent may plan in
 * every few steps only. Planning is to look who is near, where the next corner is and how to get past the others;
 * moving, keeping to the mesh and being pushed apart are done for all in every step.
 *
 * <p>Changed from Detour: neighbours and velocities are looked for without making objects; ways are looked over when
 * something changed, not in every step; and ways are shortened by sight and over time by code of its own (F3-179),
 * since recast4j 1.5.12 searches for that and then throws the result away.
 */
final class CrowdStep {

    private static final int CORNERS = 4;
    /** Polygons of the way that are looked over, seconds until a poor way is searched anew, polygons of a first try. */
    private static final int LOOK_AHEAD = 10;
    private static final float REPLAN_SECONDS = 1f;
    private static final int FIRST_TRY = 20;
    /** Between two looks for a shorter way, and how much of the mesh such a look may see. */
    private static final float SHORTER_SECONDS = 0.5f;
    private static final int SHORTER_NODES = 32;
    private static final int PUSHES = 4;
    private static final int END = NavMeshQuery.DT_STRAIGHTPATH_END;
    private static final int LINK = NavMeshQuery.DT_STRAIGHTPATH_OFFMESH_CONNECTION;

    private final NavMesh mesh;
    private final NavMeshQuery query;
    private final PolyFilter[] filters;
    private final float maxRadius;
    private final float[] box;
    private final StepPaths paths;
    private final Avoidance[] avoidance = {new Avoidance(5, 2, 1), new Avoidance(5, 2, 2), new Avoidance(7, 3, 3)};
    private final List<StepAgent> agents = new ArrayList<>();
    /** Those that wait for a long search, who waited longest first. */
    private final PriorityQueue<StepAgent> waiting =
            new PriorityQueue<>(8, (a, b) -> Float.compare(b.targetReplanTime, a.targetReplanTime));
    private final long[] links = new long[2];
    /** What each filter allowed in the last step. */
    private final int[] areasSeen;
    private final int[] linksSeen;
    private int made;
    private int planEvery = 1;
    private int turn;

    CrowdStep(NavMesh mesh, float maxRadius, PolyFilter[] filters) {
        this.mesh = mesh;
        this.filters = filters;
        this.maxRadius = maxRadius;
        box = new float[] {maxRadius * 2f, maxRadius * 1.5f, maxRadius * 2f};
        query = new NavMeshQuery(mesh);
        paths = new StepPaths(mesh);
        areasSeen = new int[filters.length];
        linksSeen = new int[filters.length];
    }

    // ---- Agents --------------------------------------------------------------------------------------------

    /** One more, standing on a polygon. */
    StepAgent add(long polygon, float[] at, CrowdAgentParams params) {
        StepAgent agent = new StepAgent(made++, params, mesh);
        agent.corridor.reset(polygon, at);
        System.arraycopy(at, 0, agent.npos, 0, 3);
        agent.turn = emptiest();
        agents.add(agent);
        return agent;
    }

    void remove(StepAgent agent) {
        if (!agents.remove(agent)) {
            return;
        }
        for (int i = 0; i < agents.size(); i++) {   // nobody is pushed away from one that is gone
            StepAgent other = agents.get(i);
            for (int k = 0; k < other.nearCount; k++) {
                if (other.near[k] == agent) {
                    int after = --other.nearCount - k;
                    System.arraycopy(other.near, k + 1, other.near, k, after);
                    System.arraycopy(other.nearSquared, k + 1, other.nearSquared, k, after);
                    other.near[other.nearCount] = null;
                    break;
                }
            }
        }
        even();
    }

    private int inTurn(int turn) {
        int count = 0;
        for (int i = 0; i < agents.size(); i++) {
            count += agents.get(i).turn == turn ? 1 : 0;
        }
        return count;
    }

    private int emptiest() {
        int best = 0;
        for (int t = 1; t < planEvery; t++) {
            best = inTurn(t) < inTurn(best) ? t : best;
        }
        return best;
    }

    /** One of the fullest turn changes over if another has two fewer. */
    private void even() {
        int least = emptiest();
        int most = 0;
        for (int t = 1; t < planEvery; t++) {
            most = inTurn(t) > inTurn(most) ? t : most;
        }
        if (inTurn(most) - inTurn(least) < 2) {
            return;
        }
        for (int i = agents.size() - 1; i >= 0; i--) {
            if (agents.get(i).turn == most) {
                agents.get(i).turn = least;
                return;
            }
        }
    }

    /** In how many steps each plans once. */
    void planEvery(int steps) {
        planEvery = steps;
        turn = 0;
        for (int i = 0; i < agents.size(); i++) {
            agents.get(i).turn = i % steps;
        }
    }

    int planEvery() {
        return planEvery;
    }

    /** How many plan in the fullest turn and in the emptiest. */
    int[] turns() {
        int[] out = {0, Integer.MAX_VALUE};
        for (int t = 0; t < planEvery; t++) {
            out[0] = Math.max(out[0], inTurn(t));
            out[1] = Math.min(out[1], inTurn(t));
        }
        return out;
    }

    private PolyFilter filter(StepAgent agent) {
        return filters[agent.params.queryFilterType];
    }

    // ---- Orders --------------------------------------------------------------------------------------------

    void walkTo(StepAgent agent, long polygon, float[] at) {
        if (polygon != 0L) {
            target(agent, polygon, at, false);
        }
    }

    private static void target(StepAgent agent, long polygon, float[] at, boolean again) {
        agent.targetRef = polygon;
        if (at != agent.targetPos) {
            System.arraycopy(at, 0, agent.targetPos, 0, 3);
        }
        agent.request = null;
        agent.targetReplan = again;
        agent.targetState = polygon != 0L ? MoveRequestState.DT_CROWDAGENT_TARGET_REQUESTING
                : MoveRequestState.DT_CROWDAGENT_TARGET_FAILED;
        agent.unsure = true;
    }

    void walkAt(StepAgent agent, float[] velocity) {
        agent.targetRef = 0L;
        System.arraycopy(velocity, 0, agent.targetPos, 0, 3);
        agent.request = null;
        agent.targetReplan = false;
        agent.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_VELOCITY;
    }

    void stand(StepAgent agent) {
        agent.targetRef = 0L;
        Arrays.fill(agent.targetPos, 0f);
        Arrays.fill(agent.dvel, 0f);
        agent.request = null;
        agent.targetReplan = false;
        agent.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_NONE;
    }

    // ---- Step ----------------------------------------------------------------------------------------------

    /** @param changed tiles came or went, or something was switched */
    void step(float dt, boolean changed) {
        look(changed);
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (a.walks()) {
                checkWay(a, dt);
            }
        }
        findWays();
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            a.planNow |= a.turn == turn;
            if (a.planNow && a.walks()) {
                findNear(a);
            }
        }
        shortenOne(dt);
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (a.walks() && a.hasGoal()) {
                if (a.planNow) {
                    a.corners = a.corridor.findCorners(CORNERS, query, filter(a));
                    if ((a.params.updateFlags & CrowdAgentParams.DT_CROWD_OPTIMIZE_VIS) != 0) {
                        shortenBySight(a);
                    }
                }
                reachLink(a);
            }
        }
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (a.planNow && a.walks() && a.targetState != MoveRequestState.DT_CROWDAGENT_TARGET_NONE) {
                steer(a);
            }
        }
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (a.planNow && a.walks()) {
                avoidance[a.params.obstacleAvoidanceType].plan(a);
                a.planNow = false;
            }
        }
        float fastest = 0f;
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            fastest = Math.max(fastest, a.params.maxSpeed);
            if (a.walks()) {
                a.integrate(dt);
            }
        }
        pushApart(2f * fastest * dt * planEvery);
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (a.walks()) {
                keepToMesh(a);
            } else if (a.animation.active) {   // it came to a link in this step; the caller takes it over
                a.animation.active = false;
                Arrays.fill(a.vel, 0f);
                Arrays.fill(a.dvel, 0f);
            }
        }
        turn = (turn + 1) % planEvery;
    }

    /** After a change all ways and walls are looked over. */
    private void look(boolean changed) {
        for (int i = 0; i < filters.length; i++) {
            changed |= filters[i].areas != areasSeen[i] || filters[i].links != linksSeen[i];
            areasSeen[i] = filters[i].areas;
            linksSeen[i] = filters[i].links;
        }
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (changed || a.filterSeen != a.params.queryFilterType) {
                a.filterSeen = a.params.queryFilterType;
                a.unsure = true;
                a.wallsUnsure = true;
                a.ground.forget();
            }
        }
    }

    /** Whether what it stands on, walks along and goes to is still there; if not, a new way is asked for. */
    private void checkWay(StepAgent a, float dt) {
        a.targetReplanTime += dt;
        boolean again = false;
        if (a.unsure) {
            PolyFilter filter = filter(a);
            long at = a.corridor.getFirstPoly();
            if (!query.isValidPolyRef(at, filter)) {
                float[] pos = a.npos.clone();
                Result<FindNearestPolyResult> nearest = query.findNearestPoly(a.npos, box, filter);
                at = nearest.succeeded() ? nearest.result.getNearestRef() : 0L;
                if (nearest.succeeded() && nearest.result.getNearestPos() != null) {
                    System.arraycopy(nearest.result.getNearestPos(), 0, pos, 0, 3);
                }
                if (at == 0L) {
                    a.corridor.reset(0L, pos);
                    forgetWalls(a);
                    a.state = CrowdAgentState.DT_CROWDAGENT_STATE_INVALID;
                    return;
                }
                a.corridor.fixPathStart(at, pos);
                forgetWalls(a);
                System.arraycopy(pos, 0, a.npos, 0, 3);
                again = true;
            }
            if (!a.hasGoal()) {
                a.unsure = false;
                return;
            }
            boolean sure = true;
            if (a.targetState != MoveRequestState.DT_CROWDAGENT_TARGET_FAILED) {
                if (!query.isValidPolyRef(a.targetRef, filter)) {
                    Result<FindNearestPolyResult> nearest = query.findNearestPoly(a.targetPos, box, filter);
                    a.targetRef = nearest.succeeded() ? nearest.result.getNearestRef() : 0L;
                    if (nearest.succeeded() && nearest.result.getNearestPos() != null) {
                        System.arraycopy(nearest.result.getNearestPos(), 0, a.targetPos, 0, 3);
                    }
                    again = true;
                }
                if (a.targetRef == 0L) {
                    a.corridor.reset(at, a.npos);
                    a.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_NONE;
                    return;
                }
            }
            List<Long> way = a.corridor.getPath();
            for (int i = 0; i < way.size(); i++) {
                if (!query.isValidPolyRef(way.get(i), filter)) {
                    again |= i < LOOK_AHEAD;
                    sure = false;
                    break;
                }
            }
            a.unsure = !sure;
        }
        if (a.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_VALID && a.targetReplanTime > REPLAN_SECONDS
                && a.corridor.getPathCount() < LOOK_AHEAD && a.corridor.getLastPoly() != a.targetRef) {
            again = true;
        }
        if (again && a.hasGoal()) {
            target(a, a.targetRef, a.targetPos, true);
        }
    }

    private void forgetWalls(StepAgent a) {
        a.walls.update(0L, a.npos, 0f, query, filter(a));
    }

    // ---- Ways ----------------------------------------------------------------------------------------------

    /** A short search at once; what it does not reach is left to {@link StepPaths}. */
    private void findWays() {
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (a.state == CrowdAgentState.DT_CROWDAGENT_STATE_INVALID || !a.hasGoal()) {
                continue;
            }
            if (a.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_REQUESTING) {
                firstTry(a);
            }
            if (a.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_WAITING_FOR_QUEUE) {
                waiting.add(a);
            }
        }
        while (!waiting.isEmpty()) {
            StepAgent a = waiting.poll();
            a.request = paths.request(a.corridor.getLastPoly(), a.targetRef, a.corridor.getTarget(), a.targetPos,
                    filter(a));
            if (a.request != null) {
                a.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_WAITING_FOR_PATH;
            }
        }
        paths.update();
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (a.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_WAITING_FOR_PATH && a.request.status != null) {
                if (a.request.status.isFailed()) {
                    a.request = null;
                    a.targetState = a.targetRef != 0L ? MoveRequestState.DT_CROWDAGENT_TARGET_REQUESTING
                            : MoveRequestState.DT_CROWDAGENT_TARGET_FAILED;
                    a.targetReplanTime = 0f;
                } else if (a.request.status.isSuccess()) {
                    takeWay(a, a.request.path);
                    a.targetReplanTime = 0f;
                }
            }
        }
    }

    private void firstTry(StepAgent a) {
        List<Long> old = a.corridor.getPath();
        query.initSlicedFindPath(old.get(0), a.targetRef, a.npos, a.targetPos, filter(a), 0);
        query.updateSlicedFindPath(FIRST_TRY);
        Result<List<Long>> found = a.targetReplan ? query.finalizeSlicedFindPathPartial(old)
                : query.finalizeSlicedFindPath();
        List<Long> way = found.result;
        float[] to = a.targetPos;
        if (found.succeeded() && !way.isEmpty()) {
            long last = way.get(way.size() - 1);
            if (last != a.targetRef) {
                to = query.closestPointOnPoly(last, a.targetPos).result.getClosest();
            }
        } else {
            way = List.of(old.get(0));
            to = a.npos;
        }
        setWay(a, to, way);
        if (way.get(way.size() - 1) == a.targetRef) {
            a.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_VALID;
            a.targetReplanTime = 0f;
        } else {
            a.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_WAITING_FOR_QUEUE;
        }
    }

    /** The rest of a way has been found: it goes on where the first part ends. */
    private void takeWay(StepAgent a, List<Long> rest) {
        List<Long> way = a.corridor.getPath();
        a.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_FAILED;
        if (rest.isEmpty() || way.get(way.size() - 1).longValue() != rest.get(0).longValue()) {
            return;
        }
        if (way.size() > 1) {
            way.remove(way.size() - 1);
            way.addAll(rest);
            for (int j = 1; j < way.size() - 1; j++) {   // there and back again
                if (j >= 1 && way.get(j - 1).longValue() == way.get(j + 1).longValue()) {
                    way.remove(j + 1);
                    way.remove(j);
                    j -= 2;
                }
            }
        } else {
            way = rest;
        }
        float[] to = a.targetPos;
        long last = way.get(way.size() - 1);
        if (last != a.targetRef) {
            Result<ClosestPointOnPolyResult> closest = query.closestPointOnPoly(last, to);
            if (closest.failed()) {
                return;
            }
            to = closest.result.getClosest();
        }
        setWay(a, to, way);
        a.targetState = MoveRequestState.DT_CROWDAGENT_TARGET_VALID;
    }

    /** Its corners are found in this step, whatever its turn: the old ones are another way's. */
    private void setWay(StepAgent a, float[] to, List<Long> way) {
        a.corridor.setCorridor(to, way);
        forgetWalls(a);
        a.planNow = true;
        a.unsure = true;
    }

    // ---- Shortcuts -----------------------------------------------------------------------------------------

    /** Leaves out polygons of the way that it need not walk through to its next corner. */
    private void shortenBySight(StepAgent a) {
        if (a.corners.isEmpty() || a.corridor.getPathCount() < 3) {
            return;
        }
        float[] at = a.corridor.getPos();
        float[] to = a.corners.get(Math.min(1, a.corners.size() - 1)).getPos();
        float x = to[0] - at[0];
        float z = to[2] - at[2];
        float distance = (float) Math.sqrt(x * x + z * z);
        if (distance < 0.01f) {
            return;
        }
        float reach = Math.min(distance + 0.01f, a.params.pathOptimizationRange) / distance;
        float[] goal = {at[0] + x * reach, at[1] + (to[1] - at[1]) * reach, at[2] + z * reach};
        Result<RaycastHit> cast = query.raycast(a.corridor.getFirstPoly(), at, goal, filter(a), 0, 0L);
        if (cast.succeeded() && cast.result.t > 0.99f && !dearer(cast.result.path, a)) {
            startWith(a, cast.result.path);
        }
    }

    /** Whether a straight line leads over ground that costs more than any on the way, as water it goes round. */
    private boolean dearer(List<Long> line, StepAgent a) {
        PolyFilter filter = filter(a);
        List<Long> way = a.corridor.getPath();
        float most = 0f;
        for (int i = 0; i < way.size(); i++) {
            most = Math.max(most, cost(way.get(i), filter));
        }
        for (int i = 1; i < line.size(); i++) {
            if (cost(line.get(i), filter) > most) {
                return true;
            }
        }
        return false;
    }

    private float cost(long polygon, PolyFilter filter) {
        Result<Integer> area = mesh.getPolyArea(polygon);
        return area.succeeded() ? filter.cost(area.result) : 0f;
    }

    /** The one of those who plan that has waited longest looks for a shorter way through its next polygons. */
    private void shortenOne(float dt) {
        StepAgent who = null;
        for (int i = 0; i < agents.size(); i++) {
            StepAgent a = agents.get(i);
            if (!a.walks() || a.targetState != MoveRequestState.DT_CROWDAGENT_TARGET_VALID
                    || (a.params.updateFlags & CrowdAgentParams.DT_CROWD_OPTIMIZE_TOPO) == 0) {
                continue;
            }
            a.sinceShorter += dt;
            if (a.planNow && a.sinceShorter >= SHORTER_SECONDS
                    && (who == null || a.sinceShorter > who.sinceShorter)) {
                who = a;
            }
        }
        if (who == null) {
            return;
        }
        who.sinceShorter = 0f;
        List<Long> way = who.corridor.getPath();
        if (way.size() < 3) {
            return;
        }
        query.initSlicedFindPath(way.get(0), way.get(way.size() - 1), who.corridor.getPos(),
                who.corridor.getTarget(), filter(who), 0);
        query.updateSlicedFindPath(SHORTER_NODES);
        Result<List<Long>> found = query.finalizeSlicedFindPathPartial(way);
        if (found.succeeded()) {
            startWith(who, found.result);
        }
    }

    /**
     * Goes along {@code start} up to the farthest polygon of the way that is in it, then on as before. Detour's own is
     * in recast4j, but compares the numbers as objects, which are never the same.
     */
    private static void startWith(StepAgent a, List<Long> start) {
        List<Long> way = a.corridor.getPath();
        for (int i = way.size() - 1; i > 0; i--) {
            int common = start.lastIndexOf(way.get(i));
            if (common > 0) {
                if (common < i || !way.subList(0, i).equals(start.subList(0, common))) {
                    way.subList(0, i).clear();
                    way.addAll(0, start.subList(0, common));
                    a.unsure = true;
                }
                return;
            }
        }
    }

    // ---- Planning ------------------------------------------------------------------------------------------

    void findNear(StepAgent a) {
        float range = a.params.collisionQueryRange;
        PolyFilter filter = filter(a);
        float[] p = a.npos;
        float[] centre = a.walls.getCenter();
        float x = centre[0] - p[0];
        float z = centre[2] - p[2];
        if (x * x + z * z > range * 0.25f * (range * 0.25f)
                || a.wallsUnsure && !a.walls.isValid(query, filter)) {
            a.walls.update(a.corridor.getFirstPoly(), p, range, query, filter);
        }
        a.wallsUnsure = false;
        a.clearNear();
        for (int i = 0; i < agents.size(); i++) {
            StepAgent other = agents.get(i);
            if (other == a) {
                continue;
            }
            x = p[0] - other.npos[0];
            z = p[2] - other.npos[2];
            float squared = x * x + z * z;
            if (squared <= range * range
                    && Math.abs(p[1] - other.npos[1]) < (a.params.height + other.params.height) / 2f) {
                a.addNear(other, squared);
            }
        }
    }

    /** Within a little more than two radii of a link's start the agent is on it. */
    private void reachLink(StepAgent a) {
        if (a.corners.isEmpty()) {
            return;
        }
        StraightPathItem last = a.corners.get(a.corners.size() - 1);
        if ((last.getFlags() & LINK) == 0) {
            return;
        }
        float reach = a.params.radius * 2.25f;
        float x = last.getPos()[0] - a.npos[0];
        float z = last.getPos()[2] - a.npos[2];
        CrowdAgentAnimation link = a.animation;
        if (x * x + z * z < reach * reach
                && a.corridor.moveOverOffmeshConnection(last.getRef(), links, link.startPos, link.endPos, query)) {
            System.arraycopy(a.npos, 0, link.initPos, 0, 3);
            link.polyRef = links[1];
            link.active = true;
            a.state = CrowdAgentState.DT_CROWDAGENT_STATE_OFFMESH;
            a.corners.clear();
            a.clearNear();
        }
    }

    /** The velocity it would like: along its way, slower towards the end, and away from the others. */
    private void steer(StepAgent a) {
        float x;
        float y = 0f;
        float z;
        CrowdAgentParams params = a.params;
        if (a.targetState == MoveRequestState.DT_CROWDAGENT_TARGET_VELOCITY) {
            float[] v = a.targetPos;
            x = v[0];
            y = v[1];
            z = v[2];
            a.desiredSpeed = (float) Math.sqrt(x * x + y * y + z * z);
        } else {
            x = 0f;
            z = 0f;
            float slowDown = params.radius * 2f;
            float left = slowDown;
            if (!a.corners.isEmpty()) {
                float[] at = a.npos;
                float[] first = a.corners.get(0).getPos();
                x = first[0] - at[0];
                z = first[2] - at[2];
                if ((params.updateFlags & CrowdAgentParams.DT_CROWD_ANTICIPATE_TURNS) != 0) {
                    float[] second = a.corners.get(Math.min(1, a.corners.size() - 1)).getPos();
                    float nextX = second[0] - at[0];
                    float nextZ = second[2] - at[2];
                    float length = (float) Math.sqrt(x * x + z * z);
                    float next = (float) Math.sqrt(nextX * nextX + nextZ * nextZ);
                    if (next > 0.001f) {
                        nextX *= 1f / next;
                        nextZ *= 1f / next;
                    }
                    x -= nextX * length * 0.5f;
                    z -= nextZ * length * 0.5f;
                }
                float squared = x * x + z * z;
                if (squared > 0f) {
                    float inv = (float) (1.0 / Math.sqrt(squared));
                    x *= inv;
                    z *= inv;
                }
                StraightPathItem last = a.corners.get(a.corners.size() - 1);
                if ((last.getFlags() & END) != 0) {
                    float toX = last.getPos()[0] - at[0];
                    float toZ = last.getPos()[2] - at[2];
                    left = Math.min((float) Math.sqrt(toX * toX + toZ * toZ), slowDown);
                }
            }
            a.desiredSpeed = params.maxSpeed;
            float speed = a.desiredSpeed * (left / slowDown);
            x *= speed;
            z *= speed;
        }
        if ((params.updateFlags & CrowdAgentParams.DT_CROWD_SEPARATION) != 0) {
            float range = params.collisionQueryRange;
            float invRange = 1f / range;
            float awayX = 0f;
            float awayZ = 0f;
            float count = 0f;
            for (int i = 0; i < a.nearCount; i++) {
                float squared = a.nearSquared[i];
                if (squared < 1e-5f || squared > range * range) {
                    continue;
                }
                float[] other = a.near[i].npos;
                float off = (float) Math.sqrt(squared);
                float share = off * invRange;
                float weight = params.separationWeight * (1f - share * share) / off;
                awayX += (a.npos[0] - other[0]) * weight;
                awayZ += (a.npos[2] - other[2]) * weight;
                count++;
            }
            if (count > 0f) {
                x += awayX * (1f / count);
                z += awayZ * (1f / count);
                float speed = x * x + y * y + z * z;
                float most = a.desiredSpeed * a.desiredSpeed;
                if (speed > most) {
                    x *= most / speed;
                    y *= most / speed;
                    z *= most / speed;
                }
            }
        }
        a.dvel[0] = x;
        a.dvel[1] = y;
        a.dvel[2] = z;
    }

    // ---- Moving --------------------------------------------------------------------------------------------

    /**
     * Agents in each other are parted, a few times over.
     *
     * @param closer how much nearer two can have come since they were last measured by walking
     */
    private void pushApart(float closer) {
        boolean pushed = true;
        for (int round = 0; round < PUSHES && pushed; round++) {
            pushed = false;
            for (int i = 0; i < agents.size(); i++) {
                StepAgent a = agents.get(i);
                if (!a.walks()) {
                    continue;
                }
                a.pushX = 0f;
                a.pushZ = 0f;
                float x = 0f;
                float z = 0f;
                int count = 0;
                float reach = a.params.radius + maxRadius * 3f + closer;
                for (int k = 0; k < a.nearCount && a.nearSquared[k] <= reach * reach; k++) {
                    StepAgent other = a.near[k];
                    float dx = a.npos[0] - other.npos[0];
                    float dz = a.npos[2] - other.npos[2];
                    float squared = dx * dx + dz * dz;
                    float radii = a.params.radius + other.params.radius;
                    if (squared > radii * radii) {
                        continue;
                    }
                    float off = (float) Math.sqrt(squared);
                    float push;
                    if (off < 1e-4f) {   // on one spot: to the side, each to its own
                        float side = a.number > other.number ? 1f : -1f;
                        dx = -a.dvel[2] * side;
                        dz = a.dvel[0] * side;
                        push = 0.01f;
                    } else {
                        push = 1f / off * (radii - off) * 0.5f;
                    }
                    x += dx * push;
                    z += dz * push;
                    count++;
                }
                if (count > 0) {
                    pushed = true;
                    a.pushX = x * (1f / count);
                    a.pushZ = z * (1f / count);
                }
            }
            for (int i = 0; i < agents.size(); i++) {
                StepAgent a = agents.get(i);
                if (a.walks()) {
                    a.npos[0] += a.pushX;
                    a.npos[2] += a.pushZ;
                }
            }
        }
    }

    private void keepToMesh(StepAgent a) {
        long at = a.corridor.getFirstPoly();
        if (a.ground.stand(at, a.npos)) {
            System.arraycopy(a.npos, 0, a.corridor.getPos(), 0, 3);
        } else {
            a.corridor.movePosition(a.npos, query, filter(a));
            System.arraycopy(a.corridor.getPos(), 0, a.npos, 0, 3);
        }
        if (!a.hasGoal() && a.corridor.getPathCount() > 1) {
            a.corridor.reset(a.corridor.getFirstPoly(), a.npos);
        }
    }
}
