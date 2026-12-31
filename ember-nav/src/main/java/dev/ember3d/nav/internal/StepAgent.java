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
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.crowd.CrowdAgent;
import org.recast4j.detour.crowd.CrowdAgent.CrowdAgentState;
import org.recast4j.detour.crowd.CrowdAgent.MoveRequestState;
import org.recast4j.detour.crowd.CrowdAgentAnimation;
import org.recast4j.detour.crowd.CrowdAgentParams;
import org.recast4j.detour.crowd.LocalBoundary;
import org.recast4j.detour.crowd.PathCorridor;

/** One agent of a {@link CrowdStep}: Detour's, with its neighbours in plain arrays. */
final class StepAgent {

    /** In the order they came. */
    final int number;
    final CrowdAgentParams params;
    CrowdAgentState state = CrowdAgentState.DT_CROWDAGENT_STATE_WALKING;
    final PathCorridor corridor = new PathCorridor();
    /** The walls near by. Its maker is Detour's own, so it is taken out of one of Detour's agents. */
    final LocalBoundary walls = new CrowdAgent(0).boundary;
    final StepGround ground;
    final float[] npos = new float[3];
    /** The velocity it has, the one it would like, and the one that passes the others. */
    final float[] vel = new float[3];
    final float[] dvel = new float[3];
    final float[] nvel = new float[3];
    float desiredSpeed;
    /** How far it is pushed apart from the others. */
    float pushX;
    float pushZ;

    /** Who was near at its last plan, the nearest first, and how far off, squared. */
    StepAgent[] near = new StepAgent[8];
    float[] nearSquared = new float[8];
    int nearCount;
    /** The next corners of its way, as they were at its last plan. */
    List<StraightPathItem> corners = new ArrayList<>();

    MoveRequestState targetState = MoveRequestState.DT_CROWDAGENT_TARGET_NONE;
    long targetRef;
    final float[] targetPos = new float[3];
    boolean targetReplan;
    float targetReplanTime;
    /** Seconds since it last looked for a shorter way. */
    float sinceShorter;
    /** The search under way for it; null for none. */
    StepPaths.Request request;
    final CrowdAgentAnimation animation = new CrowdAgentAnimation();

    /** It plans in the steps of this turn, or at once. */
    int turn;
    boolean planNow;
    /** Something may have changed under its way, or round it. */
    boolean unsure = true;
    boolean wallsUnsure = true;
    /** The filter it had when it was last looked over. */
    int filterSeen = -1;

    StepAgent(int number, CrowdAgentParams params, NavMesh mesh) {
        this.number = number;
        this.params = params;
        ground = new StepGround(mesh);
    }

    boolean walks() {
        return state == CrowdAgentState.DT_CROWDAGENT_STATE_WALKING;
    }

    /** It follows a way, or waits for one; not standing or steered by hand. */
    boolean hasGoal() {
        return targetState != MoveRequestState.DT_CROWDAGENT_TARGET_NONE
                && targetState != MoveRequestState.DT_CROWDAGENT_TARGET_VELOCITY;
    }

    void clearNear() {
        Arrays.fill(near, 0, nearCount, null);
        nearCount = 0;
    }

    /** Takes in one more neighbour; of two equally far off the first stays first. */
    void addNear(StepAgent other, float squared) {
        if (nearCount == near.length) {
            near = Arrays.copyOf(near, nearCount * 2);
            nearSquared = Arrays.copyOf(nearSquared, nearCount * 2);
        }
        int i = nearCount++;
        while (i > 0 && nearSquared[i - 1] > squared) {
            near[i] = near[i - 1];
            nearSquared[i] = nearSquared[i - 1];
            i--;
        }
        near[i] = other;
        nearSquared[i] = squared;
    }

    /** Speeds up or slows down towards the velocity it planned, and moves. */
    void integrate(float dt) {
        float maxDelta = params.maxAcceleration * dt;
        float x = nvel[0] - vel[0];
        float y = nvel[1] - vel[1];
        float z = nvel[2] - vel[2];
        float change = (float) Math.sqrt(x * x + y * y + z * z);
        if (change > maxDelta) {
            float part = maxDelta / change;
            x *= part;
            y *= part;
            z *= part;
        }
        vel[0] += x;
        vel[1] += y;
        vel[2] += z;
        if ((float) Math.sqrt(vel[0] * vel[0] + vel[1] * vel[1] + vel[2] * vel[2]) > 1e-4f) {
            npos[0] += vel[0] * dt;
            npos[1] += vel[1] * dt;
            npos[2] += vel[2] * dt;
        } else {
            Arrays.fill(vel, 0f);
        }
    }
}
