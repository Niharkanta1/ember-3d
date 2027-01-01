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

import java.util.ArrayDeque;
import java.util.List;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.QueryFilter;
import org.recast4j.detour.Result;
import org.recast4j.detour.Status;

/** The long searches of a {@link CrowdStep}, one after the other, a few polygons in each step. */
final class StepPaths {

    private static final int MOST = 32;
    private static final int NODES_A_STEP = 100;

    /** A search, and what came of it. */
    static final class Request {
        private long from;
        private long to;
        private final float[] fromPos = new float[3];
        private final float[] toPos = new float[3];
        private QueryFilter filter;
        private NavMeshQuery query;
        /** Null until it is begun. */
        Status status;
        List<Long> path;
    }

    private final NavMesh mesh;
    private final ArrayDeque<Request> queue = new ArrayDeque<>();

    StepPaths(NavMesh mesh) {
        this.mesh = mesh;
    }

    /** Null when too many wait. */
    Request request(long from, long to, float[] fromPos, float[] toPos, QueryFilter filter) {
        if (queue.size() >= MOST) {
            return null;
        }
        Request r = new Request();
        r.from = from;
        r.to = to;
        System.arraycopy(fromPos, 0, r.fromPos, 0, 3);
        System.arraycopy(toPos, 0, r.toPos, 0, 3);
        r.filter = filter;
        queue.add(r);
        return r;
    }

    void update() {
        int left = NODES_A_STEP;
        while (left > 0 && !queue.isEmpty()) {
            Request r = queue.poll();
            if (r.status == null) {
                r.query = new NavMeshQuery(mesh);
                r.status = r.query.initSlicedFindPath(r.from, r.to, r.fromPos, r.toPos, r.filter, 0);
            }
            if (r.status.isInProgress()) {
                Result<Integer> part = r.query.updateSlicedFindPath(left);
                r.status = part.status;
                left -= part.result;
            }
            if (r.status.isSuccess()) {
                Result<List<Long>> path = r.query.finalizeSlicedFindPath();
                r.status = path.status;
                r.path = path.result;
            }
            if (!r.status.isFailed() && !r.status.isSuccess()) {
                queue.addFirst(r);
            }
        }
    }
}
