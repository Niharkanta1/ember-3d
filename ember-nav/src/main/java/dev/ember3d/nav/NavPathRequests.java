package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.MeshSearch;

/**
 * Path searches spread over frames, for many agents that choose new goals at once. They are done one after another, in
 * the order they were asked for, and give the same paths as {@link NavQuery#findPath}.
 */
@PublicApi
public final class NavPathRequests {

    private static final class Request {
        private final Vector3 from = new Vector3();
        private final Vector3 to = new Vector3();
        private int id;
        private NavFilter filter;
        private NavPathRequester requester;
    }

    private final NavQuery query;
    private final MeshSearch search;
    private final NavMeshPath path;
    /** A ring; {@code first} is the one searched for. */
    private final Request[] ring;
    private int first;
    private int size;
    private int nextId;
    private boolean searching;
    private boolean updating;

    /**
     * @param capacity how many requests may wait
     * @param maxCornersEach as for {@link NavMeshPath#NavMeshPath(int)}
     */
    public NavPathRequests(NavQuery query, int capacity, int maxCornersEach) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be 1 or more, not " + capacity);
        }
        this.query = query;
        search = query.newSearch();
        path = new NavMeshPath(maxCornersEach);
        ring = new Request[capacity];
        for (int i = 0; i < capacity; i++) {
            ring[i] = new Request();
        }
    }

    /**
     * Asks for a path. The points are copied; the filter is used as it is while the search runs.
     *
     * @return the request's number, or -1 when the queue is full
     */
    public int request(Vector3 from, Vector3 to, NavFilter filter, NavPathRequester requester) {
        if (filter == null || requester == null) {
            throw new IllegalArgumentException("A request needs a filter and a requester");
        }
        if (size == ring.length) {
            return -1;
        }
        Request request = at(size++);
        request.from.set(from);
        request.to.set(to);
        request.filter = filter;
        request.requester = requester;
        request.id = nextId;
        nextId = nextId + 1 & Integer.MAX_VALUE;
        return request.id;
    }

    /** Forgets a request; its requester is not called. One that is finished already is ignored. */
    public void cancel(int requestId) {
        for (int i = 0; i < size; i++) {
            if (at(i).id != requestId) {
                continue;
            }
            if (i == 0) {
                searching = false;
            }
            Request gone = at(i);
            for (int k = i; k < size - 1; k++) {
                ring[(first + k) % ring.length] = at(k + 1);
            }
            ring[(first + size - 1) % ring.length] = gone;
            release(gone);
            size--;
            return;
        }
    }

    /** Requests not finished yet. */
    public int pending() {
        return size;
    }

    /**
     * Goes on searching; call it once a frame. Requesters are called from here, and may request and cancel, but not
     * update.
     *
     * @param iterations the most polygons to look at, in all
     * @param maxFinished the most requests to finish
     */
    public void update(int iterations, int maxFinished) {
        if (updating) {
            throw new IllegalStateException("update was called by a requester");
        }
        query.checkMesh();
        updating = true;
        try {
            int left = iterations;
            for (int finished = 0; size > 0 && left > 0 && finished < maxFinished; ) {
                Request request = at(0);
                if (!searching) {
                    left--;   // putting both ends on the mesh is work too
                    if (!query.begin(search, request.from, request.to, request.filter)) {
                        path.clear();
                        finish(request, false);
                        finished++;
                        continue;
                    }
                    searching = true;
                }
                request.filter.current();
                left -= search.advance(left);
                if (search.done()) {
                    finish(request, NavQuery.finish(search, path));
                    finished++;
                }
            }
        } finally {
            updating = false;
        }
    }

    /** Frees the place first, so that the requester may ask again. */
    private void finish(Request request, boolean found) {
        int id = request.id;
        NavPathRequester requester = request.requester;
        release(request);
        searching = false;
        first = (first + 1) % ring.length;
        size--;
        requester.pathFound(id, path, found);
    }

    private static void release(Request request) {
        request.filter = null;
        request.requester = null;
    }

    private Request at(int index) {
        return ring[(first + index) % ring.length];
    }
}
