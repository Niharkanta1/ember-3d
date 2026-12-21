package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/** Is told when a path asked for with {@link NavPathRequests#request} is ready. */
@PublicApi
public interface NavPathRequester {

    /**
     * @param path lent for this call only: read it, or copy it with {@link NavMeshPath#set}
     * @param found false, with an empty path, as for {@link NavQuery#findPath}, and when tiles on the way changed
     */
    void pathFound(int requestId, NavMeshPath path, boolean found);
}
