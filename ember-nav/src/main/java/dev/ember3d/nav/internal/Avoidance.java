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

import org.recast4j.detour.crowd.LocalBoundary;

/**
 * Finds a velocity near the one an agent would like that runs into nobody: velocities in a pattern round it are tried,
 * then finer ones round the best. Detour's sampling with the same results, but nothing is made while it runs.
 */
final class Avoidance {

    /** The nearest agents and walls that count. */
    private static final int CIRCLES = 6;
    private static final int WALLS = 8;
    private static final float TOUCH = 0.01f;

    private static final float SECONDS = 1.2f;
    private static final float DESIRED_SHARE = 0.4f;
    private static final float DESIRED_WEIGHT = 2f;
    private static final float CURRENT_WEIGHT = 0.25f;
    private static final float SIDE_WEIGHT = 0.75f;
    private static final float TIME_WEIGHT = 0.3f;

    private final int divisions;
    private final int rings;
    private final int depth;
    private final float turnCos;
    private final float turnSin;
    private final float halfCos;
    private final float halfSin;
    /** X and Z of each velocity tried, before scaling. */
    private final float[] pattern;

    private int circles;
    /** From the agent to the other; its direction; to which side it is passed; the other's velocity. */
    private final float[] toX = new float[CIRCLES];
    private final float[] toZ = new float[CIRCLES];
    private final float[] dirX = new float[CIRCLES];
    private final float[] dirZ = new float[CIRCLES];
    private final float[] sideX = new float[CIRCLES];
    private final float[] sideZ = new float[CIRCLES];
    private final float[] velX = new float[CIRCLES];
    private final float[] velZ = new float[CIRCLES];
    /** The distance between the two rims, as squares. */
    private final float[] gap = new float[CIRCLES];

    private int walls;
    private final float[] wallX = new float[WALLS];
    private final float[] wallZ = new float[WALLS];
    /** From a wall's start to the agent, and how the two lie to each other. */
    private final float[] fromX = new float[WALLS];
    private final float[] fromZ = new float[WALLS];
    private final float[] wallPerp = new float[WALLS];
    private final boolean[] touches = new boolean[WALLS];

    private float currentX;
    private float currentZ;
    private float desiredX;
    private float desiredZ;
    private float invMax;

    /** @param divisions how many directions, an odd number */
    Avoidance(int divisions, int rings, int depth) {
        this.divisions = divisions;
        this.rings = rings;
        this.depth = depth;
        float turn = 1f / divisions * (float) Math.PI * 2f;
        turnCos = (float) Math.cos(turn);
        turnSin = (float) Math.sin(turn);
        halfCos = (float) Math.cos(turn * 0.5f);
        halfSin = (float) Math.sin(turn * 0.5f);
        pattern = new float[(1 + rings * divisions) * 2];
    }

    /** Writes the agent's {@link StepAgent#nvel}. */
    void plan(StepAgent agent) {
        float[] dvel = agent.dvel;
        currentX = agent.vel[0];
        currentZ = agent.vel[2];
        desiredX = dvel[0];
        desiredZ = dvel[2];
        float max = agent.desiredSpeed;
        invMax = max > 0f ? 1f / max : Float.MAX_VALUE;
        look(agent);
        int count = makePattern();

        float reach = max * (1f - DESIRED_SHARE);
        float atX = desiredX * DESIRED_SHARE;
        float atZ = desiredZ * DESIRED_SHARE;
        float most = (max + 0.001f) * (max + 0.001f);
        for (int k = 0; k < depth; k++) {
            float least = Float.MAX_VALUE;
            float bestX = 0f;
            float bestZ = 0f;
            for (int i = 0; i < count; i++) {
                float x = atX + pattern[i * 2] * reach;
                float z = atZ + pattern[i * 2 + 1] * reach;
                if (x * x + z * z > most) {
                    continue;
                }
                float penalty = penalty(x, z, least);
                if (penalty < least) {
                    least = penalty;
                    bestX = x;
                    bestZ = z;
                }
            }
            atX = bestX;
            atZ = bestZ;
            reach *= 0.5f;
        }
        agent.nvel[0] = atX;
        agent.nvel[1] = 0f;
        agent.nvel[2] = atZ;
    }

    private void look(StepAgent agent) {
        float[] at = agent.npos;
        circles = Math.min(CIRCLES, agent.nearCount);
        for (int i = 0; i < circles; i++) {
            StepAgent other = agent.near[i];
            float x = other.npos[0] - at[0];
            float y = other.npos[1] - at[1];
            float z = other.npos[2] - at[2];
            float radii = agent.params.radius + other.params.radius;
            toX[i] = x;
            toZ[i] = z;
            gap[i] = x * x + z * z - radii * radii;
            float squared = x * x + y * y + z * z;
            float inv = squared > 0f ? (float) (1.0 / Math.sqrt(squared)) : 0f;
            x *= inv;
            z *= inv;
            dirX[i] = x;
            dirZ[i] = z;
            float dx = other.dvel[0] - desiredX;
            float dz = other.dvel[2] - desiredZ;
            boolean left = dx * z - x * dz < 0.01f;
            sideX[i] = left ? -z : z;
            sideZ[i] = left ? x : -x;
            velX[i] = other.vel[0];
            velZ[i] = other.vel[2];
        }
        walls = 0;
        LocalBoundary boundary = agent.walls;
        int count = boundary.getSegmentCount();
        for (int i = 0; i < count && walls < WALLS; i++) {
            float[] s = boundary.getSegment(i);
            float px = s[0] - at[0];
            float pz = s[2] - at[2];
            float qx = s[3] - at[0];
            float qz = s[5] - at[2];
            if (qx * pz - px * qz < 0f) {   // seen from behind
                continue;
            }
            float x = s[3] - s[0];
            float z = s[5] - s[2];
            float fx = at[0] - s[0];
            float fz = at[2] - s[2];
            wallX[walls] = x;
            wallZ[walls] = z;
            fromX[walls] = fx;
            fromZ[walls] = fz;
            wallPerp[walls] = z * fx - x * fz;
            float length = x * x + z * z;
            float t = x * fx + z * fz;
            if (length > 0f) {
                t /= length;
            }
            t = t < 0f ? 0f : t > 1f ? 1f : t;
            float dx = s[0] + t * x - at[0];
            float dz = s[2] + t * z - at[2];
            touches[walls] = dx * dx + dz * dz < TOUCH * TOUCH;
            walls++;
        }
    }

    /** Standing, then rings from the outermost in, each second one half a turn on. */
    private int makePattern() {
        float x = desiredX;
        float z = desiredZ;
        float length = (float) Math.sqrt(x * x + z * z);
        if (length != 0f) {
            length = 1f / length;
            x *= length;
            z *= length;
        }
        float turnedX = x * halfCos - z * halfSin;
        float turnedZ = x * halfSin + z * halfCos;
        float[] p = pattern;
        p[0] = 0f;
        p[1] = 0f;
        int n = 1;
        for (int j = 0; j < rings; j++) {
            float r = (float) (rings - j) / rings;
            p[n * 2] = (j % 2 == 0 ? x : turnedX) * r;
            p[n * 2 + 1] = (j % 2 == 0 ? z : turnedZ) * r;
            int last1 = n * 2;
            int last2 = last1;
            n++;
            for (int i = 1; i < divisions - 1; i += 2) {
                p[n * 2] = p[last1] * turnCos + p[last1 + 1] * turnSin;
                p[n * 2 + 1] = -p[last1] * turnSin + p[last1 + 1] * turnCos;
                p[n * 2 + 2] = p[last2] * turnCos - p[last2 + 1] * turnSin;
                p[n * 2 + 3] = p[last2] * turnSin + p[last2 + 1] * turnCos;
                last1 = n * 2;
                last2 = last1 + 2;
                n += 2;
            }
        }
        return n;
    }

    /** How bad a velocity is; {@code least} as soon as it is sure to be no better than that. */
    private float penalty(float x, float z, float least) {
        float dx = desiredX - x;
        float dz = desiredZ - z;
        float desired = DESIRED_WEIGHT * (float) Math.sqrt(dx * dx + dz * dz) * invMax;
        dx = currentX - x;
        dz = currentZ - z;
        float current = CURRENT_WEIGHT * (float) Math.sqrt(dx * dx + dz * dz) * invMax;
        float left = least - desired - current;
        float soonest = (TIME_WEIGHT / left - 0.1f) * SECONDS;
        if (soonest - SECONDS > -Float.MIN_VALUE) {
            return least;
        }
        float time = SECONDS;
        float side = 0f;
        for (int i = 0; i < circles; i++) {
            float vx = x * 2f - currentX - velX[i];
            float vz = z * 2f - currentZ - velZ[i];
            float ahead = (dirX[i] * vx + dirZ[i] * vz) * 0.5f + 0.5f;
            float beside = (sideX[i] * vx + sideZ[i] * vz) * 2f;
            float s = ahead < beside ? ahead : beside;
            side += s < 0f ? 0f : s > 1f ? 1f : s;
            float a = vx * vx + vz * vz;
            if (a < 1e-4f) {
                continue;
            }
            float b = vx * toX[i] + vz * toZ[i];
            float d = b * b - a * gap[i];
            if (d < 0f) {
                continue;
            }
            a = 1f / a;
            float root = (float) Math.sqrt(d);
            float hit = (b - root) * a;
            if (hit < 0f && (b + root) * a > 0f) {   // in each other already
                hit = -hit * 0.5f;
            }
            if (hit >= 0f && hit < time) {
                time = hit;
                if (hit < soonest) {
                    return least;
                }
            }
        }
        for (int i = 0; i < walls; i++) {
            float hit;
            if (touches[i]) {
                if (-wallZ[i] * x + wallX[i] * z < 0f) {
                    continue;
                }
                hit = 0f;
            } else {
                float d = z * wallX[i] - x * wallZ[i];
                if (Math.abs(d) < 1e-6f) {
                    continue;
                }
                d = 1f / d;
                hit = wallPerp[i] * d;
                if (hit < 0f || hit > 1f) {
                    continue;
                }
                float along = (z * fromX[i] - x * fromZ[i]) * d;
                if (along < 0f || along > 1f) {
                    continue;
                }
            }
            hit *= 2f;
            if (hit < time) {
                time = hit;
                if (hit < soonest) {
                    return least;
                }
            }
        }
        if (circles != 0) {
            side /= circles;
        }
        return desired + current + SIDE_WEIGHT * side + TIME_WEIGHT * (1f / (0.1f + time * (1f / SECONDS)));
    }
}
